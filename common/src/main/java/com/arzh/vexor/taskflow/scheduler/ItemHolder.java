package com.arzh.vexor.taskflow.scheduler;

import com.arzh.vexor.taskflow.structs.OneTaskAtATimeExecutor;
import com.arzh.vexor.taskflow.util.Assertions;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Scheduler;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Per-key state for {@link StatusAdvancingScheduler}: current status,
 * ticketed target, item/user-data slots, per-status futures and recorded
 * dependencies, busy tracking, flags, a refcounted dependency-ticket
 * cache, and a serial critical-section executor.
 *
 * <p>Ticket callbacks fire once per ticket per holder, when the item
 * first reaches at least the ticketed status (immediately on adding, if
 * already there). Most mutating methods assert the holder is still open;
 * plain accessors keep working after removal.
 */
public class ItemHolder<K, V, Ctx, UserData> {

    /** Used to fail futures when an item unloads or is removed. */
    public static final IllegalStateException UNLOADED_EXCEPTION =
            new IllegalStateException("Item is unloaded");

    public static final int FLAG_REMOVED = 1;
    public static final int FLAG_BROKEN = 2;
    public static final int FLAG_HAVE_RETRIED = 4;

    private record Action<C>(Cancellable cancellable, ItemStatus<?, ?, C> status) {
    }

    private record DependencyAction<K, V, Ctx>(K key, ItemStatus<K, V, Ctx> status,
                                              ItemTicket ticket, boolean add) {
    }

    private static final class DependencyEntry {
        private int desired;
        private boolean applied;
        private ItemTicket ticket;
    }

    private final K key;
    private final ItemStatus<K, V, Ctx> unloadedStatus;
    private final TicketSet<K, V, Ctx> tickets;
    private final AtomicReference<V> item = new AtomicReference<>();
    private final AtomicReference<UserData> userData = new AtomicReference<>();
    private final BusyRefCounter busyRefCounter = new BusyRefCounter();
    private final AtomicInteger flags = new AtomicInteger(0);
    private final CompletableFuture<Void>[] futures;
    private final KeyStatusPair<K, V, Ctx>[][] dependencies;
    private final Set<ItemTicket> firedTickets = new HashSet<>();
    private final OneTaskAtATimeExecutor criticalSectionExecutor;
    private final Scheduler criticalSectionScheduler;
    private final AtomicBoolean dirtyScheduled = new AtomicBoolean(false);

    private volatile ItemStatus<K, V, Ctx> status;
    private volatile Action<Ctx> runningAction;

    // Dependency-ticket cache, guarded by dependencyMonitor.
    private final Object dependencyMonitor = new Object();
    private final Map<KeyStatusPair<K, V, Ctx>, DependencyEntry> dependencyCache = new HashMap<>();
    private boolean dependencyDirty;

    @SuppressWarnings("unchecked")
    ItemHolder(ItemStatus<K, V, Ctx> initialStatus, K key, ObjectFactory objectFactory,
               Executor backgroundExecutor) {
        this.unloadedStatus = Objects.requireNonNull(initialStatus, "initialStatus");
        this.status = initialStatus;
        this.key = Objects.requireNonNull(key, "key");
        Objects.requireNonNull(objectFactory, "objectFactory");
        Objects.requireNonNull(backgroundExecutor, "backgroundExecutor");
        this.tickets = new TicketSet<>(initialStatus, objectFactory);
        int count = initialStatus.getAllStatuses().length;
        this.futures = new CompletableFuture[count];
        this.dependencies = new KeyStatusPair[count][];
        this.criticalSectionExecutor =
                new OneTaskAtATimeExecutor(objectFactory.newMPSCQueue(), backgroundExecutor);
        this.criticalSectionScheduler = Schedulers.from(this.criticalSectionExecutor);
    }

    // ---- plain accessors -------------------------------------------------

    public K getKey() {
        return this.key;
    }

    public ItemStatus<K, V, Ctx> getStatus() {
        return this.status;
    }

    public ItemStatus<K, V, Ctx> getTargetStatus() {
        return this.tickets.getTargetStatus();
    }

    /** Destination of the in-flight transaction, or {@code null}. */
    @SuppressWarnings("unchecked")
    public ItemStatus<K, V, Ctx> changingStatusTo() {
        this.assertOpen();
        Action<Ctx> action = this.runningAction;
        return action == null ? null : (ItemStatus<K, V, Ctx>) action.status();
    }

