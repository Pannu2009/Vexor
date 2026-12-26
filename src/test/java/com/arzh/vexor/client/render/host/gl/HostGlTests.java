package com.arzh.vexor.client.render.host.gl;

import com.arzh.vexor.client.render.core.SectionAddress;
import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.DrawBatch;
import com.arzh.vexor.client.render.draw.QuadVertexLayout;
import com.arzh.vexor.client.render.draw.UploadRing;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Plain-Java tests for the host GL lane: planner merge rule (including the
 * cross-section merge regression), pass ordering, executor call sequence
 * against the fake bridge, and the fake bridge itself.
 * Run: java -cp <classes> com.arzh.vexor.client.render.host.gl.HostGlTests
 * Exits non-zero on the first failure.
 */
public final class HostGlTests {

    private static int checks;
    private static final int QUAD = QuadVertexLayout.QUAD_BYTES;

    public static void main(String[] args) {
        adjacentSectionsNeverMerge();
        sameSectionContiguousMerges();
        mergeRuleBoundaries();
        passOrderingAndStability();
        plannerFromBatch();
        executorSequence();
        executorRejectsOutOfOrder();
        fakeBridgeBuffersAndFences();
        fakeBridgeWithUploadRing();
        System.out.println("HostGlTests: all " + checks + " checks passed");
    }

    private static DrawBatch.DrawEntry entry(SectionAddress s, SurfaceKind k, int quadOffset, int quads) {
        return new DrawBatch.DrawEntry(s, k, quadOffset * QUAD, quads);
    }

    // ---- the audit bug, as a regression test ----

    private static void adjacentSectionsNeverMerge() {
        SectionAddress west = new SectionAddress(0, 4, 0);
        SectionAddress east = new SectionAddress(1, 4, 0);
        // Same kind, arena ranges exactly touching: the exact shape
        // DrawBatch.mergedRanges() collapses into one origin-less range.
        List<DrawCommand> commands = SectionDrawPlanner.plan(List.of(
                entry(west, SurfaceKind.OPAQUE, 0, 10),
                entry(east, SurfaceKind.OPAQUE, 10, 6)));

        check(commands.size() == 2,
                "two adjacent sections, same kind, contiguous arena => 2 commands, not 1");
        check(commands.get(0).section().equals(west) && commands.get(0).quadCount() == 10
                        && commands.get(0).firstVertex() == 0,
                "first command is west section, 10 quads from vertex 0");
        check(commands.get(1).section().equals(east) && commands.get(1).quadCount() == 6
                        && commands.get(1).firstVertex() == 40,
                "second command is east section, 6 quads from vertex 40");
        check(commands.get(0).originBlockX() == 0 && commands.get(1).originBlockX() == 16,
                "commands carry different origins (0 vs 16 blocks)");
        check(commands.get(0).originBlockY() == 64 && commands.get(1).originBlockY() == 64,
                "shared y origin still carried per command");

        // A chain of three touching sections stays three commands.
        SectionAddress far = new SectionAddress(2, 4, 0);
        List<DrawCommand> chain = SectionDrawPlanner.plan(List.of(
                entry(west, SurfaceKind.OPAQUE, 0, 4),
                entry(east, SurfaceKind.OPAQUE, 4, 4),
                entry(far, SurfaceKind.OPAQUE, 8, 4)));
        check(chain.size() == 3, "chain of three touching sections => 3 commands");
        check(chain.get(2).originBlockX() == 32, "third section origin is its own");
    }

    private static void sameSectionContiguousMerges() {
        SectionAddress s = new SectionAddress(-3, 2, 5);
        List<DrawCommand> commands = SectionDrawPlanner.plan(List.of(
                entry(s, SurfaceKind.OPAQUE, 0, 4),
                entry(s, SurfaceKind.OPAQUE, 4, 3),
                entry(s, SurfaceKind.OPAQUE, 7, 1)));
        check(commands.size() == 1, "same section + kind + contiguous merges to 1 command");
        check(commands.get(0).quadCount() == 8 && commands.get(0).firstVertex() == 0,
                "merged command covers all 8 quads");
        check(commands.get(0).section().equals(s), "merged command keeps the section");
        check(commands.get(0).originBlockX() == -48 && commands.get(0).originBlockZ() == 80,
                "negative section origin carried correctly");
    }

