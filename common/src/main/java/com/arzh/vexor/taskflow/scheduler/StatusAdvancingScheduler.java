package com.arzh.vexor.taskflow.scheduler;

import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Scheduler;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Drives keyed items up and down an ordered status ladder.
 *
 * <p>Interest in an item at a status is expressed with tickets; the
 * highest ticketed status is the target. The scheduler walks an item one
 * status at a time toward its target: before each upgrade step it holds
 * dependency tickets on the declared dependencies and waits for them,
 * then runs the status transition asynchronously. When interest goes
 * away the item unwinds step by step, releasing dependencies, and an
 * item resting at the unloaded status with no interest is removed.
 *
 * <p>All per-item decisions run on the item's critical section, so one
 * item never has two transactions in flight; different items proceed in
 * parallel on the background executor.
 */
public abstract class StatusAdvancingScheduler<K, V, Ctx, UserData> {

    /** Shared do-nothing runnable, handy as a ticket callback. */
    public static final Runnable NO_OP = () -> {
    };

    private final ObjectFactory objectFactory;
    private final ConcurrentMap<K, ItemHolder<K, V, Ctx, UserData>> items;
    private volatile Scheduler backgroundScheduler;

    protected StatusAdvancingScheduler() {
        this(new ObjectFactory.DefaultObjectFactory());
    }

    protected StatusAdvancingScheduler(ObjectFactory objectFactory) {
        this.objectFactory = Objects.requireNonNull(objectFactory, "objectFactory");
        this.items = objectFactory.createConcurrentHashMap();
    }

    // ---- subclass hooks -------------------------------------------------------

    /** Executor for ticks and asynchronous transition work. */
    protected abstract Executor getBackgroundExecutor();

    /** RxJava view of {@link #getBackgroundExecutor()}. */
    protected Scheduler getSchedulerBackedByBackgroundExecutor() {
        Scheduler scheduler = this.backgroundScheduler;
        if (scheduler == null) {
            synchronized (this) {
                scheduler = this.backgroundScheduler;
                if (scheduler == null) {
                    scheduler = Schedulers.from(this.getBackgroundExecutor());
                    this.backgroundScheduler = scheduler;
                }
            }
        }
        return scheduler;
    }

    /** Bottom rung of the status ladder. */
    protected abstract ItemStatus<K, V, Ctx> getUnloadedStatus();

    /** Build the context handed to one transition step. */
    protected abstract Ctx makeContext(ItemHolder<K, V, Ctx, UserData> holder,
                                       ItemStatus<K, V, Ctx> nextStatus,
                                       KeyStatusPair<K, V, Ctx>[] dependencies,
                                       boolean isUpgrade);

    /**
     * Verdict for a failed transition step. {@code PROCEED} treats the
     * step as done; {@code MARK_BROKEN} flags the item broken and stops
     * upward movement until its target falls back to unloaded.
     */
    protected ExceptionHandlingAction handleTransactionException(
            ItemHolder<K, V, Ctx, UserData> holder, ItemStatus<K, V, Ctx> nextStatus,
            boolean isUpgrade, Throwable throwable) {
        return ExceptionHandlingAction.MARK_BROKEN;
    }

    /** Last-resort sink for errors in the scheduler machinery itself. */
    protected void handleUnrecoverableException(Throwable throwable) {
        throwable.printStackTrace();
    }

    /** Called right after a holder is constructed, before it is visible. */
    protected void onItemConstruct(ItemHolder<K, V, Ctx, UserData> holder) {
    }

    /** Called after a holder has been inserted and is visible. */
    protected void onItemCreation(ItemHolder<K, V, Ctx, UserData> holder) {
    }

    /** Called when a holder is removed, before it is released. */
    protected void onItemRemoval(ItemHolder<K, V, Ctx, UserData> holder) {
    }

    /** Called after an item reaches a status by upgrading. */
    protected void onItemUpgrade(ItemHolder<K, V, Ctx, UserData> holder,
                                 ItemStatus<K, V, Ctx> statusReached) {
    }

    /** Called after an item reaches a status by downgrading. */
    protected void onItemDowngrade(ItemHolder<K, V, Ctx, UserData> holder,
                                   ItemStatus<K, V, Ctx> statusReached) {
    }

