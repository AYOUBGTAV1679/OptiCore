package dev.opticore.client.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * Minimal fullscreen scene-color composite. The source is always a separate
 * OptiCore target, so the pass never samples from the framebuffer it writes.
 * All entry points require the Minecraft render thread and a current GL context.
 */
public final class FullscreenCompositePass implements AutoCloseable {
    /**
     * Everything the fragment stage needs to apply sun shadows this frame. {@code viewInverse} is the
     * inverse of the camera view matrix used to draw the scene, so it maps view space to
     * camera-relative world space, which is exactly the space the shadow camera is centred in.
     */
    public record ShadowInputs(ShadowDepthTarget target, float[] viewInverse, float[] shadowViewProjection,
                               float[] sunDirection, float texelSizeUv, float worldUnitsPerTexel,
                               float depthRange, float strength) {
        public ShadowInputs {
            if (target == null) throw new IllegalArgumentException("Shadow target is required");
            requireFinite(viewInverse, 16, "view inverse");
            requireFinite(shadowViewProjection, 16, "shadow view-projection");
            requireFinite(sunDirection, 3, "sun direction");
            viewInverse = viewInverse.clone();
            shadowViewProjection = shadowViewProjection.clone();
            sunDirection = sunDirection.clone();
            if (!(texelSizeUv > 0.0f) || !(worldUnitsPerTexel > 0.0f) || !(depthRange > 0.0f)
                    || !Float.isFinite(texelSizeUv) || !Float.isFinite(worldUnitsPerTexel) || !Float.isFinite(depthRange)) {
                throw new IllegalArgumentException("Shadow texel size, texel footprint and depth range must be positive and finite");
            }
            if (!Float.isFinite(strength) || strength < 0.0f || strength > 1.0f) {
                throw new IllegalArgumentException("Shadow strength must be between 0 and 1");
            }
        }

        static void requireFinite(float[] values, int length, String label) {
            if (values == null || values.length != length) {
                throw new IllegalArgumentException(label + " must contain " + length + " values");
            }
            for (float value : values) {
                if (!Float.isFinite(value)) throw new IllegalArgumentException(label + " must be finite");
            }
        }
    }

    /**
     * Inputs for screen-space reflections on horizontal translucent surfaces. {@code preWaterDepthTexture} is the scene
     * depth captured before translucent geometry was drawn; {@code viewProjection} maps camera-relative world
     * positions to clip space for the same camera that drew the scene.
     */
    public record ReflectionInputs(int preWaterDepthTexture, float[] viewProjection, float strength,
                                   float rayLength, float steps, float thickness) {
        public ReflectionInputs {
            if (preWaterDepthTexture <= 0) throw new IllegalArgumentException("A pre-water depth texture is required");
            ShadowInputs.requireFinite(viewProjection, 16, "view-projection");
            viewProjection = viewProjection.clone();
            if (!Float.isFinite(strength) || strength < 0.0f || strength > 1.0f) {
                throw new IllegalArgumentException("Reflection strength must be between 0 and 1");
            }
            if (!(rayLength > 0.0f) || !Float.isFinite(rayLength) || !(steps >= 1.0f) || steps > 64.0f
                    || !(thickness > 0.0f) || !Float.isFinite(thickness)) {
                throw new IllegalArgumentException("Reflection ray length, steps (1-64) and thickness must be valid");
            }
        }
    }

    private GlShaderProgram program;
    private int vao;
    private int sceneColorLocation = -1;
    private int sceneDepthLocation = -1;
    private int warmthLocation = -1;
    private int fogStrengthLocation = -1;
    private int fogColorLocation = -1;
    private int fogStartLocation = -1;
    private int fogEndLocation = -1;
    private int exposureLocation = -1;
    private int contrastLocation = -1;
    private int saturationLocation = -1;
    private int inverseProjectionLocation = -1;
    private boolean closed;

