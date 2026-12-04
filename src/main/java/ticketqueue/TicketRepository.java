package ticketqueue;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface TicketRepository extends JpaRepository<Ticket, Long> {

    @Query("""
            select t from Ticket t
            where (:status is null or t.status = :status)
              and (:priority is null or t.priority = :priority)
            order by t.slaDueAt, t.id""")
    List<Ticket> search(Status status, Priority priority);

    List<Ticket> findBySlaBreachedAtNotNullOrderBySlaDueAt();

    /** Row lock: keeps concurrent updates and the SLA check from overwriting each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findLockedById(Long id);

    @Modifying
    @Query("""
            update Ticket t set t.slaBreachedAt = :now
            where t.slaBreachedAt is null and t.status <> ticketqueue.Status.RESOLVED and t.slaDueAt < :now""")
    int markBreaches(Instant now);
}
