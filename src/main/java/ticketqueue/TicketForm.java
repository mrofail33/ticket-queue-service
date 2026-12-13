package ticketqueue;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Backs the /app create form. Same rules as the API's CreateTicket. */
public class TicketForm {

    @NotBlank
    @Size(max = 200)
    private String subject;

    @NotBlank
    @Size(max = 10_000)
    private String body;

    @NotNull
    private Priority priority = Priority.P3;

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public Priority getPriority() {
        return priority;
    }

    public void setPriority(Priority priority) {
        this.priority = priority;
    }
}