    private static void mergeRuleBoundaries() {
        SectionAddress s = new SectionAddress(0, 0, 0);
        SectionAddress t = new SectionAddress(0, 0, 1);

        // Same section/kind but a gap in the arena: no merge.
        check(SectionDrawPlanner.plan(List.of(
                        entry(s, SurfaceKind.OPAQUE, 0, 2),
                        entry(s, SurfaceKind.OPAQUE, 5, 2))).size() == 2,
                "arena gap prevents merging");

        // Same section, contiguous, different kind: no merge (pass state).
        List<DrawCommand> kinds = SectionDrawPlanner.plan(List.of(
                entry(s, SurfaceKind.OPAQUE, 0, 2),
                entry(s, SurfaceKind.CUTOUT, 2, 2)));
        check(kinds.size() == 2 && kinds.get(1).kind() == SurfaceKind.CUTOUT,
                "kind boundary prevents merging");

        // Same section entries separated by another section, arena ranges
        // forming one contiguous chain: still no merge across the
        // intervening command (that range would swallow t's quads).
        List<DrawCommand> sandwich = SectionDrawPlanner.plan(List.of(
                entry(s, SurfaceKind.OPAQUE, 0, 2),
                entry(t, SurfaceKind.OPAQUE, 2, 2),
                entry(s, SurfaceKind.OPAQUE, 4, 2)));
        check(sandwich.size() == 3, "no merging across an intervening section");
        check(sandwich.get(2).section().equals(s) && sandwich.get(2).firstVertex() == 16,
                "third command is s again at its own range");

        // Reverse arena order within a section: not contiguous forwards,
        // so no merge and no reordering.
        List<DrawCommand> reversed = SectionDrawPlanner.plan(List.of(
                entry(s, SurfaceKind.OPAQUE, 4, 2),
                entry(s, SurfaceKind.OPAQUE, 0, 2)));
        check(reversed.size() == 2 && reversed.get(0).firstVertex() == 16,
                "caller order preserved, reverse ranges do not merge");

        check(SectionDrawPlanner.plan(List.of()).isEmpty(), "empty input plans empty");
    }

    private static void passOrderingAndStability() {
        SectionAddress s = new SectionAddress(0, 0, 0);
        SectionAddress t = new SectionAddress(1, 0, 0);
        // Deliberately shuffled; translucent pair in far-to-near caller
        // order with descending arena offsets, which must survive.
        List<DrawCommand> commands = SectionDrawPlanner.plan(List.of(
                entry(s, SurfaceKind.TRANSLUCENT, 20, 1),
                entry(t, SurfaceKind.CUTOUT, 8, 1),
                entry(s, SurfaceKind.TRANSLUCENT, 12, 1),
                entry(t, SurfaceKind.OPAQUE, 4, 1),
                entry(s, SurfaceKind.OPAQUE, 0, 1)));
        List<SurfaceKind> order = commands.stream().map(DrawCommand::kind).toList();
        check(order.equals(List.of(SurfaceKind.OPAQUE, SurfaceKind.OPAQUE,
                        SurfaceKind.CUTOUT, SurfaceKind.TRANSLUCENT, SurfaceKind.TRANSLUCENT)),
                "pass order opaque < cutout < translucent");
        check(commands.get(3).firstVertex() == 80 && commands.get(4).firstVertex() == 48,
                "translucent caller (depth) order preserved, not arena-sorted");
        check(commands.get(0).section().equals(t) && commands.get(1).section().equals(s),
                "stable within opaque: caller order kept");
    }

    private static void plannerFromBatch() {
        DrawBatch batch = new DrawBatch();
        SectionAddress a = new SectionAddress(0, 0, 0);
        SectionAddress b = new SectionAddress(0, 1, 0);
        batch.add(entry(b, SurfaceKind.OPAQUE, 4, 4));
        batch.add(entry(a, SurfaceKind.OPAQUE, 0, 4));
        List<DrawCommand> commands = SectionDrawPlanner.plan(batch);
        check(commands.size() == 2, "batch plan keeps touching sections separate");
        check(batch.entryCount() == 2, "planning does not modify the batch");
    }

    // ---- executor ----

    private static void executorSequence() {
        FakeGlBridge fake = new FakeGlBridge();
        int buffer = fake.makeBuffer(64 * QUAD);
        fake.clearCalls();

        SectionAddress west = new SectionAddress(0, 4, 0);
        SectionAddress east = new SectionAddress(1, 4, -1);
        List<DrawCommand> commands = SectionDrawPlanner.plan(List.of(
                entry(east, SurfaceKind.TRANSLUCENT, 12, 2),
                entry(west, SurfaceKind.OPAQUE, 0, 10),
                entry(east, SurfaceKind.OPAQUE, 10, 2),
                entry(west, SurfaceKind.CUTOUT, 14, 1)));
        // Planned: opaque west(0,10), opaque east(40,2), cutout west(56,1),
        // translucent east(48,2).
        check(commands.size() == 4, "executor fixture plans 4 commands");

        List<String> events = new ArrayList<>();
        DrawExecutor executor = new DrawExecutor(fake,
                (transform, ox, oy, oz) -> events.add(
                        "origin " + transform.section().sx() + "," + transform.section().sy()
                                + "," + transform.section().sz()
                                + " -> " + ox + "," + oy + "," + oz
                                + " afterDraws=" + fake.drawCalls().size()),
                kind -> events.add("pass " + kind));

        int issued = executor.execute(commands, buffer, 1.5, 64.0, -2.0);
        check(issued == 4, "executor issued 4 draws");

        List<String> expected = List.of(
                "pass OPAQUE",
                "origin 0,4,0 -> -1.5,0.0,2.0 afterDraws=0",
                "origin 1,4,-1 -> 14.5,0.0,-14.0 afterDraws=1",
                "pass CUTOUT",
                "origin 0,4,0 -> -1.5,0.0,2.0 afterDraws=2",
                "pass TRANSLUCENT",
                "origin 1,4,-1 -> 14.5,0.0,-14.0 afterDraws=3");
        check(events.equals(expected),
                "pass hook on kind change only; origin set before every draw, "
                        + "origin-minus-camera correct. got " + events);

        List<FakeGlBridge.Call> draws = fake.drawCalls();
        check(draws.size() == 4
                        && draws.get(0).equals(new FakeGlBridge.Call(
                                FakeGlBridge.Op.DRAW_QUADS, buffer, 0, 10))
                        && draws.get(1).second() == 40 && draws.get(1).third() == 2
                        && draws.get(2).second() == 56 && draws.get(2).third() == 1
                        && draws.get(3).second() == 48 && draws.get(3).third() == 2,
                "draw calls match planned ranges in pass order");

        check(executor.execute(List.of(), buffer, 0, 0, 0) == 0,
                "empty command list is a no-op");
    }

