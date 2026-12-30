package com.arzh.vexor.cullforge.utils;

import net.minecraft.core.Direction;

public class DirectionBits {
    public static final byte ALL_DIRECTIONS = 63;

    private byte mask;

    public DirectionBits() {
        this((byte) 0);
    }

    public DirectionBits(byte bits) {
        this.mask = bits;
    }

    public void add(int index) {
        mask = BitUtils.set(mask, index);
    }

    public void add(Direction direction) {
        add(direction.ordinal());
    }

    public void remove(int index) {
        mask = BitUtils.unset(mask, index);
    }

    public void remove(Direction direction) {
        remove(direction.ordinal());
    }

    public void clear() {
        mask = 0;
    }

    public void fill() {
        mask = ALL_DIRECTIONS;
    }

    public boolean contains(int index) {
        return BitUtils.get(mask, index);
    }

    public boolean contains(Direction direction) {
        return contains(direction.ordinal());
    }

    public boolean isEmpty() {
        return mask == 0;
    }

    public boolean containsAny() {
        return mask != 0;
    }

    public boolean isFull() {
        return mask == ALL_DIRECTIONS;
    }

    public boolean notFull() {
        return mask != ALL_DIRECTIONS;
    }

    public byte getBits() {
        return mask;
    }

    public static DirectionBits of(byte bits) {
        return new DirectionBits(bits);
    }

    public static DirectionBits of(short bits) {
        return new DirectionBits((byte) bits);
    }

    public static DirectionBits of(int bits) {
        return new DirectionBits((byte) bits);
    }

    public static DirectionBits fromStringByte(String str) {
        return new DirectionBits(BitUtils.fromStringByte(str));
    }
}
