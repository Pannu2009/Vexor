package com.arzh.vexor.taskflow.scheduler;

import io.reactivex.rxjava3.core.Completable;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * One rung of an item's status ladder. Implementations are typically
 * enums whose constants are the ladder, bottom first.
 *
 * <p>Transitions are asynchronous: completing the returned
 * {@link Completable} means the step is done, erroring means it failed.
 * If the supplied {@link Cancellable} is cancelled, the work should
 * abandon promptly; erroring with {@code CancellationException} is the
 * expected way to report that.
 */
public interface ItemStatus<K, V, Ctx> {

    @SuppressWarnings("rawtypes")
    KeyStatusPair[] EMPTY_DEPENDENCIES = new KeyStatusPair[0];

    /** The full ladder, ascending. Ordinals index into this array. */
    ItemStatus<K, V, Ctx>[] getAllStatuses();

    /** This rung's index in {@link #getAllStatuses()}. */
    int ordinal();

    /** Neighbouring rung below, or {@code null} at the bottom. */
    default ItemStatus<K, V, Ctx> getPrev() {
        int ordinal = this.ordinal();
        return ordinal <= 0 ? null : this.getAllStatuses()[ordinal - 1];
    }

    /** Neighbouring rung above, or {@code null} at the top. */
    default ItemStatus<K, V, Ctx> getNext() {
        ItemStatus<K, V, Ctx>[] all = this.getAllStatuses();
        int ordinal = this.ordinal();
        return ordinal >= all.length - 1 ? null : all[ordinal + 1];
    }

    /** Async work to enter this status from the one below. */
    Completable upgradeToThis(Ctx context, Cancellable cancellable);

    /** Async follow-up after a successful upgrade to this status. */
    Completable postUpgradeToThis(Ctx context);

    /** Async preparation to leave this status downward. */
    Completable preDowngradeFromThis(Ctx context, Cancellable cancellable);

    /** Async work to leave this status downward. */
    Completable downgradeFromThis(Ctx context, Cancellable cancellable);

    /**
     * Dependencies that must hold to enter and remain at this status.
     * Return {@link #EMPTY_DEPENDENCIES} for none.
     */
    KeyStatusPair<K, V, Ctx>[] getDependencies(ItemHolder<K, V, Ctx, ?> holder);

    /** Dependencies newly required at this status versus the recorded set. */
    default KeyStatusPair<K, V, Ctx>[] getDependenciesToAdd(ItemHolder<K, V, Ctx, ?> holder) {
        return diff(this.getDependencies(holder), holder.getDependencies(this));
    }

    /** Recorded dependencies at this status that are no longer required. */
    default KeyStatusPair<K, V, Ctx>[] getDependenciesToRemove(ItemHolder<K, V, Ctx, ?> holder) {
        return diff(holder.getDependencies(this), this.getDependencies(holder));
    }

    private static <K, V, Ctx> KeyStatusPair<K, V, Ctx>[] diff(
            KeyStatusPair<K, V, Ctx>[] from, KeyStatusPair<K, V, Ctx>[] subtract) {
        Set<KeyStatusPair<K, V, Ctx>> result = new LinkedHashSet<>();
        if (from != null) {
            for (KeyStatusPair<K, V, Ctx> pair : from) {
                if (pair != null) {
                    result.add(pair);
                }
            }
        }
        if (subtract != null) {
            for (KeyStatusPair<K, V, Ctx> pair : subtract) {
                result.remove(pair);
            }
        }
        @SuppressWarnings("unchecked")
        KeyStatusPair<K, V, Ctx>[] array = result.toArray(new KeyStatusPair[0]);
        return array;
    }
}
