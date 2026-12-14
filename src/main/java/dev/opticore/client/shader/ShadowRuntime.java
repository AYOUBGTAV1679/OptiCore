package dev.opticore.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import dev.opticore.OptiCoreConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;

/**
 * Per-frame owner of the directional shadow depth map.
 *
 * <p>Once per frame, before vanilla draws terrain ({@code AFTER_SKY}), it derives the sun direction,
 * builds the shadow camera, collects every loaded terrain section that can cast into the map
 * (independent of the player's view frustum) and renders them depth-only into a
 * {@link ShadowDepthTarget}. The result is the depth map plus the matching {@link ShadowUniforms}.
 *
 * <p><b>Scope:</b> this produces the shadow map and the data needed to sample it. The built-in
 * composite pass applies it (when the experimental world pass is also enabled). See docs/SHADOWS-STATUS.md.
 *
 * <p>Safety: off by default; any failure leaves the vanilla frame untouched, and three consecutive
 * failures disable the pass until the option is toggled or the world changes. All GPU resources
 * are released when the option is turned off, the world unloads, resources reload, or the
 * resolution changes.</p>
 */
public final class ShadowRuntime {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long DEPTH_BUDGET_BYTES = 64L * 1024L * 1024L;
    private static final int MAX_CONSECUTIVE_FAILURES = 3;

    /** What the last frame did, for diagnostics and the settings screen. */
    public record Status(boolean rendered, String reason, int resolution,
                         int sectionsDrawn, int buffersDrawn, double cpuMillis, int casterBoxes) {
        public Status(boolean rendered, String reason, int resolution, int sectionsDrawn, int buffersDrawn, double cpuMillis) {
            this(rendered, reason, resolution, sectionsDrawn, buffersDrawn, cpuMillis, 0);
        }
    }

    /** What the composite pass needs to sample this frame's depth map. */
    public record Sampling(ShadowDepthTarget target, float[] shadowViewProjection, float[] sunDirection,
                           float texelSizeUv, float worldUnitsPerTexel, float depthRange, float elevationFade) {}

    private static ShadowDepthTarget target;
    private static Sampling latestSampling;
    private static ShadowUniforms latestUniforms;
    private static int consecutiveFailures;
    private static boolean disabledByFailure;
    private static long passCount;
    private static volatile Status status = new Status(false, "disabled", 0, 0, 0, 0.0);

    private ShadowRuntime() {}

    public static Status status() { return status; }

    /** Matrices matching the depth map from the last successful pass; null if none. Render thread only. */
    public static ShadowUniforms latestUniforms() { return latestUniforms; }

    /** Sampling data from this frame's successful pass; null when no valid map exists. Render thread only. */
    public static Sampling sampling() { return latestSampling; }

    /** The depth map from the last successful pass; null if none. Render thread only. */
    public static ShadowDepthTarget depthTarget() { return latestUniforms == null ? null : target; }

