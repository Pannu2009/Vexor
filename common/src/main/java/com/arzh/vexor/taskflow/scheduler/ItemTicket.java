package com.arzh.vexor.taskflow.scheduler;

import com.arzh.vexor.taskflow.util.Assertions;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A unit of interest in an item reaching a status. Identity is
 * {@code type + source} only, so a ticket can be removed by constructing
 * an equal one; the callback is not part of identity.
 *
 * <p>The callback runs exactly once, when the ticket has been consumed
 * the configured number of times (once by default).
 */
public class ItemTicket {

    private final TicketType type;
    private final Object source;
    private final Runnable callback;
    private final AtomicInteger consumptionsLeft;
    private final int hash;

    public ItemTicket(TicketType type, Object source, Runnable callback) {
        this(type, source, callback, 1);
    }

    public ItemTicket(TicketType type, Object source, Runnable callback, int consumptions) {
        this.type = Objects.requireNonNull(type, "type");
        this.source = Objects.requireNonNull(source, "source");
        Assertions.assertTrue(consumptions > 0, "consumptions must be positive");
        this.callback = callback;
        this.consumptionsLeft = new AtomicInteger(consumptions);
        this.hash = Objects.hash(type, source);
    }

    public Object getSource() {
        return this.source;
    }

    public TicketType getType() {
        return this.type;
    }

    /**
     * Record that the ticketed status was reached. The callback runs
     * when the consumption count reaches zero; consuming past zero is an
     * error.
     */
    public void consumeCallback() {
        int left = this.consumptionsLeft.decrementAndGet();
        Assertions.assertTrue(left >= 0, "Ticket callback consumed too many times");
        if (left == 0 && this.callback != null) {
            this.callback.run();
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ItemTicket other)) {
            return false;
        }
        return this.type == other.type && Objects.equals(this.source, other.source);
    }

    @Override
    public int hashCode() {
        return this.hash;
    }

    @Override
    public String toString() {
        return "ItemTicket[" + this.type + ", source=" + this.source + "]";
    }

    /** Why a ticket exists. Extensible: embedders may create their own. */
    public static class TicketType {

        public static TicketType DEPENDENCY = new TicketType("dependency");
        public static TicketType EXTERNAL = new TicketType("external");

        private final String description;

        public TicketType(String description) {
            this.description = Objects.requireNonNull(description, "description");
        }

        public String getDescription() {
            return this.description;
        }

        @Override
        public String toString() {
            return this.description;
        }
    }
}