    public boolean isBusy() {
        this.assertOpen();
        return this.busyRefCounter.isBusy();
    }

    public AtomicReference<V> getItem() {
        return this.item;
    }

    public AtomicReference<UserData> getUserData() {
        return this.userData;
    }

    public int getFlags() {
        return this.flags.get();
    }

    public void setFlag(int flag) {
        this.assertOpen();
        this.flags.getAndUpdate(current -> current | flag);
    }

    public void clearFlag(int flag) {
        this.assertOpen();
        Assertions.assertTrue((flag & FLAG_REMOVED) == 0, "Cannot clear FLAG_REMOVED");
        this.flags.getAndUpdate(current -> current & ~flag);
    }

    public boolean isOpen() {
        return (this.flags.get() & FLAG_REMOVED) == 0;
    }

    private void assertOpen() {
        Assertions.assertTrue(this.isOpen(), "ItemHolder is removed");
    }

    BusyRefCounter busyRefCounter() {
        return this.busyRefCounter;
    }

    // ---- tickets ----------------------------------------------------------

    public void addTicket(ItemStatus<K, V, Ctx> targetStatus, ItemTicket ticket) {
        this.assertOpen();
        Objects.requireNonNull(targetStatus, "targetStatus");
        Objects.requireNonNull(ticket, "ticket");
        boolean fire;
        synchronized (this) {
            this.tickets.checkAdd(targetStatus, ticket);
            fire = this.status.ordinal() >= targetStatus.ordinal()
                    && this.firedTickets.add(ticket);
        }
        this.validateRequestedFutures(targetStatus);
        if (fire) {
            ticket.consumeCallback();
        }
    }

    public void removeTicket(ItemStatus<K, V, Ctx> targetStatus, ItemTicket ticket) {
        this.assertOpen();
        Objects.requireNonNull(targetStatus, "targetStatus");
        Objects.requireNonNull(ticket, "ticket");
        synchronized (this) {
            this.tickets.checkRemove(targetStatus, ticket);
        }
    }

    public void swapTicket(ItemStatus<K, V, Ctx> origStatus, ItemTicket orig,
                           ItemStatus<K, V, Ctx> targetStatus, ItemTicket ticket) {
        this.assertOpen();
        Objects.requireNonNull(origStatus, "origStatus");
        Objects.requireNonNull(orig, "orig");
        Objects.requireNonNull(targetStatus, "targetStatus");
        Objects.requireNonNull(ticket, "ticket");
        boolean fire;
        synchronized (this) {
            this.tickets.checkRemove(origStatus, orig);
            this.tickets.checkAdd(targetStatus, ticket);
            fire = this.status.ordinal() >= targetStatus.ordinal()
                    && this.firedTickets.add(ticket);
        }
        this.validateRequestedFutures(targetStatus);
        if (fire) {
            ticket.consumeCallback();
        }
    }

    boolean hasNoTickets() {
        return this.tickets.isEmpty();
    }

    // ---- busy / ops --------------------------------------------------------

    public void submitOp(CompletionStage<Void> op) {
        this.assertOpen();
        Objects.requireNonNull(op, "op");
        this.busyRefCounter.incrementRefCount();
        op.whenComplete((unused, throwable) -> this.busyRefCounter.decrementRefCount());
    }

    public void subscribeOp(Completable op) {
        this.assertOpen();
        Objects.requireNonNull(op, "op");
        this.busyRefCounter.incrementRefCount();
        op.onErrorComplete().subscribe(this.busyRefCounter::decrementRefCount);
    }

    /** Completes when this holder next becomes idle. */
    public CompletableFuture<Void> getOpFuture() {
        this.assertOpen();
        CompletableFuture<Void> future = new CompletableFuture<>();
        this.busyRefCounter.addListenerOnce(() -> future.complete(null));
        return future;
    }

    public void submitOpListener(Runnable runnable) {
        this.assertOpen();
        this.busyRefCounter.addListener(runnable);
    }

    /** Re-tick this holder once it becomes idle (now, if already idle). */
    public void consolidateMarkDirty(StatusAdvancingScheduler<K, V, Ctx, UserData> scheduler) {
        this.assertOpen();
        Objects.requireNonNull(scheduler, "scheduler");
        this.busyRefCounter.addListenerOnce(() -> {
            if (this.isOpen()) {
                this.markDirty(scheduler);
            }
        });
    }

