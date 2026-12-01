package dev.opticore.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.opticore.mixin.LevelRendererViewAreaAccessor;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Discovers loaded opaque terrain sections that can contribute to a directional shadow map.
 *
 * <p>This intentionally reads the complete ViewArea grid rather than the player's frustum-visible
 * list. It only returns candidates; it does not issue draw calls or alter GL state.</p>
 */
public final class ShadowTerrainSectionSource {
    public static final int MAX_CANDIDATE_SECTIONS = 8192;

    public record Candidate(ChunkRenderDispatcher.RenderChunk section,
                            VertexBuffer solidBuffer, List<VertexBuffer> casterBuffers,
                            AABB bounds, double distanceSquared) {
        public Candidate {
            casterBuffers = List.copyOf(casterBuffers);
            if (solidBuffer == null || casterBuffers.isEmpty() || !casterBuffers.contains(solidBuffer)) {
                throw new IllegalArgumentException("A terrain shadow candidate must contain its primary caster buffer");
            }
        }
    }

    public record Snapshot(List<Candidate> candidates, int scannedSections,
                           int rejectedSections, boolean truncated) {
        public Snapshot {
            candidates = List.copyOf(candidates);
        }
    }

    private ShadowTerrainSectionSource() {}

    /** Must be called on the render thread while the target client world is active. */
    public static Snapshot collect(LevelRenderer renderer,
                                   DirectionalShadowCamera.Camera shadowCamera,
                                   double halfExtent, double near, double far) {
        RenderSystem.assertOnRenderThread();
        if (renderer == null || shadowCamera == null) {
            return new Snapshot(List.of(), 0, 0, false);
        }

        ViewArea viewArea = ((LevelRendererViewAreaAccessor) renderer).opticore$getViewArea();
        if (viewArea == null || viewArea.chunks == null || viewArea.chunks.length == 0) {
            return new Snapshot(List.of(), 0, 0, false);
        }

        List<Candidate> candidates = new ArrayList<>();
        int scanned = 0;
        int rejected = 0;
        // Keep the vanilla terrain layers that can contribute opaque or alpha-tested
        // silhouettes. Translucent geometry is deliberately excluded from this depth pass.
        List<RenderType> casterLayers = List.of(
                RenderType.solid(), RenderType.cutoutMipped(), RenderType.cutout());

        for (ChunkRenderDispatcher.RenderChunk section : viewArea.chunks) {
            if (section == null) {
                rejected++;
                continue;
            }
            scanned++;
            ChunkRenderDispatcher.CompiledChunk compiled = section.getCompiledChunk();
            if (compiled == null || compiled.hasNoRenderableLayers()) {
                rejected++;
                continue;
            }

            List<VertexBuffer> casterBuffers = new ArrayList<>(casterLayers.size());
            for (RenderType layer : casterLayers) {
                if (compiled.isEmpty(layer)) continue;
                VertexBuffer layerBuffer = section.getBuffer(layer);
                if (layerBuffer != null && !layerBuffer.isInvalid()) {
                    casterBuffers.add(layerBuffer);
                }
            }
            if (casterBuffers.isEmpty()) {
                rejected++;
                continue;
            }
            // Preserve the old solidBuffer accessor for existing callers. When a
            // section has only cutout geometry, its first valid caster buffer is primary.
            VertexBuffer buffer = casterBuffers.get(0);

            AABB bounds = section.getBoundingBox();
            if (!ShadowCasterCulling.mayCastShadow(shadowCamera, halfExtent, near, far,
                    bounds.minX, bounds.minY, bounds.minZ,
                    bounds.maxX, bounds.maxY, bounds.maxZ)) {
                rejected++;
                continue;
            }

            double dx = bounds.getCenter().x - shadowCamera.centerX();
            double dy = bounds.getCenter().y - shadowCamera.centerY();
            double dz = bounds.getCenter().z - shadowCamera.centerZ();
            candidates.add(new Candidate(section, buffer, casterBuffers, bounds,
                    dx * dx + dy * dy + dz * dz));
        }

        candidates.sort(Comparator.comparingDouble(Candidate::distanceSquared));
        boolean truncated = candidates.size() > MAX_CANDIDATE_SECTIONS;
        if (truncated) {
            candidates = new ArrayList<>(candidates.subList(0, MAX_CANDIDATE_SECTIONS));
        }
        return new Snapshot(candidates, scanned, rejected, truncated);
    }
}
