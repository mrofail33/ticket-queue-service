package ticketqueue;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

/** The server-rendered /app pages. The cron is off ("-") so tests set breaches directly. */
@SpringBootTest(properties = "tickets.sla-check-cron=-")
@AutoConfigureMockMvc
@Testcontainers
class AppControllerTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvcTester mvc;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void emptyTable() {
        jdbc.update("delete from ticket");
    }

    // --- list and breaches ---

    @Test
    void emptyListShowsTheEmptyState() {
        MvcTestResult page = get("/app/tickets");

        assertThat(page).hasStatusOk().hasViewName("tickets/list");
        assertThat(html(page)).contains("data-testid=\"empty-state\"").doesNotContain("ticket-row");
    }

    @Test
    void listShowsEveryTicketWithItsBreachFlag() {
        seed("On time", "OPEN");
        long late = seed("Late", "IN_PROGRESS");
        breach(late);

        String html = html(get("/app/tickets"));

        assertThat(html).contains("On time", "Late").doesNotContain("empty-state");
        assertThat(count(html, "data-testid=\"ticket-row\"")).isEqualTo(2);
        assertThat(count(html, "data-testid=\"overdue-flag\"")).isEqualTo(1);
    }

    @Test
    void breachesShowsOnlyBreachedTickets() {
        seed("On time", "OPEN");
        breach(seed("Late", "IN_PROGRESS"));

        MvcTestResult page = get("/app/breaches");

        assertThat(page).hasStatusOk().hasViewName("tickets/breaches");
        assertThat(html(page)).contains("Late").doesNotContain("On time");
    }

    @Test
    void emptyBreachesShowsItsOwnEmptyState() {
        assertThat(html(get("/app/breaches"))).contains("No breached tickets.");
    }

    // --- create ---

    @Test
    void newFormDefaultsToP3AndListsEveryPriority() {
        MvcTestResult page = get("/app/tickets/new");

        assertThat(page).hasStatusOk().hasViewName("tickets/form");
        assertThat(html(page))
                .contains("value=\"P1\"", "value=\"P2\"", "value=\"P4\"")
                .contains("<option value=\"P3\" selected=\"selected\">");
    }

    @Test
    void validCreateRedirectsToTheStoredOpenTicket() {
        MvcTestResult result = submit("Printer offline", "3rd floor", "P2");

        long id = jdbc.queryForObject("select id from ticket", Long.class);
        assertThat(result).hasStatus(302).hasRedirectedUrl("/app/tickets/" + id);
        assertThat(jdbc.queryForMap("select subject, body, priority, status from ticket where id = ?", id))
                .containsEntry("subject", "Printer offline")
                .containsEntry("body", "3rd floor")
                .containsEntry("priority", "P2")
                .containsEntry("status", "OPEN");
    }

    @Test
    void blankSubjectAndBodyRedisplayTheFormWithBothErrors() {
        MvcTestResult result = submit(" ", "", "P1");

        assertThat(result).hasStatusOk().hasViewName("tickets/form");
        assertThat(result).model().extractingBindingResult("form")
                .hasFieldErrors("subject", "body");
        assertThat(html(result))
                .contains("data-testid=\"error-subject\"", "data-testid=\"error-body\"")
                .contains("<option value=\"P1\" selected=\"selected\">");
        assertThat(rows()).isZero();
    }

    @Test
    void missingPriorityIsAFieldError() {
        MvcTestResult result = mvc.post().uri("/app/tickets")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("subject", "s").param("body", "b").param("priority", "")
                .exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).model().extractingBindingResult("form").hasFieldErrors("priority");
        assertThat(rows()).isZero();
    }

    // --- detail ---

    @Test
    void detailShowsTheTicketAndTheNextStep() {
        long id = seed("VPN drops", "OPEN");

        MvcTestResult page = get("/app/tickets/" + id);

        assertThat(page).hasStatusOk().hasViewName("tickets/detail");
        assertThat(html(page))
                .contains("data-testid=\"ticket-subject\">VPN drops<")
                .contains("data-testid=\"ticket-status\">OPEN<")
                .contains("data-testid=\"status-next\">Start work<");
    }

    @Test
    void unknownTicketIs404() {
        assertThat(get("/app/tickets/999999")).hasStatus(404);
    }

    // --- advance ---

    @Test
    void advanceMovesOpenToInProgress() {
        long id = seed("VPN drops", "OPEN");

        assertThat(advance(id)).hasStatus(302).hasRedirectedUrl("/app/tickets/" + id);
        assertThat(status(id)).isEqualTo("IN_PROGRESS");
        assertThat(html(get("/app/tickets/" + id))).contains("data-testid=\"status-next\">Resolve<");
    }

    @Test
    void advanceMovesInProgressToResolved() {
        long id = seed("VPN drops", "IN_PROGRESS");

        assertThat(advance(id)).hasStatus(302);
        assertThat(status(id)).isEqualTo("RESOLVED");
        assertThat(html(get("/app/tickets/" + id))).doesNotContain("status-next");
    }

    @Test
    void advancingAResolvedTicketChangesNothing() {
        long id = seed("VPN drops", "RESOLVED");

        assertThat(advance(id)).hasStatus(302).hasRedirectedUrl("/app/tickets/" + id);
        assertThat(status(id)).isEqualTo("RESOLVED");
    }

    @Test
    void advancingAnUnknownTicketIs404() {
        assertThat(advance(999999)).hasStatus(404);
    }

    // --- helpers ---

    private long seed(String subject, String status) {
        return jdbc.queryForObject("""
                insert into ticket (subject, body, priority, status, created_at, sla_due_at)
                values (?, 'body', 'P3', ?, now(), now() + interval '1 day') returning id""",
                Long.class, subject, status);
    }

    private void breach(long id) {
        jdbc.update("update ticket set sla_due_at = now() - interval '1 minute', sla_breached_at = now() where id = ?", id);
    }

    private String status(long id) {
        return jdbc.queryForObject("select status from ticket where id = ?", String.class, id);
    }

    private int rows() {
        return jdbc.queryForObject("select count(*) from ticket", Integer.class);
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).exchange();
    }

    private MvcTestResult submit(String subject, String body, String priority) {
        return mvc.post().uri("/app/tickets")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("subject", subject).param("body", body).param("priority", priority)
                .exchange();
    }

    private MvcTestResult advance(long id) {
        return mvc.post().uri("/app/tickets/" + id + "/advance").exchange();
    }

    private static String html(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static int count(String haystack, String needle) {
        return haystack.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
    }
}
