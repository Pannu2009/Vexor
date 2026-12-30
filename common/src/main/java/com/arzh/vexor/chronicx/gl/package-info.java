/**
 * ChronicX stage 5 (render-integration), GL half.
 *
 * <p>Low-level GL submission: buffers, vertex arrays, shaders, render
 * state, and {@link DrawSubmitter} turning draw batches into GL calls.
 * Render thread only; the {@code gl.lwjgl} subpackage binds the
 * {@link Gl} seam to LWJGL.
 *
 * <p>Boundary: knows geometry and GL state only. No world reads, no
 * meshing, no visibility or suppression decisions, and no section
 * lifecycle; the sink decides what is stored and drawable, this
 * package only uploads and draws what it is handed.
 *
 * <p>No duplicate vanilla work: unchanged geometry stays in its arena
 * slot and is redrawn in place, render state changes are tracked
 * instead of blindly re-issued, and nothing here draws a layer vanilla
 * is already drawing that frame. See
 * {@code docs/chronicx-separation.md}.
 */
package com.arzh.vexor.chronicx.gl;
