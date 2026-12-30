package com.arzh.vexor.dynamicfix.util;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;

/**
 * A list-shaped no-op: every query answers as if empty and every mutation is
 * silently dropped, so callers can hand it out where a list is expected but
 * nothing should ever be stored or read back.
 */
public class DummyList<T> implements List<T> {
    @Override
    public int size() {
        return 0;
    }

    @Override
    public boolean isEmpty() {
        return true;
    }

    @Override
    public boolean contains(Object candidate) {
        return false;
    }

    @NotNull
    @Override
    public Iterator<T> iterator() {
        return Collections.emptyIterator();
    }

    @NotNull
    @Override
    public Object[] toArray() {
        return new Object[0];
    }

    @NotNull
    @Override
    public <T1> T1[] toArray(@NotNull T1[] target) {
        return Arrays.copyOf(target, 0);
    }

    @Override
    public boolean add(T element) {
        return false;
    }

    @Override
    public boolean remove(Object candidate) {
        return false;
    }

    @Override
    public boolean containsAll(@NotNull Collection<?> candidates) {
        return false;
    }

    @Override
    public boolean addAll(@NotNull Collection<? extends T> elements) {
        return false;
    }

    @Override
    public boolean addAll(int index, @NotNull Collection<? extends T> elements) {
        return false;
    }

    @Override
    public boolean removeAll(@NotNull Collection<?> candidates) {
        return false;
    }

    @Override
    public boolean retainAll(@NotNull Collection<?> candidates) {
        return false;
    }

    @Override
    public void clear() {
    }

    @Override
    public T get(int index) {
        return null;
    }

    @Override
    public T set(int index, T element) {
        return null;
    }

    @Override
    public void add(int index, T element) {
    }

    @Override
    public T remove(int index) {
        return null;
    }

    @Override
    public int indexOf(Object candidate) {
        return -1;
    }

    @Override
    public int lastIndexOf(Object candidate) {
        return -1;
    }

    @NotNull
    @Override
    public ListIterator<T> listIterator() {
        return Collections.emptyListIterator();
    }

    @NotNull
    @Override
    public ListIterator<T> listIterator(int index) {
        return Collections.emptyListIterator();
    }

    @NotNull
    @Override
    public List<T> subList(int fromIndex, int toIndex) {
        return new DummyList<>();
    }
}
