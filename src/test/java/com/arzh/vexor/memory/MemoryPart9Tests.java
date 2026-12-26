package com.arzh.vexor.memory;

public final class MemoryPart9Tests {
    static int checks;
    static void ok(boolean c, String m) { checks++; if (!c) throw new AssertionError(m); }
    public static void main(String[] args) {
        StateKeyPacker packer = new StateKeyPacker(4, 2, 16, 1);
        long key = packer.packFields(3, 1, 15, 0);
        ok(packer.unpack(key, 0) == 3 && packer.unpack(key, 1) == 1
            && packer.unpack(key, 2) == 15 && packer.unpack(key, 3) == 0, "pack round-trip");
        ok(packer.packFields(0, 0, 0, 0) == 0, "zero key");
        ok(packer.packFields(1, 0, 0, 0) != packer.packFields(0, 1, 0, 0), "distinct states distinct keys");
        boolean rejected = false;
        try { packer.packFields(4, 0, 0, 0); } catch (IllegalArgumentException e) { rejected = true; }
        ok(rejected, "out-of-domain rejected, not truncated");
        rejected = false;
        try { new StateKeyPacker(1 << 30, 1 << 30, 1 << 30); } catch (IllegalArgumentException e) { rejected = true; }
        ok(rejected, "over-63-bit rejected");

        InternPool<Long, String> pool = new InternPool<>(2);
        String a = pool.intern(1L, () -> new String("a"));
        String a2 = pool.intern(1L, () -> new String("a"));
        ok(a == a2, "canonical identity");
        pool.intern(2L, () -> "b");
        String c = pool.intern(3L, () -> new String("c"));
        String c2 = pool.intern(3L, () -> new String("c"));
        ok(c != c2 && pool.refusals() == 2, "capacity refusal fail-open");
        ok(pool.intern(1L, () -> "x") == a, "existing canonical survives capacity");
        pool.setEnabled(false);
        ok(pool.intern(1L, () -> new String("a")) != a, "gate off pass-through");
        System.out.println("MemoryPart9Tests: " + checks + " checks passed");
    }
}
