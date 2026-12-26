package com.arzh.vexor.client.render.host.gl;

import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.DrawBatch;
import com.arzh.vexor.client.render.draw.SectionTransform;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Turns draw entries into ordered, per-section {@link DrawCommand}s.
 *
 * <h2>Why this class exists (the mergedRanges bug)</h2>
 * {@code DrawBatch.mergedRanges()} merges adjacent entries when kind matches
 * and arena ranges touch, and its {@code DrawRange} has no section field.
 * Vertices are model-local and the section origin is a per-draw uniform, so
 * merging two sections into one range drops one origin: the second
 * section's geometry would render at the first section's position. Arena
 * ranges of neighbouring sections touching is not exotic — it is the normal
 * case when sections bake in visibility order into a fresh arena.
 *
 * <p>This planner applies the stricter merge rule and keeps the section on
 * every command. {@code DrawBatch} itself is deliberately NOT modified
 * here: whether {@code mergedRanges()} is fixed in place, deprecated, or
 * removed is a coordinator decision (other lanes may already consume it),
 * and this lane's contract is to provide the correct planner beside it.
 * Callers that need origins — which is every caller that actually draws —
 * should plan through here and treat {@code mergedRanges()} as unsafe for
 * issuing draws until the coordinator rules on it.
 *
 * <h2>Merge rule</h2>
 * Two entries merge into one command only when ALL of these hold:
 * <ol>
 *   <li>same section (same origin uniform),</li>
 *   <li>same surface kind (same pass state),</li>
 *   <li>arena ranges exactly contiguous (previous end == next start),</li>
 *   <li>adjacent in the ordered entry list. Merging is never done across
 *       an intervening command: a range spanning another section's quads
 *       would draw those quads with this section's origin.</li>
 * </ol>
 *
 * <h2>Ordering rule</h2>
 * Pass order opaque &lt; cutout &lt; translucent (depth-writing kinds
 * before the blending kind). The sort is stable, so within a kind the
 * caller's order is preserved exactly. That matters most for translucent
 * entries, whose far-to-near order is decided upstream (blend module);
 * the planner must not re-sort them by section or arena offset.
 *
 * <p>Pure logic: no GL, no allocation beyond the result list. Render-thread
 * use intended, but the planner holds no state and is safe to call from
 * anywhere.
 */
public final class SectionDrawPlanner {

    private SectionDrawPlanner() {
    }

    /** Plans a whole batch. The batch is not modified. */
    public static List<DrawCommand> plan(DrawBatch batch) {
        Objects.requireNonNull(batch, "batch");
        // orderedEntries() is already pass-ordered and stable; plan(List)
        // re-sorting an already ordered list with a stable sort is a no-op,
        // so both entry points share one code path and one merge rule.
        return plan(batch.orderedEntries());
    }

    /**
     * Plans raw entries in any input order. The input list is not modified.
     * Returns an unmodifiable list of commands in pass order.
     */
    public static List<DrawCommand> plan(List<DrawBatch.DrawEntry> entries) {
        Objects.requireNonNull(entries, "entries");
        List<DrawBatch.DrawEntry> ordered = new ArrayList<>(entries.size());
        for (DrawBatch.DrawEntry entry : entries) {
            ordered.add(Objects.requireNonNull(entry, "entry"));
        }
        // List.sort is stable: within-kind caller order (translucent depth
        // order in particular) survives untouched.
        ordered.sort(Comparator.comparingInt(entry -> passRank(entry.kind())));

        List<DrawCommand> commands = new ArrayList<>();
        for (DrawBatch.DrawEntry entry : ordered) {
            int lastIndex = commands.size() - 1;
            if (lastIndex >= 0) {
                DrawCommand last = commands.get(lastIndex);
                if (canMerge(last, entry)) {
                    commands.set(lastIndex, new DrawCommand(
                            last.section(),
                            last.kind(),
                            last.firstVertex(),
                            last.quadCount() + entry.quadCount(),
                            last.transform()));
                    continue;
                }
            }
            commands.add(new DrawCommand(
                    entry.section(),
                    entry.kind(),
                    entry.firstVertex(),
                    entry.quadCount(),
                    new SectionTransform(entry.section())));
        }
        return List.copyOf(commands);
    }

    /**
     * The merge test. Section equality is checked first and is not
     * negotiable: it is the whole point of this class.
     */
    static boolean canMerge(DrawCommand last, DrawBatch.DrawEntry next) {
        return last.section().equals(next.section())
                && last.kind() == next.kind()
                && last.endVertexExclusive() == next.firstVertex();
    }

    /**
     * Pass ranks, restated here because {@code DrawBatch.passRank} is
     * package-private to the draw package. Depth-writing kinds before the
     * blending kind; if a kind is ever added, both places must agree.
     */
    static int passRank(SurfaceKind kind) {
        return switch (kind) {
            case OPAQUE -> 0;
            case CUTOUT -> 1;
            case TRANSLUCENT -> 2;
        };
    }
}