    /** Re-tick every known holder. */
    protected void wakeUp() {
        for (ItemHolder<K, V, Ctx, UserData> holder : this.items.values()) {
            holder.tryMarkDirty(this);
        }
    }

    // ---- public API -------------------------------------------------------------

    /** Existing holder for a key, or {@code null}; never creates one. */
    public ItemHolder<K, V, Ctx, UserData> getHolder(K key) {
        Objects.requireNonNull(key, "key");
        return this.items.get(key);
    }

    public int itemCount() {
        return this.items.size();
    }

    public ItemHolder<K, V, Ctx, UserData> addTicket(
            K key, ItemStatus<K, V, Ctx> targetStatus, Runnable callback) {
        return this.addTicket(key, ItemTicket.TicketType.EXTERNAL, key, targetStatus, callback);
    }

    public ItemHolder<K, V, Ctx, UserData> addTicket(
            K key, Object source, ItemStatus<K, V, Ctx> targetStatus, Runnable callback) {
        return this.addTicket(key, ItemTicket.TicketType.EXTERNAL, source, targetStatus, callback);
    }

    public ItemHolder<K, V, Ctx, UserData> addTicket(
            K key, ItemTicket.TicketType type, Object source,
            ItemStatus<K, V, Ctx> targetStatus, Runnable callback) {
        return this.addTicket0(key, targetStatus, new ItemTicket(type, source, callback));
    }