    public static void onWorldRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) return;
        if (!OptiCoreConfig.ENABLE_EXPERIMENTAL_SHADOWS.get()) {
            releaseGpu();
            disabledByFailure = false;
            consecutiveFailures = 0;
            status = new Status(false, "disabled", 0, 0, 0, 0.0);
            return;
        }
        if (disabledByFailure) {
            status = new Status(false, "disabled after repeated failures", 0, 0, 0, 0.0);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            releaseGpu();
            return;
        }
        if (!level.dimensionType().hasSkyLight()) {
            releaseGpu();
            status = new Status(false, "dimension has no sun", 0, 0, 0, 0.0);
            return;
        }

        ShadowLightDirection sun = ShadowLightDirection.fromSunAngle(level.getSunAngle(event.getPartialTick()));
        if (!sun.usable()) {
            // Keep the allocated map: dusk and dawn repeat every day and reallocating is wasteful.
            latestUniforms = null;
            latestSampling = null;
            status = new Status(false, "sun is near or below the horizon", target == null ? 0 : target.width(), 0, 0, 0.0);
            return;
        }

        try {
            renderFrame(event, level, sun);
        } catch (RuntimeException | Error failure) {
            recordFailure(failure.getClass().getSimpleName() + ": " + failure.getMessage());
        }
    }

    private static void renderFrame(RenderLevelStageEvent event, ClientLevel level, ShadowLightDirection sun) {
        long started = System.nanoTime();
        ShadowQualityPlan.Plan plan = ShadowQualityPlan.plan(
                OptiCoreConfig.SHADOW_RESOLUTION.get(), OptiCoreConfig.SHADOW_DISTANCE.get(),
                GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE), DEPTH_BUDGET_BYTES, level.getHeight());
        if (!plan.enabled()) {
            releaseGpu();
            status = new Status(false, String.join(" ", plan.notes()), 0, 0, 0, 0.0);
            return;
        }
        if (target == null || target.width() != plan.resolution()) {
            releaseGpu();
            target = ShadowDepthTarget.create(plan.resolution(), plan.resolution());
            LOGGER.info("[OptiCore] Allocated {}x{} shadow depth map ({} KiB)",
                    plan.resolution(), plan.resolution(), plan.estimatedDepthBytes() / 1024L);
        }

        Vec3 cameraPosition = event.getCamera().getPosition();
        DirectionalShadowCamera.Camera camera = DirectionalShadowCamera.create(
                cameraPosition.x, cameraPosition.y, cameraPosition.z,
                sun.x(), sun.y(), sun.z(),
                plan.halfExtent(), plan.near(), plan.far(), plan.resolution());

        ShadowTerrainSectionSource.Snapshot sections = ShadowTerrainSectionSource.collect(
                event.getLevelRenderer(), camera, plan.halfExtent(), plan.near(), plan.far());

        // The camera's own view matrix is in absolute world coordinates. Both the depth pass (sections are
        // positioned by ChunkOffset = origin - centre) and the sampling shader (positions relative to the
        // player camera) work with small relative numbers, so each gets a matching relative view matrix.
        float[] projection = camera.projectionMatrix();
        float[] snappedView = DirectionalShadowCamera.viewRelativeTo(camera, plan.near(), plan.far(),
                camera.centerX(), camera.centerY(), camera.centerZ());
        float[] playerView = DirectionalShadowCamera.viewRelativeTo(camera, plan.near(), plan.far(),
                cameraPosition.x, cameraPosition.y, cameraPosition.z);

        ShadowTerrainRenderer.DrawStats[] drawn = new ShadowTerrainRenderer.DrawStats[1];
        int[] casterBoxes = new int[1];
        ShadowPass.Result result = ShadowPass.execute(target, snappedView, projection, lightViewProjection -> {
            drawn[0] = ShadowTerrainRenderer.draw(sections.candidates(), snappedView, projection,
                    camera.centerX(), camera.centerY(), camera.centerZ());
            if (OptiCoreConfig.SHADOW_ENTITIES.get()) {
                casterBoxes[0] = ShadowEntityPass.draw(level, cameraPosition, camera, plan,
                        event.getPartialTick(), lightViewProjection);
            }
        });
        double millis = (System.nanoTime() - started) / 1.0e6;
        if (!result.successful() || drawn[0] == null) {
            recordFailure(result.successful() ? "no draw statistics" : result.diagnostic());
            return;
        }

        consecutiveFailures = 0;
        latestUniforms = ShadowUniforms.of(playerView, projection);
        latestSampling = new Sampling(target, ShadowCameraMatrices.multiply(projection, playerView),
                new float[] {(float) sun.x(), (float) sun.y(), (float) sun.z()},
                1.0f / plan.resolution(), (float) camera.worldUnitsPerTexel(),
                (float) (plan.far() - plan.near()), (float) sun.fade());
        status = new Status(true, "ok", plan.resolution(), drawn[0].sections(), drawn[0].buffers(), millis, casterBoxes[0]);
        passCount++;
        if (passCount == 1L || passCount % 1200L == 0L) {
            LOGGER.info("[OptiCore] Shadow pass #{}: {} sections / {} buffers drawn ({} candidates, {} scanned), {} ms CPU",
                    passCount, drawn[0].sections(), drawn[0].buffers(), sections.candidates().size(),
                    sections.scannedSections(), String.format(java.util.Locale.ROOT, "%.2f", millis));
        }
    }

    private static void recordFailure(String diagnostic) {
        consecutiveFailures++;
        latestUniforms = null;
        latestSampling = null;
        status = new Status(false, "failed: " + diagnostic, 0, 0, 0, 0.0);
        LOGGER.warn("[OptiCore] Shadow pass failed ({}/{}): {}", consecutiveFailures, MAX_CONSECUTIVE_FAILURES, diagnostic);
        if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
            disabledByFailure = true;
            releaseGpu();
            LOGGER.warn("[OptiCore] Shadows disabled for this session after repeated failures; toggle the option or rejoin to retry.");
        }
    }

    /** Frees the depth map. Safe from any thread; GL work is deferred to the render thread. */
    public static void releaseGpu() {
        if (RenderSystem.isOnRenderThread()) {
            closeNow();
        } else {
            RenderSystem.recordRenderCall(ShadowRuntime::closeNow);
        }
    }

    /** Called when the player leaves the world; also re-arms a pass that was disabled by failures. */
    public static void onWorldUnloaded() {
        releaseGpu();
        disabledByFailure = false;
        consecutiveFailures = 0;
        status = new Status(false, "no world", 0, 0, 0, 0.0);
    }

    private static void closeNow() {
        ShadowEntityPass.release();
        latestUniforms = null;
        latestSampling = null;
        if (target != null) {
            try {
                target.close();
            } catch (RuntimeException failure) {
                LOGGER.warn("[OptiCore] Failed to release shadow depth map", failure);
            }
            target = null;
        }
    }
}