    public void render(GlRenderTarget scene, RenderTarget destination, float warmth,
            float fogStrength, float[] inverseProjectionMatrix) {
        render(scene, destination, warmth, 1.0f, 1.0f, 1.0f, fogStrength,
                new float[]{0.62f, 0.70f, 0.78f}, 48.0f, 192.0f, inverseProjectionMatrix, null);
    }

    /**
     * Uses a precompiled pack program only when its source has passed the strict
     * fullscreen contract. A null program selects OptiCore's built-in fallback.
     * Program ownership remains with ShaderPackRuntime's bounded GL cache.
     */
    public void render(GlRenderTarget scene, RenderTarget destination, float warmth,
            float exposure, float contrast, float saturation, float fogStrength,
            float[] fogColor, float fogStart, float fogEnd,
            float[] inverseProjectionMatrix, GlShaderProgram packProgram) {
        render(scene, destination, warmth, exposure, contrast, saturation, fogStrength,
                fogColor, fogStart, fogEnd, inverseProjectionMatrix, packProgram, null);
    }

    /** Same as above; a non-null {@code shadows} also darkens sun-shadowed surfaces. */
    public void render(GlRenderTarget scene, RenderTarget destination, float warmth,
            float exposure, float contrast, float saturation, float fogStrength,
            float[] fogColor, float fogStart, float fogEnd,
            float[] inverseProjectionMatrix, GlShaderProgram packProgram, ShadowInputs shadows) {
        render(scene, destination, warmth, exposure, contrast, saturation, fogStrength,
                fogColor, fogStart, fogEnd, inverseProjectionMatrix, packProgram, shadows, null);
    }

    /** Same as above; a non-null {@code reflections} also reflects the scene in horizontal translucent surfaces. */
    public void render(GlRenderTarget scene, RenderTarget destination, float warmth,
            float exposure, float contrast, float saturation, float fogStrength,
            float[] fogColor, float fogStart, float fogEnd,
            float[] inverseProjectionMatrix, GlShaderProgram packProgram, ShadowInputs shadows,
            ReflectionInputs reflections) {
        RenderSystem.assertOnRenderThread();
        if (closed) throw new IllegalStateException("Composite pass is closed");
        if (scene == null || destination == null) throw new IllegalArgumentException("Scene and destination are required");
        if (scene.framebufferId() == destination.frameBufferId) {
            throw new IllegalArgumentException("Composite source and destination must be different framebuffers");
        }
        if (scene.width() != destination.width || scene.height() != destination.height) {
            throw new IllegalArgumentException("Composite source and destination dimensions must match");
        }
        if (!Float.isFinite(warmth) || warmth < 0.0f || warmth > 0.25f) {
            throw new IllegalArgumentException("Warmth must be between 0 and 0.25");
        }
        if (!Float.isFinite(exposure) || exposure < 0.5f || exposure > 1.5f) {
            throw new IllegalArgumentException("Exposure must be between 0.5 and 1.5");
        }
        if (!Float.isFinite(contrast) || contrast < 0.5f || contrast > 1.5f) {
            throw new IllegalArgumentException("Contrast must be between 0.5 and 1.5");
        }
        if (!Float.isFinite(saturation) || saturation < 0.0f || saturation > 2.0f) {
            throw new IllegalArgumentException("Saturation must be between 0 and 2");
        }
        if (!Float.isFinite(fogStrength) || fogStrength < 0.0f || fogStrength > 1.0f) {
            throw new IllegalArgumentException("Fog strength must be between 0 and 1");
        }
        if (fogColor == null || fogColor.length != 3) {
            throw new IllegalArgumentException("Fog color must contain 3 values");
        }
        for (float component : fogColor) {
            if (!Float.isFinite(component) || component < 0.0f || component > 1.0f) {
                throw new IllegalArgumentException("Fog color components must be finite and in [0, 1]");
            }
        }
        if (!Float.isFinite(fogStart) || !Float.isFinite(fogEnd)
                || fogStart < 0.0f || fogEnd <= fogStart) {
            throw new IllegalArgumentException("Fog end must be finite and greater than fog start");
        }
        if (inverseProjectionMatrix == null || inverseProjectionMatrix.length != 16) {
            throw new IllegalArgumentException("Inverse projection matrix must contain 16 values");
        }
        for (float value : inverseProjectionMatrix) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException("Inverse projection matrix must be finite");
        }