    public ItemHolder<K, V, Ctx, UserData> addTicket0(
            K key, ItemStatus<K, V, Ctx> targetStatus, ItemTicket ticket) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(targetStatus, "targetStatus");
        Objects.requireNonNull(ticket, "ticket");
        for (int attempt = 0; ; attempt++) {
            ItemHolder<K, V, Ctx, UserData> holder = this.getOrCreateHolder(key);
            try {
                holder.addTicket(targetStatus, ticket);
                holder.markDirty(this);
                return holder;
            } catch (AssertionError e) {
                // Lost a race with removal of this holder; retry fresh.
                if (holder.isOpen() || attempt >= 4) {
                    throw e;
                }
                this.items.remove(key, holder);
            }
        }
    }

    public void removeTicket(K key, ItemStatus<K, V, Ctx> targetStatus) {
        this.removeTicket(key, ItemTicket.TicketType.EXTERNAL, key, targetStatus);
    }

    public void removeTicket(K key, ItemTicket.TicketType type, Object source,
                             ItemStatus<K, V, Ctx> targetStatus) {
        this.removeTicket0(key, targetStatus, new ItemTicket(type, source, null));
    }

    public void removeTicket0(K key, ItemStatus<K, V, Ctx> targetStatus, ItemTicket ticket) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(targetStatus, "targetStatus");
        Objects.requireNonNull(ticket, "ticket");
        ItemHolder<K, V, Ctx, UserData> holder = this.items.get(key);
        if (holder == null || !holder.isOpen()) {
            return;
        }
        try {
            holder.removeTicket(targetStatus, ticket);
        } catch (AssertionError e) {
            if (holder.isOpen()) {
                throw e;
            }
            return;
        }
        holder.tryMarkDirty(this);
    }

    public void swapTicket(K key, ItemStatus<K, V, Ctx> origStatus, ItemTicket orig,
                           ItemStatus<K, V, Ctx> targetStatus, ItemTicket ticket) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(origStatus, "origStatus");
        Objects.requireNonNull(orig, "orig");
        Objects.requireNonNull(targetStatus, "targetStatus");
        Objects.requireNonNull(ticket, "ticket");
        for (int attempt = 0; ; attempt++) {
            ItemHolder<K, V, Ctx, UserData> holder = this.getOrCreateHolder(key);
            try {
                holder.swapTicket(origStatus, orig, targetStatus, ticket);
                holder.markDirty(this);
                return;
            } catch (AssertionError e) {
                if (holder.isOpen() || attempt >= 4) {
                    throw e;
                }
                this.items.remove(key, holder);
            }
        }
    }

    // ---- holder management --------------------------------------------------------

    private ItemHolder<K, V, Ctx, UserData> createHolder0(K key) {
        ItemHolder<K, V, Ctx, UserData> holder = new ItemHolder<>(
                this.getUnloadedStatus(), key, this.objectFactory, this.getBackgroundExecutor());
        this.onItemConstruct(holder);
        return holder;
    }

    private ItemHolder<K, V, Ctx, UserData> getOrCreateHolder(K key) {
        ItemHolder<K, V, Ctx, UserData> holder = this.items.get(key);
        if (holder != null) {
            return holder;
        }
        ItemHolder<K, V, Ctx, UserData> created = this.createHolder0(key);
        ItemHolder<K, V, Ctx, UserData> existing = this.items.putIfAbsent(key, created);
        if (existing != null) {
            return existing;
        }
        this.onItemCreation(created);
        return created;
    }

    // ---- tick ------------------------------------------------------------------------

    /** Entry point used by {@link ItemHolder#markDirty}; runs on the critical section. */
    void tickHolder0(ItemHolder<K, V, Ctx, UserData> holder) {
        try {
            this.tick0(holder);
        } catch (Throwable t) {
            this.handleUnrecoverableException(t);
        }
    }

    private void tick0(ItemHolder<K, V, Ctx, UserData> holder) {
        if (!holder.isOpen()) {
            return;
        }
        ItemStatus<K, V, Ctx> current = holder.getStatus();
        ItemStatus<K, V, Ctx> target = holder.getTargetStatus();

        if (holder.hasRunningAction()) {
            ItemStatus<K, V, Ctx> changing = holder.changingStatusTo();
            if (changing != null && !isStillWanted(current, target, changing)) {
                holder.tryCancelAction();
            }
            holder.consolidateMarkDirty(this);
            return;
        }
        // The tick itself counts as busy; anything beyond that is an
        // operation we should let finish first.
        if (holder.busyRefCounter().count() > 1) {
            holder.consolidateMarkDirty(this);
            return;
        }

        if (current == target) {
            if (current == this.getUnloadedStatus() && holder.hasNoTickets()) {
                if (holder.isDependencyDirty()) {
                    holder.scheduleFlushDependencyCache(this);
                    holder.consolidateMarkDirty(this);
                    return;
                }
                if (!holder.holdsDependency()
                        && this.items.remove(holder.getKey(), holder)) {
                    try {
                        this.onItemRemoval(holder);
                    } finally {
                        holder.release();
                    }
                }
            }
            return;
        }

        boolean broken = (holder.getFlags() & ItemHolder.FLAG_BROKEN) != 0;
        if (target.ordinal() > current.ordinal()) {
            if (broken) {
                return;
            }
            ItemStatus<K, V, Ctx> next = this.getNextStatus(current, target);
            if (next != null) {
                this.advanceStatus0(holder, current, next);
            }
        } else {
            ItemStatus<K, V, Ctx> next = current.getPrev();
            if (next != null) {
                this.downgradeStatus0(holder, current, next);
            }
        }
    }

    private static boolean isStillWanted(ItemStatus<?, ?, ?> current,
                                         ItemStatus<?, ?, ?> target,
                                         ItemStatus<?, ?, ?> changing) {
        if (changing.ordinal() > current.ordinal()) {
            return target.ordinal() > current.ordinal();
        }
        if (changing.ordinal() < current.ordinal()) {
            return target.ordinal() < current.ordinal();
        }
        return false;
    }

    private ItemStatus<K, V, Ctx> getNextStatus(ItemStatus<K, V, Ctx> current,
                                                ItemStatus<K, V, Ctx> target) {
        Objects.requireNonNull(target, "target");
        return target.ordinal() > current.ordinal() ? current.getNext() : current.getPrev();
    }

    // ---- dependency bookkeeping ---------------------------------------------------------

    private void reconcileDependencies(ItemHolder<K, V, Ctx, UserData> holder,
                                       ItemStatus<K, V, Ctx> status,
                                       KeyStatusPair<K, V, Ctx>[] dependencies) {
        KeyStatusPair<K, V, Ctx>[] previous = holder.getDependencies(status);
        List<KeyStatusPair<K, V, Ctx>> previousList =
                previous == null ? List.of() : List.of(previous);
        List<KeyStatusPair<K, V, Ctx>> nextList = List.of(dependencies);
        for (KeyStatusPair<K, V, Ctx> dependency : nextList) {
            if (dependency.key().equals(holder.getKey())) {
                continue;
            }
            if (!previousList.contains(dependency)) {
                holder.addDependencyTicket(this, dependency.key(), dependency.status(),
                        new ItemTicket(ItemTicket.TicketType.DEPENDENCY, holder.getKey(), null));
            }
        }
        for (KeyStatusPair<K, V, Ctx> dependency : previousList) {
            if (!nextList.contains(dependency)) {
                holder.removeDependencyTicket(dependency.key(), dependency.status());
            }
        }
        holder.setDependencies(status, dependencies);
        holder.flushDependencyCache0(this);
    }

    private void releaseDependencies(ItemHolder<K, V, Ctx, UserData> holder,
                                     ItemStatus<K, V, Ctx> status) {
        KeyStatusPair<K, V, Ctx>[] dependencies = holder.getDependencies(status);
        if (dependencies != null) {
            for (KeyStatusPair<K, V, Ctx> dependency : dependencies) {
                holder.removeDependencyTicket(dependency.key(), dependency.status());
            }
        }
        holder.setDependencies(status, null);
        holder.flushDependencyCache0(this);
    }

    private void clearDependencies0(ItemHolder<K, V, Ctx, UserData> holder,
                                    ItemStatus<K, V, Ctx> fromStatus) {
        ItemStatus<K, V, Ctx>[] all = fromStatus.getAllStatuses();
        for (int ordinal = fromStatus.ordinal(); ordinal < all.length; ordinal++) {
            this.releaseDependencies(holder, all[ordinal]);
        }
    }

    // ---- transactions ----------------------------------------------------------------------

    private void advanceStatus0(ItemHolder<K, V, Ctx, UserData> holder,
                                ItemStatus<K, V, Ctx> current,
                                ItemStatus<K, V, Ctx> nextStatus) {
        KeyStatusPair<K, V, Ctx>[] declared = nextStatus.getDependencies(holder);
        @SuppressWarnings("unchecked")
        KeyStatusPair<K, V, Ctx>[] dependencies =
                declared == null ? ItemStatus.EMPTY_DEPENDENCIES : declared;
        this.reconcileDependencies(holder, nextStatus, dependencies);

        List<CompletableFuture<Void>> dependencyFutures = new ArrayList<>();
        for (KeyStatusPair<K, V, Ctx> dependency : dependencies) {
            if (dependency.key().equals(holder.getKey())
                    && dependency.status().ordinal() <= nextStatus.ordinal()) {
                continue;
            }
            ItemHolder<K, V, Ctx, UserData> dependencyHolder = this.items.get(dependency.key());
            if (dependencyHolder != null) {
                dependencyFutures.add(dependencyHolder.getFutureForStatus0(dependency.status()));
            }
        }

        Completable waitForDependencies = dependencyFutures.isEmpty()
                ? Completable.complete()
                : Completable.fromCompletionStage(
                        CompletableFuture.allOf(dependencyFutures.toArray(new CompletableFuture[0])));

        Function<Cancellable, Completable> transaction = cancellable ->
                waitForDependencies.andThen(Completable.defer(() -> {
                    Ctx context = this.makeContext(holder, nextStatus, dependencies, true);
                    Completable upgrade = Objects.requireNonNull(
                            nextStatus.upgradeToThis(context, cancellable),
                            "upgradeToThis returned null");
                    return upgrade.andThen(Completable.defer(() -> Objects.requireNonNull(
                            nextStatus.postUpgradeToThis(context),
                            "postUpgradeToThis returned null")));
                }));
        this.runTransaction(holder, nextStatus, true, transaction,
                () -> {
                    holder.setStatus(nextStatus, false);
                    this.onItemUpgrade(holder, nextStatus);
                });
    }

    private void downgradeStatus0(ItemHolder<K, V, Ctx, UserData> holder,
                                  ItemStatus<K, V, Ctx> current,
                                  ItemStatus<K, V, Ctx> nextStatus) {
        KeyStatusPair<K, V, Ctx>[] recorded = holder.getDependencies(current);
        @SuppressWarnings("unchecked")
        KeyStatusPair<K, V, Ctx>[] dependencies = recorded != null
                ? recorded
                : (current.getDependencies(holder) == null
                        ? ItemStatus.EMPTY_DEPENDENCIES : current.getDependencies(holder));

        Function<Cancellable, Completable> transaction = cancellable -> Completable.defer(() -> {
            Ctx context = this.makeContext(holder, nextStatus, dependencies, false);
            Completable pre = Objects.requireNonNull(
                    current.preDowngradeFromThis(context, cancellable),
                    "preDowngradeFromThis returned null");
            return pre.andThen(Completable.defer(() -> Objects.requireNonNull(
                    current.downgradeFromThis(context, cancellable),
                    "downgradeFromThis returned null")));
        });
        this.runTransaction(holder, nextStatus, false, transaction,
                () -> {
                    holder.setStatus(nextStatus, false);
                    this.releaseDependencies(holder, current);
                    if (nextStatus == this.getUnloadedStatus()) {
                        holder.clearFlag(ItemHolder.FLAG_BROKEN);
                        this.clearDependencies0(holder, nextStatus);
                    }
                    this.onItemDowngrade(holder, nextStatus);
                });
    }

    /**
     * Submit one status transaction and wire its outcome: success applies
     * {@code onSuccess}; cancellation abandons the step; other failures
     * go through {@link #handleTransactionException}. Afterwards the
     * holder re-ticks to continue toward its target, except when marked
     * broken, where it parks until its tickets change.
     */
    private void runTransaction(ItemHolder<K, V, Ctx, UserData> holder,
                                ItemStatus<K, V, Ctx> nextStatus,
                                boolean isUpgrade,
                                Function<Cancellable, Completable> transactionFactory,
                                Runnable onSuccess) {
        Cancellable cancellable = new Cancellable();
        holder.submitAction(cancellable, nextStatus);
        AtomicBoolean remark = new AtomicBoolean(true);
        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<Disposable> subscription = new AtomicReference<>();
        cancellable.setup(() -> {
            Disposable disposable = subscription.get();
            if (disposable != null) {
                disposable.dispose();
            }
        });

        Completable wired = transactionFactory.apply(cancellable).doFinally(() -> {
            if (finished.compareAndSet(false, true)) {
                try {
                    if (holder.isOpen() && holder.hasRunningAction()) {
                        holder.finishAction();
                    }
                } catch (Throwable t) {
                    this.handleUnrecoverableException(t);
                }
                if (remark.get()) {
                    holder.tryMarkDirty(this);
                }
            }
        });

        Disposable disposable = wired.subscribe(
                () -> {
                        try {
                            if (cancellable.complete()) {
                                onSuccess.run();
                            }
                        } catch (Throwable t) {
                            this.handleUnrecoverableException(t);
                        }
                },
                error -> {
                        try {
                            this.handleTransactionFailure(holder, nextStatus, isUpgrade,
                                    cancellable, error, onSuccess, remark);
                        } catch (Throwable t) {
                            this.handleUnrecoverableException(t);
                        }
                });
        subscription.set(disposable);
        if (cancellable.isCancelled()) {
            disposable.dispose();
        }
    }

    private void handleTransactionFailure(ItemHolder<K, V, Ctx, UserData> holder,
                                          ItemStatus<K, V, Ctx> nextStatus,
                                          boolean isUpgrade,
                                          Cancellable cancellable,
                                          Throwable error,
                                          Runnable onSuccess,
                                          AtomicBoolean remark) {
        Throwable cause = unwrap(error);
        if (cancellable.isCancelled() || cause instanceof CancellationException) {
            // Abandoned step: status unchanged, re-tick re-evaluates.
            return;
        }
        ExceptionHandlingAction action = this.tryHandleTransactionException(
                holder, nextStatus, isUpgrade, cause);
        if (action == ExceptionHandlingAction.PROCEED) {
            holder.setFlag(ItemHolder.FLAG_HAVE_RETRIED);
            if (cancellable.complete()) {
                onSuccess.run();
            }
        } else {
            remark.set(false);
            holder.setFlag(ItemHolder.FLAG_BROKEN);
            holder.failPendingFutures(cause);
            cancellable.complete();
        }
    }

    private ExceptionHandlingAction tryHandleTransactionException(
            ItemHolder<K, V, Ctx, UserData> holder, ItemStatus<K, V, Ctx> nextStatus,
            boolean isUpgrade, Throwable throwable) {
        try {
            ExceptionHandlingAction action =
                    this.handleTransactionException(holder, nextStatus, isUpgrade, throwable);
            return action != null ? action : ExceptionHandlingAction.MARK_BROKEN;
        } catch (Throwable t) {
            this.handleUnrecoverableException(t);
            return ExceptionHandlingAction.MARK_BROKEN;
        }
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }
}
