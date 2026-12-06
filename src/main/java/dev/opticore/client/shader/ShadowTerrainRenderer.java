package dev.opticore.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Draws already-compiled vanilla terrain section buffers into the currently bound shadow depth
 * target. Call it only from a {@link ShadowPass.CasterRenderer}.
 *
 * <p>It reuses Minecraft's own section {@link VertexBuffer}s and the vanilla cutout-mipped terrain
 * program, driving them exactly as {@code LevelRenderer.renderChunkLayer} does (sampler setup,
 * matrix uniforms, per-section {@code ChunkOffset}, {@code bind()}/{@code draw()}, then
 * {@code ShaderInstance.clear()} and {@code VertexBuffer.unbind()}). No buffer is created, mutated
 * or freed here, so Minecraft's upload and disposal lifecycle is untouched.</p>
 *
 * <p>The cutout-mipped program discards fragments below an alpha threshold, so leaves, grass and
 * other cut-out blocks cast cut-out shadows. That threshold is 0.5, slightly stricter than the
 * plain cutout layer's; for depth-only output the difference is negligible. Colour writes are
 * already masked off by {@link ShadowPass}.</p>
 *
 * <p>{@code lightView} must be a centre-relative view matrix (see
 * {@link DirectionalShadowCamera#viewRelativeTo}), because each section is positioned by
 * {@code ChunkOffset = sectionOrigin - centre}, mirroring how vanilla offsets sections from the camera.
 * The camera's own absolute view matrix would draw everything in the wrong place.</p>
 */
final class ShadowTerrainRenderer {
    private ShadowTerrainRenderer() {}

    record DrawStats(int sections, int buffers) {}

    static DrawStats draw(List<ShadowTerrainSectionSource.Candidate> candidates,
                          float[] lightView, float[] lightProjection,
                          double centerX, double centerY, double centerZ) {
        RenderSystem.assertOnRenderThread();
        ShaderInstance shader = GameRenderer.getRendertypeCutoutMippedShader();
        if (shader == null) {
            throw new IllegalStateException("Vanilla cutout-mipped terrain shader is not loaded");
        }

        Matrix4f view = new Matrix4f().set(lightView);
        Matrix4f projection = new Matrix4f().set(lightProjection);

        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        for (int unit = 0; unit < 12; unit++) {
            shader.setSampler("Sampler" + unit, RenderSystem.getShaderTexture(unit));
        }
        if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(view);
        if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(projection);
        if (shader.COLOR_MODULATOR != null) shader.COLOR_MODULATOR.set(1.0f, 1.0f, 1.0f, 1.0f);
        shader.apply();

        var chunkOffset = shader.CHUNK_OFFSET;
        int sections = 0;
        int buffers = 0;
        try {
            for (ShadowTerrainSectionSource.Candidate candidate : candidates) {
                if (chunkOffset != null) {
                    BlockPos origin = candidate.section().getOrigin();
                    chunkOffset.set((float) (origin.getX() - centerX),
                            (float) (origin.getY() - centerY),
                            (float) (origin.getZ() - centerZ));
                    chunkOffset.upload();
                }
                boolean drewAny = false;
                for (VertexBuffer buffer : candidate.casterBuffers()) {
                    if (buffer.isInvalid()) continue;
                    buffer.bind();
                    buffer.draw();
                    buffers++;
                    drewAny = true;
                }
                if (drewAny) sections++;
            }
        } finally {
            if (chunkOffset != null) chunkOffset.set(0.0f, 0.0f, 0.0f);
            // clear() also resets ShaderInstance's cached "last program", so the next vanilla
            // apply() always re-binds its own program after ShadowPass restores GL state.
            shader.clear();
            VertexBuffer.unbind();
        }
        return new DrawStats(sections, buffers);
    }
}
