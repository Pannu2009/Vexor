package com.arzh.vexor.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Identity-aware XP-orb merge planner (lane 9). Pure Java, no Minecraft
 * types. Own code; behaviour only (nearby orbs combine, total XP exact).
 *
 * <p>Why not apply {@link OrbMerger} output directly to live entities?
 * Its snapshots carry no entity identity, a single {@code int} value
 * (live total is {@code value * count}, which can overflow {@code int}),
 * anonymous cap-overflow orbs, and merged age = max age (moved XP would
 * despawn earlier than it would have). None of that can be applied to
 * live entities exactly. This planner keeps identity, uses {@code long}
 * totals, transfers partially at the cap (remainder stays on the donor,
 * no new orb is spawned), and only moves XP into a host that is no older
 * than the donor, so no XP's despawn deadline ever moves earlier.
 *
 * <p>Constants reuse OrbMerger's derived defaults: radius 1.5 blocks,
 * cap 1024 XP per orb, minimum age 10 ticks.
 *
 * <p>Invariant: {@code plan.xpBefore() == plan.xpAfter()}, checked before
 * the plan is returned. A plan that fails the check throws, and the
 * caller must apply nothing (fail-open).
 */
public final class OrbMergePlanner {

    /** Live-orb snapshot. Total XP is {@code (long) value * count}. */
    public record OrbState(long id, double x, double y, double z,
                           int value, int count, int ageTicks) {
        public OrbState {
            if (value <= 0) throw new IllegalArgumentException("value must be positive");
            if (count <= 0) throw new IllegalArgumentException("count must be positive");
            if (ageTicks < 0) throw new IllegalArgumentException("age must be >= 0");
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("position must be finite");
            }
        }

