package ticketqueue;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Lets the real scheduler run (every second) to prove the job is wired up. */
// @Testcontainers comes first so the context, and its scheduler, close before the database stops.
@Testcontainers
@SpringBootTest(properties = "tickets.sla-check-cron=* * * * * *")
@DirtiesContext
class SlaScheduleTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    TicketRepository tickets;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void scheduledJobMarksOverdueTickets() {
        tickets.save(new Ticket("subject", "body", Priority.P1));
        jdbc.update("update ticket set sla_due_at = now() - interval '1 minute'");

        await().atMost(Duration.ofSeconds(10))
                .until(() -> tickets.findBySlaBreachedAtNotNullOrderBySlaDueAt().size() == 1);
    }
}
