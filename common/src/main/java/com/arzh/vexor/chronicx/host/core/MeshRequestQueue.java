package com.arzh.vexor.chronicx.host.core;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Bounded, deduplicating priority queue of sections waiting for a snapshot
 * + mesh (spec sections 3.2, 3.3). Nearest to the camera first, sections
 * in front of the camera ahead of equally near sections behind it, so the
 * view fills in nearest-first and no far section starves a near one.
 *
 * <p>Re-offering a section replaces its older request (newer generation
 * wins; an older generation offer is ignored). When full, the lowest
 * priority request is evicted rather than growing without bound; evicted
 * sections simply stay Pending and are re-offered by the next scan.
 *
 * <p>Main-thread only, like the registry it feeds.
 *
 * <p>Author: ChronicX Phase 2 lane A, 2026-12-28. Spec sections 3.2, 3.3.
 * Clean-room: spec + general knowledge only.
 */
public final class MeshRequestQueue {

    public record Request(SectionKey key, long generation, double priority) {
    }

    private final int capacity;
    private final Map<SectionKey, Request> byKey = new HashMap<>();
    private final PriorityQueue<Request> heap =
            new PriorityQueue<>(Comparator.comparingDouble(Request::priority));

    public MeshRequestQueue(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be >= 1");
        }
        this.capacity = capacity;
    }

    /**
     * Priority score, lower is sooner: squared distance to the section
     * centre, discounted when the section is in front of the camera
     * (dot product of normalised look direction and direction to centre).
     */
    public static double priorityFor(SectionKey key,
                                     double camX, double camY, double camZ,
                                     double lookX, double lookY, double lookZ) {
        double distSq = key.distanceSquaredToCentre(camX, camY, camZ);
        double dx = key.originBlockX() + 8.0 - camX;
        double dy = key.originBlockY() + 8.0 - camY;
        double dz = key.originBlockZ() + 8.0 - camZ;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double lookLen = Math.sqrt(lookX * lookX + lookY * lookY + lookZ * lookZ);
        double facing = 0.0;
        if (len > 0 && lookLen > 0) {
            facing = (dx * lookX + dy * lookY + dz * lookZ) / (len * lookLen);
        }
        // In front: up to 2x sooner. Behind: up to 1.5x later. Never <= 0.
        double factor = facing >= 0 ? 1.0 - 0.5 * facing : 1.0 - 0.5 * facing;
        return distSq * factor;
    }

    /**
     * Offer a request. Returns false when an equal-or-newer request for the
     * section is already queued, or when this request itself is the one
     * evicted by the capacity bound.
     */
    public boolean offer(SectionKey key, long generation, double priority) {
        Request existing = byKey.get(key);
        if (existing != null && existing.generation() >= generation) {
            return false;
        }
        if (existing != null) {
            heap.remove(existing);
        }
        Request req = new Request(key, generation, priority);
        byKey.put(key, req);
        heap.add(req);
        if (byKey.size() > capacity) {
            Request worst = null;
            for (Request r : byKey.values()) {
                if (worst == null || r.priority() > worst.priority()) {
                    worst = r;
                }
            }
            byKey.remove(worst.key());
            heap.remove(worst);
            return worst != req;
        }
        return true;
    }

    /** Next request to service, or null when empty. Caller checks generation. */
    public Request poll() {
        Request req = heap.poll();
        if (req != null) {
            byKey.remove(req.key(), req);
        }
        return req;
    }

    public boolean remove(SectionKey key) {
        Request req = byKey.remove(key);
        if (req == null) {
            return false;
        }
        heap.remove(req);
        return true;
    }

    public void clear() {
        byKey.clear();
        heap.clear();
    }

    public int size() {
        return byKey.size();
    }

    public boolean contains(SectionKey key) {
        return byKey.containsKey(key);
    }
}
