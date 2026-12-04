package ticketqueue;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

@Entity
public class Ticket {

    static final Map<Priority, Duration> SLA = Map.of(
            Priority.P1, Duration.ofHours(4),
            Priority.P2, Duration.ofHours(8),
            Priority.P3, Duration.ofHours(24),
            Priority.P4, Duration.ofHours(72));

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String subject;
    private String body;
    @Enumerated(EnumType.STRING)
    private Priority priority;
    @Enumerated(EnumType.STRING)
    private Status status;
    private Instant createdAt;
    private Instant slaDueAt;
    private Instant slaBreachedAt;

    protected Ticket() {
    }

    Ticket(String subject, String body, Priority priority) {
        this.subject = subject;
        this.body = body;
        this.priority = priority;
        this.status = Status.OPEN;
        // Postgres keeps microseconds, so the create response matches later reads.
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        this.slaDueAt = createdAt.plus(SLA.get(priority));
    }

    void moveTo(Status next) {
        status = next;
        // The scheduled check skips resolved tickets, so a late resolution is recorded here.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        if (next == Status.RESOLVED && slaBreachedAt == null && now.isAfter(slaDueAt)) {
            slaBreachedAt = now;
        }
    }

    public Long getId() {
        return id;
    }

    public String getSubject() {
        return subject;
    }

    public String getBody() {
        return body;
    }

    public Priority getPriority() {
        return priority;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getSlaDueAt() {
        return slaDueAt;
    }

    public Instant getSlaBreachedAt() {
        return slaBreachedAt;
    }
}
