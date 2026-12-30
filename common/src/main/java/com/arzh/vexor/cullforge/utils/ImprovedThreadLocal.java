package com.arzh.vexor.cullforge.utils;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

public class ImprovedThreadLocal<T> extends ThreadLocal<T> {
    private static final Map<Thread, Map<ThreadLocal<?>, Object>> VALUES_BY_THREAD =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Map<ThreadLocal<?>, Object>> CURRENT_THREAD_VALUES = new ThreadLocal<>();

    private static Map<ThreadLocal<?>, Object> valuesForCurrentThread() {
        Map<ThreadLocal<?>, Object> values = CURRENT_THREAD_VALUES.get();
        if (values == null) {
            values = new WeakHashMap<>();
            VALUES_BY_THREAD.put(Thread.currentThread(), values);
            CURRENT_THREAD_VALUES.set(values);
        }
        return values;
    }

    @SuppressWarnings("unchecked")
    @Override
    public T get() {
        Map<ThreadLocal<?>, Object> values = valuesForCurrentThread();
        if (!values.containsKey(this)) {
            T initial = initialValue();
            values.put(this, initial);
            return initial;
        }
        return (T) values.get(this);
    }

    @Override
    public void set(T value) {
        valuesForCurrentThread().put(this, value);
    }

    @Override
    public void remove() {
        valuesForCurrentThread().remove(this);
    }
}
