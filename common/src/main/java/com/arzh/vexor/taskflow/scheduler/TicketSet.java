package com.arzh.vexor.taskflow.scheduler;

import com.arzh.vexor.taskflow.util.Assertions;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * All interest held against one item, grouped by target status. The
 * target status is the highest rung with any ticket or unchecked
 * interest, or the initial (unloaded) status when there is none.
 */
public class TicketSet<K, V, Ctx> {

    private final ItemStatus<K, V, Ctx> initialStatus;
    private final List<Set<ItemTicket>> ticketsByOrdinal = new ArrayList<>();
    private final int[] uncheckedByOrdinal;

    public TicketSet(ItemStatus<K, V, Ctx> initialStatus, ObjectFactory objectFactory) {
        this.initialStatus = Objects.requireNonNull(initialStatus, "initialStatus");
        Objects.requireNonNull(objectFactory, "objectFactory");
        int count = initialStatus.getAllStatuses().length;
        for (int i = 0; i < count; i++) {
            this.ticketsByOrdinal.add(null);
        }
        this.uncheckedByOrdinal = new int[count];
    }

    private Set<ItemTicket> setFor(ItemStatus<K, V, Ctx> status, boolean create) {
        int ordinal = status.ordinal();
        Set<ItemTicket> set = this.ticketsByOrdinal.get(ordinal);
        if (set == null && create) {
            set = new HashSet<>();
            this.ticketsByOrdinal.set(ordinal, set);
        }
        return set;
    }

    /** Add a ticket. Returns true iff it was not already present. */
    public synchronized boolean checkAdd(ItemStatus<K, V, Ctx> targetStatus, ItemTicket ticket) {
        Objects.requireNonNull(targetStatus, "targetStatus");
        Objects.requireNonNull(ticket, "ticket");
        return this.setFor(targetStatus, true).add(ticket);
    }

    /** Add anonymous interest (no ticket object) at a status. */
    public synchronized void addUnchecked(ItemStatus<K, V, Ctx> targetStatus) {
        Objects.requireNonNull(targetStatus, "targetStatus");
        this.uncheckedByOrdinal[targetStatus.ordinal()]++;
    }

    /** Remove an equal ticket. Returns true iff one was present. */
    public synchronized boolean checkRemove(ItemStatus<K, V, Ctx> targetStatus, ItemTicket ticket) {
        Objects.requireNonNull(targetStatus, "targetStatus");
        Objects.requireNonNull(ticket, "ticket");
        Set<ItemTicket> set = this.setFor(targetStatus, false);
        return set != null && set.remove(ticket);
    }

    /** Remove one unit of anonymous interest at a status. */
    public synchronized void removeUnchecked(ItemStatus<K, V, Ctx> targetStatus) {
        Objects.requireNonNull(targetStatus, "targetStatus");
        int ordinal = targetStatus.ordinal();
        Assertions.assertTrue(this.uncheckedByOrdinal[ordinal] > 0,
                "Unchecked ticket count underflow");
        this.uncheckedByOrdinal[ordinal]--;
    }

    public synchronized ItemStatus<K, V, Ctx> getTargetStatus() {
        ItemStatus<K, V, Ctx>[] all = this.initialStatus.getAllStatuses();
        for (int ordinal = all.length - 1; ordinal > this.initialStatus.ordinal(); ordinal--) {
            Set<ItemTicket> set = this.ticketsByOrdinal.get(ordinal);
            if ((set != null && !set.isEmpty()) || this.uncheckedByOrdinal[ordinal] > 0) {
                return all[ordinal];
            }
        }
        return this.initialStatus;
    }

    /** Snapshot copy of the tickets at a status. */
    public synchronized Set<ItemTicket> getTicketsForStatus(ItemStatus<K, V, Ctx> status) {
        Objects.requireNonNull(status, "status");
        Set<ItemTicket> set = this.setFor(status, false);
        return set == null ? new HashSet<>() : new HashSet<>(set);
    }

    /** Snapshot copy of the tickets at a status, as an array. */
    public ItemTicket[] getTicketsForStatusArrayCopy(ItemStatus<K, V, Ctx> status) {
        return this.getTicketsForStatus(status).toArray(new ItemTicket[0]);
    }

    synchronized boolean isEmpty() {
        for (Set<ItemTicket> set : this.ticketsByOrdinal) {
            if (set != null && !set.isEmpty()) {
                return false;
            }
        }
        for (int count : this.uncheckedByOrdinal) {
            if (count > 0) {
                return false;
            }
        }
        return true;
    }

    /** Drop all interest; the target falls back to the initial status. */
    synchronized void reset() {
        for (int i = 0; i < this.ticketsByOrdinal.size(); i++) {
            this.ticketsByOrdinal.set(i, null);
            this.uncheckedByOrdinal[i] = 0;
        }
    }

    synchronized void assertEmpty() {
        Assertions.assertTrue(this.isEmpty(), "TicketSet is not empty");
    }
}
