package com.arzh.vexor.memory;

/**
 * Packs small-domain property values into one long key.
 * Field widths are derived from each property's domain size
 * (bits needed to represent domainSize-1); a value outside its
 * domain is rejected, never truncated, so two different states
 * can never collide into one key.
 */
public final class StateKeyPacker {
    private final int[] widths;
    private final int[] shifts;
    private final int[] domains;
    private final int totalBits;

    public StateKeyPacker(int... domainSizes) {
        if (domainSizes.length == 0) throw new IllegalArgumentException("need at least one property");
        widths = new int[domainSizes.length];
        shifts = new int[domainSizes.length];
        domains = domainSizes.clone();
        int shift = 0;
        for (int i = 0; i < domainSizes.length; i++) {
            int d = domainSizes[i];
            if (d < 1) throw new IllegalArgumentException("domain size must be >= 1");
            int w = d == 1 ? 0 : 32 - Integer.numberOfLeadingZeros(d - 1);
            widths[i] = w; shifts[i] = shift; shift += w;
        }
        if (shift > 63) throw new IllegalArgumentException("properties need " + shift + " bits, long key holds 63");
        totalBits = shift;
    }

    public int totalBits() { return totalBits; }
    public int propertyCount() { return domains.length; }

    public long packFields(int... values) {
        if (values.length != domains.length)
            throw new IllegalArgumentException("expected " + domains.length + " values, got " + values.length);
        long key = 0;
        for (int i = 0; i < values.length; i++) {
            int v = values[i];
            if (v < 0 || v >= domains[i])
                throw new IllegalArgumentException("value " + v + " outside domain " + domains[i] + " at property " + i);
            key |= (long) v << shifts[i];
        }
        return key;
    }

    public int unpack(long key, int property) {
        if (widths[property] == 0) return 0;
        long mask = (1L << widths[property]) - 1;
        return (int) ((key >>> shifts[property]) & mask);
    }
}