    // ---- in-flight action ---------------------------------------------------

    public void submitAction(Cancellable cancellation, ItemStatus<K, V, Ctx> status) {
        this.assertOpen();
        Objects.requireNonNull(cancellation, "cancellation");
        Objects.requireNonNull(status, "status");
        synchronized (this) {
            Assertions.assertTrue(this.runningAction == null,
                    "Only one action can happen at a time");
            this.runningAction = new Action<>(cancellation, status);
        }
        this.busyRefCounter.incrementRefCount();
    }

    public void finishAction() {
        this.assertOpen();
        synchronized (this) {
            Assertions.assertTrue(this.runningAction != null,
                    "No action is present when trying to finish an action");
            this.runningAction = null;
        }
        this.busyRefCounter.decrementRefCount();
    }

    public void tryCancelAction() {
        this.assertOpen();
        Action<Ctx> action = this.runningAction;
        if (action != null) {
            action.cancellable().cancel();
        }
    }

    boolean hasRunningAction() {
        return this.runningAction != null;
    }

    // ---- critical section / dirty marking ------------------------------------

    public Executor getCriticalSectionExecutor() {
        this.assertOpen();
        return this.criticalSectionExecutor;
    }

    public Scheduler getCriticalSectionScheduler() {
        this.assertOpen();
        return this.criticalSectionScheduler;
    }

    public void executeCriticalSectionAndBusy(Runnable command) {
        this.assertOpen();
        Objects.requireNonNull(command, "command");
        this.busyRefCounter.incrementRefCount();
        this.criticalSectionExecutor.execute(() -> {
            try {
                command.run();
            } finally {
                this.busyRefCounter.decrementRefCount();
            }
        });
    }

    public void markDirty(StatusAdvancingScheduler<K, V, Ctx, UserData> scheduler) {
        this.assertOpen();
        this.markDirty0(scheduler);
    }

    /** Like {@link #markDirty} but returns false instead of asserting when closed. */
    public boolean tryMarkDirty(StatusAdvancingScheduler<K, V, Ctx, UserData> scheduler) {
        if (!this.isOpen()) {
            return false;
        }
        this.markDirty0(scheduler);
        return true;
    }

    private void markDirty0(StatusAdvancingScheduler<K, V, Ctx, UserData> scheduler) {
        Objects.requireNonNull(scheduler, "scheduler");
        if (!this.dirtyScheduled.compareAndSet(false, true)) {
            return;
        }
        this.executeCriticalSectionAndBusy(() -> {
            this.dirtyScheduled.set(false);
            if (this.isOpen()) {
                scheduler.tickHolder0(this);
            }
        });
    }

    // ---- status and futures ---------------------------------------------------

    /**
     * Record a new current status: complete futures at or below it, fire
     * their tickets, and fail futures above it ({@link #UNLOADED_EXCEPTION}
     * at the unloaded status, otherwise {@link CancellationException}).
     *
     * @return whether the status changed.
     */
    public boolean setStatus(ItemStatus<K, V, Ctx> newStatus, boolean isCancellation) {
        this.assertOpen();
        Objects.requireNonNull(newStatus, "newStatus");
        List<CompletableFuture<Void>> toComplete = new ArrayList<>();
        List<CompletableFuture<Void>> toFail = new ArrayList<>();
        List<ItemTicket> toFire = new ArrayList<>();
        synchronized (this) {
            if (this.status == newStatus) {
                return false;
            }
            this.status = newStatus;
            for (int ordinal = 0; ordinal < this.futures.length; ordinal++) {
                CompletableFuture<Void> future = this.futures[ordinal];
                if (future == null || future.isDone()) {
                    continue;
                }
                if (ordinal <= newStatus.ordinal()) {
                    toComplete.add(future);
                } else {
                    toFail.add(future);
                    this.futures[ordinal] = null;
                }
            }
            this.collectTicketsToFireLocked(newStatus, toFire);
        }
        Throwable failure = newStatus == this.unloadedStatus
                ? UNLOADED_EXCEPTION : new CancellationException();
        for (CompletableFuture<Void> future : toFail) {
            future.completeExceptionally(failure);
        }
        for (CompletableFuture<Void> future : toComplete) {
            future.complete(null);
        }
        for (ItemTicket ticket : toFire) {
            ticket.consumeCallback();
        }
        return true;
    }

