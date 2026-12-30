package com.arzh.vexor.chroniccache;
/** Estimates retained weight of one entry. Must be >= 1 and stable for a given entry. */
@FunctionalInterface public interface Weigher<K,V>{ long weigh(K key,V value); }
