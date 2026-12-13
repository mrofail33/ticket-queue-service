package ticketqueue;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

/** Server-rendered pages over the same repository and service the REST API uses. */
@Controller
@RequestMapping("/app")
class AppController {

    private final TicketRepository tickets;
    private final TicketService service;

    AppController(TicketRepository tickets, TicketService service) {
        this.tickets = tickets;
        this.service = service;
    }

    @ModelAttribute("priorities")
    Priority[] priorities() {
        return Priority.values();
    }

    @GetMapping("/tickets")
    String list(Model model) {
        model.addAttribute("tickets", tickets.search(null, null));
        return "tickets/list";
    }

    @GetMapping("/breaches")
    String breaches(Model model) {
        model.addAttribute("tickets", tickets.findBySlaBreachedAtNotNullOrderBySlaDueAt());
        return "tickets/breaches";
    }

    @GetMapping("/tickets/new")
    String createForm(Model model) {
        model.addAttribute("form", new TicketForm());
        return "tickets/form";
    }

    @PostMapping("/tickets")
    String create(@Valid @ModelAttribute("form") TicketForm form, BindingResult result) {
        if (result.hasErrors()) {
            return "tickets/form";
        }
        Ticket created = tickets.save(new Ticket(form.getSubject(), form.getBody(), form.getPriority()));
        return "redirect:/app/tickets/" + created.getId();
    }

    @GetMapping("/tickets/{id}")
    String detail(@PathVariable Long id, Model model) {
        Ticket ticket = find(id);
        model.addAttribute("ticket", ticket);
        model.addAttribute("nextStatus", next(ticket.getStatus()));
        return "tickets/detail";
    }

    @PostMapping("/tickets/{id}/advance")
    String advance(@PathVariable Long id) {
        Status next = next(find(id).getStatus());
        if (next != null) {
            // changeStatus locks the row and re-checks canMoveTo, so a double submit gets a 409.
            service.changeStatus(id, next);
        }
        return "redirect:/app/tickets/" + id;
    }

    private Ticket find(Long id) {
        return tickets.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket " + id + " not found"));
    }

    /** Uses the same ordering as Status.canMoveTo, so the two can't disagree. */
    private static Status next(Status current) {
        return current == Status.RESOLVED ? null : Status.values()[current.ordinal() + 1];
    }
}
