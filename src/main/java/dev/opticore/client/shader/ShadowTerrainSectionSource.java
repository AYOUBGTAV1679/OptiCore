package dev.opticore.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.world.phys.AABB;
import dev.opticore.mixin.LevelRendererViewAreaAccessor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Discovers loaded opaque terrain sections that can contribute to a directional shadow map.
 *
 * <p>This intentionally reads the complete ViewArea grid rather than the player-frustum
 * visibleSections list. It only returns candidates; it does not issue draw calls or alter GL state.</p>
 */
public final class ShadowTerrainSectionSource {
    public static final int MAX_CANDIDATE_SECTIONS = 8192;

    public record Candidate(SectionRenderDispatcher.RenderSection section,
                            VertexBuffer solidBuffer, AABB bounds, double distanceSquared) {}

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
        RenderType solidLayer = RenderType.solid();

        for (SectionRenderDispatcher.RenderSection section : viewArea.chunks) {
            if (section == null) {
                rejected++;
                continue;
            }
            scanned++;
            SectionRenderDispatcher.CompiledSection compiled = section.getCompiled();
            if (compiled == null || compiled.hasNoRenderableLayers() || compiled.isEmpty(solidLayer)) {
                rejected++;
                continue;
            }

            VertexBuffer buffer = section.getBuffer(solidLayer);
            if (buffer == null || buffer.isInvalid()) {
                rejected++;
                continue;
            }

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
            candidates.add(new Candidate(section, buffer, bounds, dx * dx + dy * dy + dz * dz));
        }

        candidates.sort(Comparator.comparingDouble(Candidate::distanceSquared));
        boolean truncated = candidates.size() > MAX_CANDIDATE_SECTIONS;
        if (truncated) {
            candidates = new ArrayList<>(candidates.subList(0, MAX_CANDIDATE_SECTIONS));
        }
        return new Snapshot(candidates, scanned, rejected, truncated);
    }
}
