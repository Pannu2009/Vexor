/* Copyright (c) 2026 Ajay Pannu (Arzh). All Rights Reserved. Viewing only;
 * no copying, redistribution, or public release builds until licensing
 * is reviewed. VEXOR swarm section integrated 2026-12-25; see
 * docs/SWARM-INTEGRATION.md for provenance eligibility. */
package com.arzh.vexor.feature.batching;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Turns a submitted draw list into state-grouped batches.
 *
 * <p>Correctness rules (the whole point of the design):
 * <ul>
 *   <li>The input is split into <em>segments</em>: contiguous runs of equal
 *       {@code (pass, transparent)}. Items never move across a segment
 *       boundary, so caller-chosen pass order is preserved exactly, including
 *       a pass that appears again later.</li>
 *   <li>Inside an opaque segment, only items that are genuinely
 *       order-independent ({@link RenderState#orderIndependent()}: blend off,
 *       depth write on, {@code LESS}/{@code LEQUAL}) and not explicitly
 *       {@link DrawItem#ordered()} are grouped by
 *       {@code (state, topology, vertexFormatId, mergeable)} and optionally
 *       sorted front-to-back inside each group for early-z rejection.
 *       Groups keep first-appearance order; equal depths keep submission
 *       order (stable). Even then, equal-depth/coplanar overlapping surfaces
 *       are order-sensitive (last wins under {@code LEQUAL}, first under
 *       {@code LESS}); submit those as {@code ordered}. An opaque-flagged
 *       item whose state is order-dependent (blend on, depth write off, or
 *       another depth function) is never regrouped or sorted: it, and any
 *       explicitly ordered item, breaks the segment into runs and is planned
 *       with adjacent-only coalescing in exact submission order, whatever
 *       the sort options say. Turning {@code opaqueFrontToBack} off is a
 *       sort preference, not the order-preserving mode — {@code ordered} is.</li>
 *   <li>Inside a transparent segment, items are sorted back-to-front
 *       (stable) and only <em>adjacent</em> same-key items are coalesced,
 *       because transparent blending is order-dependent. Regrouping
 *       transparent items by state is available only as an explicit opt-in
 *       for order-independent content (e.g. additive particles).</li>
 *   <li>Optional caps split a group into several batches (buffer-size
 *       limits). A single item larger than the vertex cap still gets its own
 *       batch; items are never dropped or truncated.</li>
 * </ul>
 *
 * <p>Stateless and allocation-per-call: safe to share, intended for the render
 * thread. If profiling ever shows planning allocations matter, pool the
 * intermediate lists behind this same API rather than complicating callers.
 */
public final class BatchPlanner {

    /**
     * @param opaqueFrontToBack      sort opaque items near-to-far inside a group
     * @param transparentBackToFront sort transparent items far-to-near
     * @param groupTransparentByState UNSAFE for order-dependent blending;
     *                               only enable for content whose result does
     *                               not depend on draw order
     * @param maxItemsPerBatch       0 = unlimited
     * @param maxVerticesPerBatch    0 = unlimited
     */
    public record Options(
            boolean opaqueFrontToBack,
            boolean transparentBackToFront,
            boolean groupTransparentByState,
            int maxItemsPerBatch,
            int maxVerticesPerBatch) {

        public Options {
            if (maxItemsPerBatch < 0) {
                throw new IllegalArgumentException("maxItemsPerBatch < 0");
            }
            if (maxVerticesPerBatch < 0) {
                throw new IllegalArgumentException("maxVerticesPerBatch < 0");
            }
        }

        /** Safe defaults: front-to-back opaque, back-to-front transparent, no caps. */
        public static Options defaults() {
            return new Options(true, true, false, 0, 0);
        }
    }

    /** A finished plan: batches in execution order plus accounting. */
    public record Plan(List<Batch> batches, PlanStats stats) {
        public Plan {
            batches = List.copyOf(batches);
            Objects.requireNonNull(stats, "stats");
        }
    }

    /** Grouping key; mergeable is part of it so mergeable runs stay mergeable. */
    private record Key(RenderState state, Topology topology, int vertexFormatId,
                       boolean mergeable) {
        static Key of(DrawItem item) {
            return new Key(item.state(), item.topology(),
                    item.vertexFormatId(), item.mergeable());
        }
    }

    public Plan plan(List<DrawItem> items) {
        return plan(items, Options.defaults());
    }

    public Plan plan(List<DrawItem> items, Options options) {
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(options, "options");

        List<Batch> batches = new ArrayList<>();
        int start = 0;
        while (start < items.size()) {
            DrawItem first = Objects.requireNonNull(items.get(start), "items[" + start + "]");
            int end = start + 1;
            while (end < items.size()) {
                DrawItem item = Objects.requireNonNull(items.get(end), "items[" + end + "]");
                if (item.pass() != first.pass() || item.transparent() != first.transparent()) {
                    break;
                }
                end++;
            }
            planSegment(items.subList(start, end), first.transparent(), options, batches);
            start = end;
        }
        return new Plan(batches, stats(items.size(), batches));
    }

    private void planSegment(List<DrawItem> segment, boolean transparent,
                             Options options, List<Batch> out) {
        if (transparent && !options.groupTransparentByState()) {
            List<DrawItem> ordered = new ArrayList<>(segment);
            if (options.transparentBackToFront()) {
                ordered.sort(Comparator.comparingDouble(DrawItem::depth).reversed());
            }
            // Coalesce only adjacent same-key runs: order is preserved.
            List<DrawItem> run = new ArrayList<>();
            for (DrawItem item : ordered) {
                if (!run.isEmpty() && !Key.of(run.get(0)).equals(Key.of(item))) {
                    emit(run, options, out);
                    run = new ArrayList<>();
                }
                run.add(item);
            }
            if (!run.isEmpty()) emit(run, options, out);
            return;
        }

        if (!transparent) {
            planOpaqueSegment(segment, options, out);
            return;
        }
        // Explicit opt-in only: regroup transparent items by state.
        Map<Key, List<DrawItem>> groups = new LinkedHashMap<>();
        for (DrawItem item : segment) {
            groups.computeIfAbsent(Key.of(item), k -> new ArrayList<>()).add(item);
        }
        for (List<DrawItem> group : groups.values()) {
            if (options.transparentBackToFront()) {
                group.sort(Comparator.comparingDouble(DrawItem::depth).reversed());
            }
            emit(group, options, out);
        }
    }

    /**
     * Opaque segment, split into contiguous runs of equal effective
     * order-dependence so nothing is ever moved across an ordered item.
     * Order-independent runs regroup by key (optional front-to-back);
     * ordered runs keep exact submission order with adjacent-only
     * coalescing and no sort.
     */
    private void planOpaqueSegment(List<DrawItem> segment, Options options,
                                   List<Batch> out) {
        int start = 0;
        while (start < segment.size()) {
            boolean orderedRun = segment.get(start).requiresSubmissionOrder();
            int end = start + 1;
            while (end < segment.size()
                    && segment.get(end).requiresSubmissionOrder() == orderedRun) {
                end++;
            }
            List<DrawItem> run = segment.subList(start, end);
            if (orderedRun) {
                coalesceAdjacent(run, options, out);
            } else {
                Map<Key, List<DrawItem>> groups = new LinkedHashMap<>();
                for (DrawItem item : run) {
                    groups.computeIfAbsent(Key.of(item), k -> new ArrayList<>()).add(item);
                }
                for (List<DrawItem> group : groups.values()) {
                    if (options.opaqueFrontToBack()) {
                        group.sort(Comparator.comparingDouble(DrawItem::depth));
                    }
                    emit(group, options, out);
                }
            }
            start = end;
        }
    }

    /** Coalesce only adjacent same-key runs: submission order is preserved. */
    private void coalesceAdjacent(List<DrawItem> ordered, Options options,
                                  List<Batch> out) {
        List<DrawItem> run = new ArrayList<>();
        for (DrawItem item : ordered) {
            if (!run.isEmpty() && !Key.of(run.get(0)).equals(Key.of(item))) {
                emit(run, options, out);
                run = new ArrayList<>();
            }
            run.add(item);
        }
        if (!run.isEmpty()) emit(run, options, out);
    }

    /** Split one same-key run by the caps and append batches. */
    private void emit(List<DrawItem> run, Options options, List<Batch> out) {
        List<DrawItem> current = new ArrayList<>();
        long currentVertices = 0;
        for (DrawItem item : run) {
            boolean itemCapHit = options.maxItemsPerBatch() > 0
                    && current.size() >= options.maxItemsPerBatch();
            boolean vertexCapHit = options.maxVerticesPerBatch() > 0
                    && !current.isEmpty()
                    && currentVertices + item.vertexCount() > options.maxVerticesPerBatch();
            if (itemCapHit || vertexCapHit) {
                out.add(Batch.of(current));
                current = new ArrayList<>();
                currentVertices = 0;
            }
            current.add(item);
            currentVertices += item.vertexCount();
        }
        if (!current.isEmpty()) {
            out.add(Batch.of(current));
        }
    }

    private PlanStats stats(int inputItems, List<Batch> batches) {
        int drawCalls = 0;
        int transitions = 0;
        long plannedSets = 0;
        long vertices = 0;
        long indices = 0;
        RenderState previous = null;
        for (Batch batch : batches) {
            drawCalls += batch.drawCallCount();
            vertices += batch.totalVertices();
            indices += batch.totalIndices();
            List<StateChange> diff = batch.state().diffFrom(previous);
            if (!diff.isEmpty()) transitions++;
            plannedSets += diff.size();
            previous = batch.state();
        }
        return new PlanStats(inputItems, batches.size(), drawCalls, transitions,
                (long) inputItems * RenderState.FIELD_COUNT, plannedSets,
                vertices, indices);
    }
}
