package ticketqueue;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/tickets")
class TicketController {

    record CreateTicket(
            @NotBlank @Size(max = 200) String subject,
            @NotBlank @Size(max = 10_000) String body,
            @NotNull Priority priority) {
    }

    record UpdateTicket(@NotNull Status status) {
    }

    private final TicketRepository tickets;
    private final TicketService service;

    TicketController(TicketRepository tickets, TicketService service) {
        this.tickets = tickets;
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Ticket create(@Valid @RequestBody CreateTicket request) {
        return tickets.save(new Ticket(request.subject(), request.body(), request.priority()));
    }

    @GetMapping
    List<Ticket> list(@RequestParam(required = false) Status status,
                      @RequestParam(required = false) Priority priority) {
        return tickets.search(status, priority);
    }

    @PatchMapping("/{id}")
    Ticket update(@PathVariable Long id, @Valid @RequestBody UpdateTicket request) {
        return service.changeStatus(id, request.status());
    }

    @GetMapping("/sla-breaches")
    List<Ticket> slaBreaches() {
        return tickets.findBySlaBreachedAtNotNullOrderBySlaDueAt();
    }
}
