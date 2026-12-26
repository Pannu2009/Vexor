package com.arzh.vexor.memory;

public final class MemoryPoolsTests {
    static int checks = 0;
    static void ok(boolean c, String m) {
        checks++;
        if (!c) throw new AssertionError(m);
    }

    public static void main(String[] args) {
        MemoryPools pools = new MemoryPools();
        CanonicalPool<String, String> canonical = new CanonicalPool<>(4);
        BoundedStore<String, byte[]> bounded =
                new BoundedStore<>(8, 1024, v -> v.length);
        InternPool<String, String> intern = new InternPool<>(2);

        ok(pools.register(MemoryPools.canonical("dedup", canonical)), "register canonical");
        ok(pools.register(MemoryPools.bounded("store", bounded)), "register bounded");
        ok(pools.register(MemoryPools.intern("intern", intern)), "register intern");
        ok(!pools.register(MemoryPools.canonical("dedup", canonical)), "duplicate rejected");
        ok(!pools.register(null), "null rejected");

        canonical.canonical("k", () -> "v");
        canonical.canonical("k", () -> "other");
        bounded.put("a", new byte[100]);
        bounded.put("b", new byte[50]);
        intern.intern("i", () -> "x");
        intern.intern("i", () -> "y");

        MemoryPools.Diagnostics d = pools.diagnostics();
        ok(d.pools() == 3, "pool count");
        ok(d.entries() == 4, "entries 1+2+1=" + d.entries());
        ok(d.weighedBytes() == 150, "only bounded bytes weighed " + d.weighedBytes());
        ok(d.hits() == 2, "canonical+intern hits " + d.hits());
        ok(d.perPool().stream().anyMatch(p -> p.bytes() == -1),
                "unweighed pools report -1, not an estimate");

        // Gate off forwards to pools; entries kept, new stores refused.
        pools.setEnabled(false);
        ok(!canonical.enabled() && !intern.isEnabled(), "gate forwarded");
        ok(!bounded.put("c", new byte[1]), "bounded refuses while gated off");
        ok(pools.diagnostics().entries() == 4, "gate off keeps entries");
        pools.setEnabled(true);
        ok(bounded.put("c", new byte[1]), "gate on stores again");

        // Clear-all empties everything.
        pools.clearAll();
        ok(pools.diagnostics().entries() == 0, "clear-all empties");
        ok(pools.diagnostics().clearCalls() == 1, "clear counted");

        // A throwing pool is counted and skipped; others still cleared.
        MemoryPools pools2 = new MemoryPools();
        CanonicalPool<String, String> good = new CanonicalPool<>(4);
        good.canonical("k", () -> "v");
        pools2.register(new MemoryPools.Managed() {
            @Override public String name() { return "broken"; }
            @Override public void setEnabled(boolean e) { throw new RuntimeException("x"); }
            @Override public void clear() { throw new RuntimeException("x"); }
            @Override public MemoryPools.PoolStats stats() { throw new RuntimeException("x"); }
        });
        pools2.register(MemoryPools.canonical("good", good));
        pools2.setEnabled(false);
        pools2.clearAll();
        MemoryPools.Diagnostics d2 = pools2.diagnostics();
        ok(good.size() == 0, "good pool cleared despite broken sibling");
        ok(d2.poolErrors() >= 3, "pool errors counted " + d2.poolErrors());
        ok(d2.perPool().size() == 1, "broken pool omitted from stats");

        // Pool registered while gate off starts off.
        MemoryPools pools3 = new MemoryPools();
        pools3.setEnabled(false);
        CanonicalPool<String, String> late = new CanonicalPool<>(4);
        pools3.register(MemoryPools.canonical("late", late));
        ok(!late.enabled(), "late pool inherits gate");

        System.out.println("MemoryPoolsTests: " + checks + " checks passed");
    }
}
