package com.arzh.vexor.orbmerge.api.events;

/** A handler that turns an event of type {@code T} into a result {@code U}. */
public interface OrbEventHandler<T, U> {

    U handle(T event);
}
