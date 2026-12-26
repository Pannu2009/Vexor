package com.arzh.vexor.client.render.host.gl;

import com.arzh.vexor.client.render.core.SurfaceKind;
import com.arzh.vexor.client.render.draw.GlBridge;
import com.arzh.vexor.client.render.draw.SectionTransform;

import java.util.List;
import java.util.Objects;

/**
 * Issues planned {@link DrawCommand}s through a {@link GlBridge}, one
 * section at a time, in pass order.
 *
 * <p>Per command, in this exact order:
 * <ol>
 *   <li>if the surface kind changed since the previous command, the pass
 *       listener runs (blend/depth/alpha-cutoff state for the new pass);</li>
 *   <li>the origin setter uploads this section's
 *       {@code uSectionOriginMinusCamera} uniform;</li>
 *   <li>{@code bridge.drawQuads(...)} issues the draw.</li>
 * </ol>
 * The origin is uploaded before EVERY command, even when the previous
 * command was the same section: one vec3 uniform is negligible next to a
 * draw call, and "always set it" removes a whole class of stale-uniform
 * bugs (state left by other renderers, pass changes, future reordering).
 *
 * <p>What the executor does NOT do: bind the shader program, texture, or
 * framebuffer, set view/projection uniforms, or clear. That is frame setup
 * owned by the host integration, done once before {@link #execute}. The
 * callbacks are how the platform layer (LWJGL bridge) plugs its uniform
 * and pass-state code into this pure-Java sequencing, which is what makes
 * the sequence unit-testable against {@link FakeGlBridge}.
 *
 * <p>Input must already be in pass order (as {@link SectionDrawPlanner}
 * produces). The executor validates this up front and refuses a regressing
 * list BEFORE issuing any draw, rather than silently re-sorting: re-sorting
 * here could disturb translucent far-to-near order decided upstream, and a
 * regressing list means a planner/caller bug that should surface loudly,
 * not be papered over mid-frame.
 */
public final class DrawExecutor {

    /**
     * Uploads the section-origin uniform for the next draw.
     * {@code originX/Y/Z} are origin-minus-camera in blocks, ready for
     * {@code uSectionOriginMinusCamera}; the transform is passed too for
     * implementations that want the section address itself.
     */
    @FunctionalInterface
    public interface OriginSetter {
        void setOrigin(SectionTransform transform, float originX, float originY, float originZ);
    }

    /**
     * Applies pipeline state for a surface kind. Called once per kind
     * change, including the first command. Typical work: blend on/off,
     * depth-mask, alpha-cutoff uniform.
     */
    @FunctionalInterface
    public interface PassListener {
        void onPass(SurfaceKind kind);
    }

    private final GlBridge bridge;
    private final OriginSetter originSetter;
    private final PassListener passListener;

    public DrawExecutor(GlBridge bridge, OriginSetter originSetter) {
        this(bridge, originSetter, kind -> { });
    }

    public DrawExecutor(GlBridge bridge, OriginSetter originSetter, PassListener passListener) {
        this.bridge = Objects.requireNonNull(bridge, "bridge");
        this.originSetter = Objects.requireNonNull(originSetter, "originSetter");
        this.passListener = Objects.requireNonNull(passListener, "passListener");
    }

    /**
     * Issues every command against {@code vertexBuffer} (a handle from
     * {@code bridge.makeBuffer}). Camera position is in blocks, double
     * precision; each command's origin-minus-camera is derived from it.
     *
     * @return number of draws issued (== commands.size())
     * @throws IllegalArgumentException if commands regress in pass order,
     *         or the buffer handle is 0; nothing is drawn in that case
     */
    public int execute(List<DrawCommand> commands, int vertexBuffer,
                       double cameraX, double cameraY, double cameraZ) {
        Objects.requireNonNull(commands, "commands");
        if (vertexBuffer == 0) {
            throw new IllegalArgumentException("vertexBuffer handle 0 is never valid");
        }
        // Pre-validate the whole list so a bad frame draws nothing instead
        // of half a frame.
        int previousRank = -1;
        for (DrawCommand command : commands) {
            Objects.requireNonNull(command, "command");
            int rank = SectionDrawPlanner.passRank(command.kind());
            if (rank < previousRank) {
                throw new IllegalArgumentException(
                        "commands out of pass order: " + command.kind()
                                + " after a later pass; plan through SectionDrawPlanner");
            }
            previousRank = rank;
        }

        SurfaceKind currentKind = null;
        int issued = 0;
        for (DrawCommand command : commands) {
            if (command.kind() != currentKind) {
                passListener.onPass(command.kind());
                currentKind = command.kind();
            }
            float[] origin = command.originMinusCamera(cameraX, cameraY, cameraZ);
            originSetter.setOrigin(command.transform(), origin[0], origin[1], origin[2]);
            bridge.drawQuads(vertexBuffer, command.firstVertex(), command.quadCount());
            issued++;
        }
        return issued;
    }
}
