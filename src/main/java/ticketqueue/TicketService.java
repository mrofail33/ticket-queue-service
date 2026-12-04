package ticketqueue;

import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TicketService {

    private final TicketRepository tickets;

    TicketService(TicketRepository tickets) {
        this.tickets = tickets;
    }

    @Transactional
    public Ticket changeStatus(Long id, Status next) {
        Ticket ticket = tickets.findLockedById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket " + id + " not found"));
        if (!ticket.getStatus().canMoveTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot move a ticket from " + ticket.getStatus() + " to " + next);
        }
        ticket.moveTo(next);
        return ticket;
    }

    @Scheduled(cron = "${tickets.sla-check-cron}")
    @Transactional
    public void markBreaches() {
        tickets.markBreaches(Instant.now());
    }
}