    private void collectTicketsToFireLocked(ItemStatus<K, V, Ctx> reached, List<ItemTicket> out) {
        ItemStatus<K, V, Ctx>[] all = this.unloadedStatus.getAllStatuses();
        for (int ordinal = 0; ordinal <= reached.ordinal() && ordinal < all.length; ordinal++) {
            for (ItemTicket ticket : this.tickets.getTicketsForStatus(all[ordinal])) {
                if (this.firedTickets.add(ticket)) {
                    out.add(ticket);
                }
            }
        }
    }

    void finishAndFireTicketsUnsafe(ItemStatus<K, V, Ctx> reached) {
        List<ItemTicket> toFire = new ArrayList<>();
        synchronized (this) {
            this.collectTicketsToFireLocked(reached, toFire);
        }
        for (ItemTicket ticket : toFire) {
            ticket.consumeCallback();
        }
    }

    void flushUnloadedStatus(ItemStatus<K, V, Ctx> currentStatus) {
        if (currentStatus != this.unloadedStatus) {
            return;
        }
        List<CompletableFuture<Void>> toFail = new ArrayList<>();
        synchronized (this) {
            for (int ordinal = 0; ordinal < this.futures.length; ordinal++) {
                CompletableFuture<Void> future = this.futures[ordinal];
                if (future != null && !future.isDone()
                        && ordinal > this.unloadedStatus.ordinal()) {
                    toFail.add(future);
                    this.futures[ordinal] = null;
                }
            }
        }
        for (CompletableFuture<Void> future : toFail) {
            future.completeExceptionally(UNLOADED_EXCEPTION);
        }
    }

    void validateCompletedFutures(ItemStatus<K, V, Ctx> current) {
        synchronized (this) {
            for (int ordinal = 0; ordinal <= current.ordinal() && ordinal < this.futures.length; ordinal++) {
                CompletableFuture<Void> future = this.futures[ordinal];
                if (future != null && !future.isDone()) {
                    future.complete(null);
                }
            }
        }
    }

    void validateAllFutures() {
        this.validateCompletedFutures(this.status);
    }

    void validateRequestedFutures(ItemStatus<K, V, Ctx> requested) {
        // Make sure a future exists for a requested status above the
        // current one, so waiters and this holder agree on the instance.
        if (requested.ordinal() > this.status.ordinal()) {
            this.getFutureForStatus0(requested);
        }
    }

    /** Future completing when the item next reaches at least {@code status}. */
    public CompletableFuture<Void> getFutureForStatus(ItemStatus<K, V, Ctx> status) {
        this.assertOpen();
        return this.getFutureForStatus0(status);
    }

    /** Like {@link #getFutureForStatus} without the open check. */
    public CompletableFuture<Void> getFutureForStatus0(ItemStatus<K, V, Ctx> status) {
        Objects.requireNonNull(status, "status");
        synchronized (this) {
            if (this.status.ordinal() >= status.ordinal()) {
                return CompletableFuture.completedFuture(null);
            }
            int ordinal = status.ordinal();
            CompletableFuture<Void> future = this.futures[ordinal];
            if (future == null || future.isDone()) {
                future = new CompletableFuture<>();
                this.futures[ordinal] = future;
            }
            return future;
        }
    }

    /** Fail every pending future above the current status. */
    void failPendingFutures(Throwable failure) {
        List<CompletableFuture<Void>> toFail = new ArrayList<>();
        synchronized (this) {
            for (int ordinal = 0; ordinal < this.futures.length; ordinal++) {
                CompletableFuture<Void> future = this.futures[ordinal];
                if (future != null && !future.isDone()
                        && ordinal > this.status.ordinal()) {
                    toFail.add(future);
                    this.futures[ordinal] = null;
                }
            }
        }
        for (CompletableFuture<Void> future : toFail) {
            future.completeExceptionally(failure);
        }
    }

    // ---- recorded dependencies -------------------------------------------------

    public synchronized void setDependencies(ItemStatus<K, V, Ctx> status,
                                             KeyStatusPair<K, V, Ctx>[] dependencies) {
        this.assertOpen();
        Objects.requireNonNull(status, "status");
        this.dependencies[status.ordinal()] = dependencies == null ? null : dependencies.clone();
    }

    public synchronized KeyStatusPair<K, V, Ctx>[] getDependencies(ItemStatus<K, V, Ctx> status) {
        this.assertOpen();
        Objects.requireNonNull(status, "status");
        KeyStatusPair<K, V, Ctx>[] recorded = this.dependencies[status.ordinal()];
        return recorded == null ? null : recorded.clone();
    }

