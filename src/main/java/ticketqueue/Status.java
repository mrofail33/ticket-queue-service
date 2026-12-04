package ticketqueue;

public enum Status {
    OPEN, IN_PROGRESS, RESOLVED;

    /** Tickets move forward one step at a time; RESOLVED is final. */
    boolean canMoveTo(Status next) {
        return next.ordinal() == ordinal() + 1;
    }
}