        // The VAO is required even for a pack program: core-profile contexts
        // reject glDrawArrays with VAO 0, although this pass uses gl_VertexID only.
        // Keep the built-in program initialized as the guaranteed fallback too.
        ensureInitialized();
        GlShaderProgram activeProgram = packProgram == null ? program : packProgram;
        int activeSceneColorLocation = packProgram == null ? sceneColorLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uSceneColor");
        int activeSceneDepthLocation = packProgram == null ? sceneDepthLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uSceneDepth");
        int activeWarmthLocation = packProgram == null ? warmthLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uWarmth");
        int activeFogStrengthLocation = packProgram == null ? fogStrengthLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uFogStrength");
        int activeFogColorLocation = packProgram == null ? fogColorLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uFogColor");
        int activeFogStartLocation = packProgram == null ? fogStartLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uFogStart");
        int activeFogEndLocation = packProgram == null ? fogEndLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uFogEnd");
        int activeExposureLocation = packProgram == null ? exposureLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uExposure");
        int activeContrastLocation = packProgram == null ? contrastLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uContrast");
        int activeSaturationLocation = packProgram == null ? saturationLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uSaturation");
        int activeInverseProjectionLocation = packProgram == null ? inverseProjectionLocation
                : GL20.glGetUniformLocation(activeProgram.id(), "uInverseProjection");
        if (activeSceneColorLocation < 0 || activeSceneDepthLocation < 0
                || activeWarmthLocation < 0 || activeFogStrengthLocation < 0
                || activeFogColorLocation < 0 || activeFogStartLocation < 0
                || activeFogEndLocation < 0 || activeExposureLocation < 0
                || activeContrastLocation < 0 || activeSaturationLocation < 0
                || activeInverseProjectionLocation < 0) {
            throw new IllegalStateException("Fullscreen shader program lost a required uniform");
        }

