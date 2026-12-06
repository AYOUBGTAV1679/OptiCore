package dev.opticore.client.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.opticore.OptiCoreConfig;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.slf4j.Logger;

/**
 * Captures what the composite pass needs for screen-space water reflections.
 *
 * <p>Water is found without any special shader: the scene depth is copied once just before vanilla draws
 * translucent terrain ({@code AFTER_BLOCK_ENTITIES}); in the composite pass a pixel is a translucent surface
 * when its final depth is clearly in front of that copy, and a reflective one when its normal also points
 * up. That covers water, ice and glass floors, and ignores waterfalls and glass walls.</p>
 *
 * <p>Limits, all deliberate: Fabulous graphics is not supported (its translucent pipeline uses other
 * targets), reflections are skipped while the camera is inside a fluid, and only on-screen content can be
 * reflected, with the sky colour as the fallback. Three consecutive capture failures disable the feature until
 * it is toggled or the world changes.</p>
 */
public final class WaterReflectionRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TARGET_KEY = "water-pre-translucent-depth";
    private static final int MAX_CONSECUTIVE_FAILURES = 3;

    private static GlRenderTarget preWaterDepth;
    private static boolean capturedThisFrame;
    private static int consecutiveFailures;
    private static boolean disabledByFailure;
    private static volatile State state = State.DISABLED;

    private WaterReflectionRuntime() {}

    /** What the feature is doing, for the settings screen (each value has a translated description). */
    public enum State { DISABLED, ACTIVE, FABULOUS, IN_FLUID, NEEDS_WORLD_PASS, FAILED, NO_WORLD }

    public static State state() { return state; }

    /** Quality level 1-3 mapped to {steps, ray length in blocks, hit thickness in blocks}. */
    static float[] qualityParameters(int level) {
        return switch (Math.max(1, Math.min(3, level))) {
            case 1 -> new float[] {16.0f, 48.0f, 2.0f};
            case 3 -> new float[] {48.0f, 80.0f, 1.0f};
            default -> new float[] {32.0f, 64.0f, 1.5f};
        };
    }

    /** Called for every level render stage; only AFTER_BLOCK_ENTITIES does any work. */
    public static void onWorldRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        capturedThisFrame = false;
        if (!OptiCoreConfig.ENABLE_EXPERIMENTAL_WATER_REFLECTIONS.get()) {
            if (preWaterDepth != null) releaseGpu();
            disabledByFailure = false;
            consecutiveFailures = 0;
            state = State.DISABLED;
            return;
        }
        if (!OptiCoreConfig.ENABLE_EXPERIMENTAL_WORLD_PASS.get()) {
            state = State.NEEDS_WORLD_PASS;
            return;
        }
        if (disabledByFailure) {
            state = State.FAILED;
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        if (minecraft.options.graphicsMode().get() == GraphicsStatus.FABULOUS) {
            state = State.FABULOUS;
            return;
        }
        if (event.getCamera().getFluidInCamera() != FogType.NONE) {
            state = State.IN_FLUID;
            return;
        }
        try {
            RenderTarget main = minecraft.getMainRenderTarget();
            preWaterDepth = GlRenderTargetManager.acquire(TARGET_KEY, main.width, main.height);
            preWaterDepth.copyDepthFrom(main);
            capturedThisFrame = true;
            consecutiveFailures = 0;
            state = State.ACTIVE;
        } catch (RuntimeException failure) {
            consecutiveFailures++;
            capturedThisFrame = false;
            state = State.FAILED;
            LOGGER.warn("[OptiCore] Water reflection depth capture failed ({}/{}): {}",
                    consecutiveFailures, MAX_CONSECUTIVE_FAILURES, failure.getMessage());
            if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                disabledByFailure = true;
                releaseGpu();
                LOGGER.warn("[OptiCore] Water reflections disabled for this session after repeated failures.");
            }
        }
    }

    /**
     * Reflection inputs for the composite pass of this frame, or null when reflections should not be drawn. The
     * capture is consumed, so a frame in which the capture stage did not run can never reuse an old depth copy.
     */
    public static FullscreenCompositePass.ReflectionInputs inputs(RenderLevelStageEvent event) {
        boolean captured = capturedThisFrame;
        capturedThisFrame = false;
        if (!captured || preWaterDepth == null || preWaterDepth.isClosed()) return null;
        float strength = OptiCoreConfig.WATER_REFLECTION_STRENGTH.get().floatValue();
        if (!(strength > 0.0f)) return null;
        try {
            float[] projection = new float[16];
            event.getProjectionMatrix().get(projection);
            float[] modelView = new float[16];
            event.getPoseStack().last().pose().get(modelView);
            float[] quality = qualityParameters(OptiCoreConfig.WATER_REFLECTION_QUALITY.get());
            return new FullscreenCompositePass.ReflectionInputs(preWaterDepth.depthTextureId(),
                    ShadowCameraMatrices.multiply(projection, modelView), Math.min(1.0f, strength),
                    quality[1], quality[0], quality[2]);
        } catch (RuntimeException failure) {
            state = State.FAILED;
            return null;
        }
    }

    /** Frees the depth copy. Safe from any thread; GL work is deferred to the render thread. */
    public static void releaseGpu() {
        if (RenderSystem.isOnRenderThread()) {
            capturedThisFrame = false;
            preWaterDepth = null;
            GlRenderTargetManager.release(TARGET_KEY);
        } else {
            RenderSystem.recordRenderCall(WaterReflectionRuntime::releaseGpu);
        }
    }

    /** Called when the player leaves the world; also re-arms a feature disabled by failures. */
    public static void onWorldUnloaded() {
        releaseGpu();
        disabledByFailure = false;
        consecutiveFailures = 0;
        state = State.NO_WORLD;
    }
}