    // ---- dependency-ticket cache -------------------------------------------------

    /**
     * Record that this holder needs a ticket on {@code key} at
     * {@code status}. Refcounted: repeated requests produce one ticket on
     * the dependency, applied when the cache is flushed.
     */
    public void addDependencyTicket(StatusAdvancingScheduler<K, V, Ctx, ?> scheduler,
                                    K key, ItemStatus<K, V, Ctx> status, ItemTicket ticket) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(ticket, "ticket");
        synchronized (this.dependencyMonitor) {
            DependencyEntry entry = this.dependencyCache.computeIfAbsent(
                    new KeyStatusPair<>(key, status), unused -> new DependencyEntry());
            entry.desired++;
            if (entry.ticket == null) {
                entry.ticket = ticket;
            }
            this.dependencyDirty = true;
        }
        if (scheduler != null && this.isOpen()) {
            this.scheduleFlushDependencyCache(scheduler);
        }
    }

    /** Drop one reference to a dependency ticket; removal happens on flush. */
    public void removeDependencyTicket(K key, ItemStatus<K, V, Ctx> status) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(status, "status");
        synchronized (this.dependencyMonitor) {
            DependencyEntry entry = this.dependencyCache.get(new KeyStatusPair<>(key, status));
            if (entry != null && entry.desired > 0) {
                entry.desired--;
                this.dependencyDirty = true;
            }
        }
    }

    public boolean isDependencyDirty() {
        synchronized (this.dependencyMonitor) {
            return this.dependencyDirty;
        }
    }

    public boolean holdsDependency() {
        synchronized (this.dependencyMonitor) {
            for (DependencyEntry entry : this.dependencyCache.values()) {
                if (entry.desired > 0 || entry.applied) {
                    return true;
                }
            }
            return false;
        }
    }

    public void scheduleFlushDependencyCache(StatusAdvancingScheduler<K, V, Ctx, ?> scheduler) {
        Objects.requireNonNull(scheduler, "scheduler");
        this.executeCriticalSectionAndBusy(() -> this.flushDependencyCache0(scheduler));
    }

    /** Reconcile desired dependency tickets with the scheduler now. */
    public void flushDependencyCache0(StatusAdvancingScheduler<K, V, Ctx, ?> scheduler) {
        Objects.requireNonNull(scheduler, "scheduler");
        List<DependencyAction<K, V, Ctx>> pending = new ArrayList<>();
        synchronized (this.dependencyMonitor) {
            var iterator = this.dependencyCache.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<KeyStatusPair<K, V, Ctx>, DependencyEntry> mapEntry = iterator.next();
                DependencyEntry entry = mapEntry.getValue();
                KeyStatusPair<K, V, Ctx> pair = mapEntry.getKey();
                if (entry.desired > 0 && !entry.applied) {
                    entry.applied = true;
                    pending.add(new DependencyAction<>(pair.key(), pair.status(), entry.ticket, true));
                } else if (entry.desired == 0 && entry.applied) {
                    entry.applied = false;
                    pending.add(new DependencyAction<>(pair.key(), pair.status(), entry.ticket, false));
                }
                if (entry.desired == 0 && !entry.applied) {
                    iterator.remove();
                }
            }
            this.dependencyDirty = false;
        }
        for (DependencyAction<K, V, Ctx> action : pending) {
            if (action.add()) {
                scheduler.addTicket0(action.key(), action.status(), action.ticket());
            } else {
                scheduler.removeTicket0(action.key(), action.status(), action.ticket());
            }
        }
    }

    // ---- removal -------------------------------------------------------------------

    /** Mark removed, fail pending futures, and drop all tickets. */
    void release() {
        List<CompletableFuture<Void>> toFail = new ArrayList<>();
        synchronized (this) {
            this.flags.getAndUpdate(current -> current | FLAG_REMOVED);
            for (int ordinal = 0; ordinal < this.futures.length; ordinal++) {
                CompletableFuture<Void> future = this.futures[ordinal];
                if (future != null && !future.isDone()) {
                    toFail.add(future);
                    this.futures[ordinal] = null;
                }
            }
            this.tickets.reset();
            this.firedTickets.clear();
        }
        for (CompletableFuture<Void> future : toFail) {
            future.completeExceptionally(UNLOADED_EXCEPTION);
        }
    }
}
