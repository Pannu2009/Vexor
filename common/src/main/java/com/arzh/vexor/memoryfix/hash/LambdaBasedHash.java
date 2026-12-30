package com.arzh.vexor.memoryfix.hash;

import it.unimi.dsi.fastutil.Hash;

import java.util.function.BiPredicate;
import java.util.function.ToIntFunction;

public class LambdaBasedHash<T> implements Hash.Strategy<T> {
    private final ToIntFunction<T> hashFunction;
    private final BiPredicate<T, T> equality;

    public LambdaBasedHash(ToIntFunction<T> hash, BiPredicate<T, T> equal) {
        this.hashFunction = hash;
        this.equality = equal;
    }

    @Override
    public int hashCode(T o) {
        return hashFunction.applyAsInt(o);
    }

    @Override
    public boolean equals(T a, T b) {
        return equality.test(a, b);
    }
}