        int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        IntBuffer viewport = BufferUtils.createIntBuffer(4);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int previousTexture1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        int previousTexture2 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        int previousTexture3 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        ByteBuffer colorMask = BufferUtils.createByteBuffer(4);
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMask);

        try {
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, destination.frameBufferId);
            GL11.glViewport(0, 0, destination.width, destination.height);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDepthMask(false);
            GL11.glColorMask(true, true, true, true);

            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, scene.colorTextureId());
            GL20.glUseProgram(activeProgram.id());
            GL20.glUniform1i(activeSceneColorLocation, 0);
            GL20.glUniform1f(activeWarmthLocation, warmth);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, scene.depthTextureId());
            GL20.glUniform1i(activeSceneDepthLocation, 1);
            GL20.glUniform1f(activeFogStrengthLocation, fogStrength);
            GL20.glUniform3f(activeFogColorLocation, fogColor[0], fogColor[1], fogColor[2]);
            GL20.glUniform1f(activeFogStartLocation, fogStart);
            GL20.glUniform1f(activeFogEndLocation, fogEnd);
            GL20.glUniform1f(activeExposureLocation, exposure);
            GL20.glUniform1f(activeContrastLocation, contrast);
            GL20.glUniform1f(activeSaturationLocation, saturation);
            FloatBuffer inverseProjection = BufferUtils.createFloatBuffer(16);
            inverseProjection.put(inverseProjectionMatrix).flip();
            GL20.glUniformMatrix4fv(activeInverseProjectionLocation, false, inverseProjection);
            uploadShadows(activeProgram, shadows);
            uploadReflections(activeProgram, reflections);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL30.glBindVertexArray(vao);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
        } finally {
            GL30.glBindVertexArray(previousVao);
            GL20.glUseProgram(previousProgram);
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture1);
            GL13.glActiveTexture(GL13.GL_TEXTURE3);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture3);
            GL13.glActiveTexture(GL13.GL_TEXTURE2);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture2);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture0);
            GL13.glActiveTexture(previousActiveTexture);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GL11.glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
            restore(GL11.GL_BLEND, blend);
            restore(GL11.GL_DEPTH_TEST, depth);
            restore(GL11.GL_CULL_FACE, cull);
            restore(GL11.GL_SCISSOR_TEST, scissor);
            GL11.glDepthMask(depthMask);
            GL11.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0,
                    colorMask.get(2) != 0, colorMask.get(3) != 0);
        }
    }

    /**
     * Uploads the optional shadow uniforms of the currently bound program. When shadows are absent (or
     * the program does not declare them) it still writes strength 0, because uniform values persist
     * between frames and a stale non-zero strength would keep applying an old shadow map.
     */
    private static void uploadShadows(GlShaderProgram activeProgram, ShadowInputs shadows) {
        int id = activeProgram.id();
        int paramsLocation = GL20.glGetUniformLocation(id, "uShadowParams");
        if (paramsLocation < 0) return;
        int mapLocation = GL20.glGetUniformLocation(id, "uShadowMap");
        int viewProjectionLocation = GL20.glGetUniformLocation(id, "uShadowViewProjection");
        int viewInverseLocation = GL20.glGetUniformLocation(id, "uViewInverse");
        int sunLocation = GL20.glGetUniformLocation(id, "uSunDirection");
        if (shadows == null || mapLocation < 0 || viewProjectionLocation < 0
                || viewInverseLocation < 0 || sunLocation < 0) {
            GL20.glUniform4f(paramsLocation, 0.0f, 0.0f, 1.0f, 0.0f);
            return;
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, shadows.target().textureId());
        GL20.glUniform1i(mapLocation, 2);
        uploadMatrix(viewProjectionLocation, shadows.shadowViewProjection());
        uploadMatrix(viewInverseLocation, shadows.viewInverse());
        float[] sun = shadows.sunDirection();
        GL20.glUniform3f(sunLocation, sun[0], sun[1], sun[2]);
        GL20.glUniform4f(paramsLocation, shadows.texelSizeUv(), shadows.worldUnitsPerTexel(),
                shadows.depthRange(), shadows.strength());
    }

    /** Uploads the optional reflection uniforms; strength 0 whenever reflections are absent, as with shadows. */
    private static void uploadReflections(GlShaderProgram activeProgram, ReflectionInputs reflections) {
        int id = activeProgram.id();
        int paramsLocation = GL20.glGetUniformLocation(id, "uReflectParams");
        if (paramsLocation < 0) return;
        int depthLocation = GL20.glGetUniformLocation(id, "uPreWaterDepth");
        int viewProjectionLocation = GL20.glGetUniformLocation(id, "uViewProjection");
        if (reflections == null || depthLocation < 0 || viewProjectionLocation < 0) {
            GL20.glUniform4f(paramsLocation, 0.0f, 0.0f, 1.0f, 1.0f);
            return;
        }
        GL13.glActiveTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, reflections.preWaterDepthTexture());
        GL20.glUniform1i(depthLocation, 3);
        uploadMatrix(viewProjectionLocation, reflections.viewProjection());
        GL20.glUniform4f(paramsLocation, reflections.strength(), reflections.rayLength(),
                reflections.steps(), reflections.thickness());
    }

    private static void uploadMatrix(int location, float[] matrix) {
        FloatBuffer buffer = BufferUtils.createFloatBuffer(16);
        buffer.put(matrix).flip();
        GL20.glUniformMatrix4fv(location, false, buffer);
    }

    private void ensureInitialized() {
        if (program != null && vao != 0) return;

        // This contract is intentionally scoped to this exact fullscreen composite
        // path. It is not a general validator for arbitrary shader-pack programs.
        FullscreenShaderContract.Result contract = FullscreenShaderContract.validate(
                FullscreenCompositeSources.VERTEX, FullscreenCompositeSources.FRAGMENT);
        if (!contract.supported()) {
            throw new IllegalStateException("Fullscreen composite shader violates its interface contract: "
                    + String.join("; ", contract.diagnostics()));
        }

        GlShaderProgram compiled = GlShaderProgram.compileAndLink("OptiCore fullscreen composite",
                FullscreenCompositeSources.VERTEX, FullscreenCompositeSources.FRAGMENT);
        int createdVao = 0;
        try {
            int color = GL20.glGetUniformLocation(compiled.id(), "uSceneColor");
            int depth = GL20.glGetUniformLocation(compiled.id(), "uSceneDepth");
            int warmth = GL20.glGetUniformLocation(compiled.id(), "uWarmth");
            int fog = GL20.glGetUniformLocation(compiled.id(), "uFogStrength");
            int fogColor = GL20.glGetUniformLocation(compiled.id(), "uFogColor");
            int fogStart = GL20.glGetUniformLocation(compiled.id(), "uFogStart");
            int fogEnd = GL20.glGetUniformLocation(compiled.id(), "uFogEnd");
            int exposure = GL20.glGetUniformLocation(compiled.id(), "uExposure");
            int contrast = GL20.glGetUniformLocation(compiled.id(), "uContrast");
            int saturation = GL20.glGetUniformLocation(compiled.id(), "uSaturation");
            int inverseProjection = GL20.glGetUniformLocation(compiled.id(), "uInverseProjection");
            if (color < 0 || depth < 0 || warmth < 0 || fog < 0
                    || fogColor < 0 || fogStart < 0 || fogEnd < 0
                    || exposure < 0 || contrast < 0 || saturation < 0 || inverseProjection < 0) {
                throw new IllegalStateException("Fullscreen composite shader is missing a required uniform");
            }

            createdVao = GL30.glGenVertexArrays();
            if (createdVao == 0) {
                throw new IllegalStateException("OpenGL could not allocate fullscreen VAO");
            }

            // Publish the initialized resources only after every required object
            // and uniform has been validated successfully.
            program = compiled;
            vao = createdVao;
            sceneColorLocation = color;
            sceneDepthLocation = depth;
            warmthLocation = warmth;
            fogStrengthLocation = fog;
            fogColorLocation = fogColor;
            fogStartLocation = fogStart;
            fogEndLocation = fogEnd;
            exposureLocation = exposure;
            contrastLocation = contrast;
            saturationLocation = saturation;
            inverseProjectionLocation = inverseProjection;
        } catch (RuntimeException | Error failure) {
            if (createdVao != 0) GL30.glDeleteVertexArrays(createdVao);
            compiled.close();
            throw failure;
        }
    }

    private static void restore(int capability, boolean enabled) {
        if (enabled) GL11.glEnable(capability);
        else GL11.glDisable(capability);
    }

    @Override
    public void close() {
        RenderSystem.assertOnRenderThread();
        if (closed) return;
        if (vao != 0) GL30.glDeleteVertexArrays(vao);
        vao = 0;
        if (program != null) program.close();
        program = null;
        sceneColorLocation = -1;
        sceneDepthLocation = -1;
        warmthLocation = -1;
        fogStrengthLocation = -1;
        fogColorLocation = -1;
        fogStartLocation = -1;
        fogEndLocation = -1;
        exposureLocation = -1;
        contrastLocation = -1;
        saturationLocation = -1;
        inverseProjectionLocation = -1;
        closed = true;
    }
}
