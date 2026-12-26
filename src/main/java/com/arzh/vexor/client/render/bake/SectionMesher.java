package com.arzh.vexor.client.render.bake;

/**
 * Turns a section snapshot into mesh bytes. Implemented outside bake
 * (platform/core) where real block data lives. Called on crew worker
 * threads; must be thread-safe for concurrent sections. Any exception is
 * converted by the crew into a fail-open-to-vanilla outcome.
 */
@FunctionalInterface
public interface SectionMesher {

    MeshPayload mesh(SectionSnapshot snapshot) throws Exception;
}
