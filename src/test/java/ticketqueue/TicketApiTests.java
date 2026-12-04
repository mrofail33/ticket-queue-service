package ticketqueue;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

// The cron is off ("-") so each test decides when the SLA check runs.
@SpringBootTest(properties = "tickets.sla-check-cron=-")
@AutoConfigureMockMvc
@Testcontainers
class TicketApiTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvcTester mvc;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    TicketService service;

    @BeforeEach
    void emptyTable() {
        jdbc.update("delete from ticket");
    }

    // --- creation ---

    @Test
    void createReturnsTheStoredTicket() {
        MvcTestResult created = post("""
                {"subject": "VPN down", "body": "Cannot connect", "priority": "P2"}""");

        assertThat(created).hasStatus(201);
        assertThat(created).bodyJson().extractingPath("$.subject").isEqualTo("VPN down");
        assertThat(created).bodyJson().extractingPath("$.body").isEqualTo("Cannot connect");
        assertThat(created).bodyJson().extractingPath("$.priority").isEqualTo("P2");
        assertThat(created).bodyJson().extractingPath("$.status").isEqualTo("OPEN");
        assertThat(created).bodyJson().extractingPath("$.slaBreachedAt").isNull();
        assertThat(JsonPath.<List<Object>>read(json(get("/tickets")), "$"))
                .containsExactly(JsonPath.<Object>read(json(created), "$"));
    }

    @Test
    void createAcceptsSubjectAtMaximumLength() {
        assertThat(post(ticket("x".repeat(200), "body", "P1"))).hasStatus(201);
    }

    // --- validation failures ---

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "subject  | {'body': 'b', 'priority': 'P1'}",
            "subject  | {'subject': '  ', 'body': 'b', 'priority': 'P1'}",
            "body     | {'subject': 's', 'priority': 'P1'}",
            "body     | {'subject': 's', 'body': '', 'priority': 'P1'}",
            "priority | {'subject': 's', 'body': 'b'}"}, quoteCharacter = '"')
    void createNamesTheInvalidField(String field, String body) {
        MvcTestResult result = post(body.replace('\'', '"'));

        assertThat(result).hasStatus(400);
        assertThat(result).bodyJson().extractingPath("$.errors").asMap().containsOnlyKeys(field);
    }

    @Test
    void createRejectsTooLongSubject() {
        assertThat(post(ticket("x".repeat(201), "body", "P1"))).hasStatus(400);
    }

    @Test
    void createRejectsTooLongBody() {
        assertThat(post(ticket("subject", "x".repeat(10_001), "P1"))).hasStatus(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"subject\": \"s\", \"body\": \"b\", \"priority\": \"P5\"}",
            "{\"subject\": \"s\", \"body\": \"b\", \"priority\": 0}",
            "{\"subject\": \"s\", \"body\": \"b\", \"priority\": \"P1\", \"slaDueAt\": \"2030-01-01T00:00:00Z\"}",
            "{not json"})
    void createRejectsUnreadableBody(String body) {
        assertThat(post(body)).hasStatus(400);
        assertThat(ids("/tickets")).isEmpty();
    }

    // --- priority and SLA assignment ---

    @ParameterizedTest
    @CsvSource({"P1, 4", "P2, 8", "P3, 24", "P4, 72"})
    void priorityDecidesWhenTheTicketIsDue(String priority, long hours) {
        String created = json(post(ticket("subject", "body", priority)));

        assertThat(JsonPath.<String>read(created, "$.priority")).isEqualTo(priority);
        assertThat(Duration.between(instant(created, "$.createdAt"), instant(created, "$.slaDueAt")))
                .isEqualTo(Duration.ofHours(hours));
    }

    // --- listing ---

    @Test
    void listIsOrderedByDueDateAndFiltersByStatusAndPriority() {
        int low = create("P4");
        int urgent = create("P1");
        int started = create("P1");
        patch(started, "IN_PROGRESS");

        assertThat(ids("/tickets")).containsExactly(urgent, started, low);
        assertThat(ids("/tickets?status=OPEN")).containsExactly(urgent, low);
        assertThat(ids("/tickets?priority=P1")).containsExactly(urgent, started);
        assertThat(ids("/tickets?status=IN_PROGRESS&priority=P1")).containsExactly(started);
        assertThat(ids("/tickets?status=RESOLVED")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/tickets?status=CLOSED", "/tickets?priority=P9"})
    void listRejectsUnknownFilterValues(String uri) {
        assertThat(get(uri)).hasStatus(400);
    }

    // --- transition rules ---

    @ParameterizedTest
    @CsvSource({
            "OPEN,        OPEN,        409",
            "OPEN,        IN_PROGRESS, 200",
            "OPEN,        RESOLVED,    409",
            "IN_PROGRESS, OPEN,        409",
            "IN_PROGRESS, IN_PROGRESS, 409",
            "IN_PROGRESS, RESOLVED,    200",
            "RESOLVED,    OPEN,        409",
            "RESOLVED,    IN_PROGRESS, 409",
            "RESOLVED,    RESOLVED,    409"})
    void statusMovesForwardOneStepAtATime(String from, String to, int expected) {
        int id = create("P3");
        jdbc.update("update ticket set status = ? where id = ?", from, id);

        assertThat(patch(id, to)).hasStatus(expected);
        assertThat(ids("/tickets?status=" + (expected == 200 ? to : from))).containsExactly(id);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"status\": \"CLOSED\"}", "{\"status\": \"IN_PROGRESS\", \"priority\": \"P1\"}"})
    void updateRejectsInvalidBody(String body) {
        int id = create("P3");

        assertThat(patchBody("/tickets/" + id, body)).hasStatus(400);
        assertThat(ids("/tickets?status=OPEN")).containsExactly(id);
    }

    // --- SLA breaches ---

    @Test
    void overdueTicketIsMarkedByTheCheck() {
        int overdue = create("P1");
        create("P1");
        makeOverdue(overdue);
        assertThat(ids("/tickets/sla-breaches")).isEmpty();

        service.markBreaches();

        assertThat(ids("/tickets/sla-breaches")).containsExactly(overdue);
    }

    @Test
    void breachTimeIsKeptByLaterChecksAndUpdates() {
        int id = create("P1");
        makeOverdue(id);
        service.markBreaches();
        String first = json(get("/tickets/sla-breaches"));

        service.markBreaches();
        patch(id, "IN_PROGRESS");
        patch(id, "RESOLVED");

        assertThat(instant(json(get("/tickets/sla-breaches")), "$[0].slaBreachedAt"))
                .isEqualTo(instant(first, "$[0].slaBreachedAt"));
    }

    @Test
    void ticketResolvedOnTimeNeverBreaches() {
        int id = create("P1");
        patch(id, "IN_PROGRESS");
        patch(id, "RESOLVED");
        makeOverdue(id);

        service.markBreaches();

        assertThat(ids("/tickets/sla-breaches")).isEmpty();
    }

    @Test
    void ticketResolvedLateBetweenChecksIsStillABreach() {
        int id = create("P1");
        patch(id, "IN_PROGRESS");
        makeOverdue(id);

        patch(id, "RESOLVED");

        assertThat(ids("/tickets/sla-breaches")).containsExactly(id);
    }

    // --- 404s ---

    @Test
    void updatingAMissingTicketIsNotFound() {
        MvcTestResult result = patch(999_999, "IN_PROGRESS");

        assertThat(result).hasStatus(404);
        assertThat(result).bodyJson().extractingPath("$.detail").isEqualTo("Ticket 999999 not found");
    }

    @Test
    void unknownPathIsNotFound() {
        assertThat(get("/nope")).hasStatus(404);
    }

    // --- helpers ---

    private static String ticket(String subject, String body, String priority) {
        return """
                {"subject": "%s", "body": "%s", "priority": "%s"}""".formatted(subject, body, priority);
    }

    private int create(String priority) {
        return JsonPath.read(json(post(ticket("subject", "body", priority))), "$.id");
    }

    private void makeOverdue(int id) {
        jdbc.update("update ticket set sla_due_at = now() - interval '1 minute' where id = ?", id);
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).exchange();
    }

    private MvcTestResult post(String body) {
        return mvc.post().uri("/tickets").contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private MvcTestResult patch(int id, String status) {
        return patchBody("/tickets/" + id, "{\"status\": \"" + status + "\"}");
    }

    private MvcTestResult patchBody(String uri, String body) {
        return mvc.patch().uri(uri).contentType(MediaType.APPLICATION_JSON).content(body).exchange();
    }

    private List<Integer> ids(String uri) {
        return JsonPath.read(json(get(uri)), "$[*].id");
    }

    private static String json(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static Instant instant(String json, String path) {
        return Instant.parse(JsonPath.read(json, path));
    }
}