    private static void executorRejectsOutOfOrder() {
        FakeGlBridge fake = new FakeGlBridge();
        int buffer = fake.makeBuffer(16 * QUAD);
        SectionAddress s = new SectionAddress(0, 0, 0);
        List<DrawCommand> bad = List.of(
                new DrawCommand(s, SurfaceKind.TRANSLUCENT, 0, 1),
                new DrawCommand(s, SurfaceKind.OPAQUE, 4, 1));
        DrawExecutor executor = new DrawExecutor(fake, (t, x, y, z) -> { });
        boolean threw = false;
        try {
            executor.execute(bad, buffer, 0, 0, 0);
        } catch (IllegalArgumentException expected) {
            threw = true;
        }
        check(threw, "pass-order regression is rejected");
        check(fake.drawCalls().isEmpty(), "rejected frame issued no draws at all");

        boolean threwZero = false;
        try {
            executor.execute(List.of(), 0, 0, 0, 0);
        } catch (IllegalArgumentException expected) {
            threwZero = true;
        }
        check(threwZero, "buffer handle 0 rejected");
    }

    // ---- fake bridge ----

    private static void fakeBridgeBuffersAndFences() {
        FakeGlBridge fake = new FakeGlBridge();
        int a = fake.makeBuffer(256);
        int b = fake.makeBuffer(128);
        check(a != 0 && b != 0 && a != b, "handles non-zero and distinct");

        ByteBuffer source = ByteBuffer.wrap(new byte[]{1, 2, 3, 4});
        fake.writeBuffer(a, 8, source);
        check(source.position() == 0, "writeBuffer does not move caller position");
        byte[] readBack = fake.bufferBytes(a);
        check(readBack[8] == 1 && readBack[11] == 4 && readBack[7] == 0,
                "written bytes read back at the right offset");

        boolean threwBounds = false;
        try {
            fake.writeBuffer(b, 126, ByteBuffer.wrap(new byte[]{9, 9, 9}));
        } catch (IndexOutOfBoundsException expected) {
            threwBounds = true;
        }
        check(threwBounds, "out-of-bounds write rejected");

        boolean threwDraw = false;
        try {
            fake.drawQuads(b, 0, 2); // 2 quads = 256 bytes > 128 capacity
        } catch (IndexOutOfBoundsException expected) {
            threwDraw = true;
        }
        check(threwDraw, "draw past buffer end rejected");

        int fence = fake.issueFence();
        check(!fake.fenceDone(fence), "fence starts incomplete");
        fake.completeFence(fence);
        check(fake.fenceDone(fence), "fence completes when told");
        fake.dropFence(fence);
        check(fake.liveFenceCount() == 0, "dropped fence forgotten");

        fake.setFencesCompleteImmediately(true);
        int instant = fake.issueFence();
        check(fake.fenceDone(instant), "immediate-completion mode works");
        fake.dropFence(instant);

        fake.dropBuffer(a);
        boolean threwUnknown = false;
        try {
            fake.dropBuffer(a);
        } catch (IllegalArgumentException expected) {
            threwUnknown = true;
        }
        check(threwUnknown, "double drop rejected");
        check(fake.liveBufferCount() == 1, "live buffer count tracks drops");
    }

    private static void fakeBridgeWithUploadRing() {
        // The fake must satisfy the real UploadRing lifecycle, not just
        // this lane's own tests.
        FakeGlBridge fake = new FakeGlBridge();
        int buffer = fake.makeBuffer(64 * QUAD);
        UploadRing ring = new UploadRing(fake, 1, 4096);
        Optional<UploadRing.UploadSlot> slot = ring.acquire();
        check(slot.isPresent(), "ring acquires against fake");
        slot.get().staging().put(new byte[QUAD]);
        ring.submit(slot.get(), buffer, 0, QUAD);
        check(ring.acquire().isEmpty(), "slot held while fake fence incomplete");
        fake.completeAllFences();
        check(ring.acquire().isPresent(), "slot freed after fake fence completes");
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAILED: " + label);
        }
    }
}