        public long totalXp() {
            return (long) value * (long) count;
        }
    }

    /**
     * One exact transfer. After applying, the host holds
     * {@code hostTotalAfter} XP and the donor holds
     * {@code donorTotalAfter} XP (0 means the donor is removed).
     * {@code movedXp} is the amount that changed hands.
     */
    public record Transfer(long hostId, long donorId, long movedXp,
                           long hostTotalAfter, long donorTotalAfter) {
    }

    public record Plan(List<Transfer> transfers, long xpBefore, long xpAfter,
                       int donorsRemoved, int refusalsTooYoung,
                       int refusalsNoHost, int refusalsAtCap) {
        public Plan {
            transfers = List.copyOf(transfers);
            if (xpBefore != xpAfter) {
                throw new IllegalStateException(
                        "XP not conserved: before=" + xpBefore + " after=" + xpAfter);
            }
        }
    }

    private final double radius;
    private final long valueCap;
    private final int minAgeTicks;
    private final int maxTransfersPerPlan;

    public OrbMergePlanner() {
        this(1.5, 1024L, 10, 64);
    }

    public OrbMergePlanner(double radius, long valueCap, int minAgeTicks,
                           int maxTransfersPerPlan) {
        if (!(radius > 0) || !Double.isFinite(radius)) {
            throw new IllegalArgumentException("radius must be positive and finite");
        }
        if (valueCap < 1 || valueCap > Integer.MAX_VALUE) {
            // Cap must fit back into a live orb's int value field with count=1.
            throw new IllegalArgumentException("cap must be in 1..Integer.MAX_VALUE");
        }
        if (minAgeTicks < 0) throw new IllegalArgumentException("min age must be >= 0");
        if (maxTransfersPerPlan < 1) {
            throw new IllegalArgumentException("max transfers must be >= 1");
        }
        this.radius = radius;
        this.valueCap = valueCap;
        this.minAgeTicks = minAgeTicks;
        this.maxTransfersPerPlan = maxTransfersPerPlan;
    }

    public double radius() { return radius; }
    public long valueCap() { return valueCap; }
    public int minAgeTicks() { return minAgeTicks; }

    /**
     * Plan merges for one neighbourhood snapshot. Deterministic: orbs are
     * considered in id order; a donor picks the youngest eligible host in
     * radius (then nearest, then lowest id). Eligible host: age at least
     * the minimum, no older than the donor, total below the cap.
     * An orb already at/over the cap is never a host and is never split.
     */
    public Plan plan(List<OrbState> input) {
        List<OrbState> orbs = new ArrayList<>(input);
        orbs.sort(Comparator.comparingLong(OrbState::id));
        Set<Long> seen = new HashSet<>();
        long xpBefore = 0;
        for (OrbState orb : orbs) {
            if (!seen.add(orb.id())) {
                throw new IllegalArgumentException("duplicate orb id " + orb.id());
            }
            xpBefore = Math.addExact(xpBefore, orb.totalXp());
        }

        // Working totals by index into `orbs`; positions/ages never change.
        long[] totals = new long[orbs.size()];
        for (int i = 0; i < orbs.size(); i++) totals[i] = orbs.get(i).totalXp();

        // Role lock: a host never donates and a donor never hosts in the
        // same plan, so XP cannot ping-pong between two orbs.
        boolean[] isHost = new boolean[orbs.size()];
        boolean[] isDonor = new boolean[orbs.size()];
        List<Transfer> transfers = new ArrayList<>();
        int donorsRemoved = 0;
        int tooYoung = 0;
        int noHost = 0;
        int atCap = 0;
        double r2 = radius * radius;

        for (int d = 0; d < orbs.size(); d++) {
            if (transfers.size() >= maxTransfersPerPlan) break;
            OrbState donor = orbs.get(d);
            if (totals[d] == 0 || isHost[d]) continue;
            if (donor.ageTicks() < minAgeTicks) { tooYoung++; continue; }

            int best = -1;
            for (int h = 0; h < orbs.size(); h++) {
                if (h == d || totals[h] == 0 || isDonor[h]) continue;
                OrbState host = orbs.get(h);
                if (host.ageTicks() < minAgeTicks) continue;
                if (host.ageTicks() > donor.ageTicks()) continue; // deadline rule
                if (totals[h] >= valueCap) continue;
                double dx = host.x() - donor.x();
                double dy = host.y() - donor.y();
                double dz = host.z() - donor.z();
                if (dx * dx + dy * dy + dz * dz > r2) continue;
                if (best < 0 || isBetterHost(orbs, totals, h, best, donor)) best = h;
            }
            if (best < 0) {
                // Distinguish "someone nearby but full/older" only coarsely:
                // no eligible host is the actionable counter either way.
                noHost++;
                continue;
            }
            long room = valueCap - totals[best];
            if (room <= 0) { atCap++; continue; }
            long moved = Math.min(room, totals[d]);
            isHost[best] = true;
            isDonor[d] = true;
            totals[best] += moved;
            totals[d] -= moved;
            if (totals[d] == 0) donorsRemoved++;
            transfers.add(new Transfer(orbs.get(best).id(), donor.id(), moved,
                    totals[best], totals[d]));
        }

        long xpAfter = 0;
        for (long total : totals) xpAfter = Math.addExact(xpAfter, total);
        return new Plan(transfers, xpBefore, xpAfter, donorsRemoved,
                tooYoung, noHost, atCap);
    }

    private boolean isBetterHost(List<OrbState> orbs, long[] totals,
                                 int candidate, int current, OrbState donor) {
        OrbState c = orbs.get(candidate);
        OrbState b = orbs.get(current);
        if (c.ageTicks() != b.ageTicks()) return c.ageTicks() < b.ageTicks();
        double cd = dist2(c, donor);
        double bd = dist2(b, donor);
        if (cd != bd) return cd < bd;
        return c.id() < b.id();
    }

    private static double dist2(OrbState a, OrbState b) {
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        double dz = a.z() - b.z();
        return dx * dx + dy * dy + dz * dz;
    }
}
