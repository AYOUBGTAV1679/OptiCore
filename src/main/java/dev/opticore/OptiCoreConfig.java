package dev.opticore;

import net.minecraftforge.common.ForgeConfigSpec;

public final class OptiCoreConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue SHOW_FPS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ZOOM;
    public static final ForgeConfigSpec.BooleanValue SMOOTH_ZOOM;
    public static final ForgeConfigSpec.BooleanValue SHOW_CHUNK_DIAGNOSTICS;
    public static final ForgeConfigSpec.BooleanValue SHOW_FRAME_TIME;
    public static final ForgeConfigSpec.BooleanValue CAPTURE_SCENE_UNIFORMS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_EXPERIMENTAL_WORLD_PASS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CONNECTED_TEXTURES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_DYNAMIC_LIGHT;
    public static final ForgeConfigSpec.BooleanValue ENABLE_EXPERIMENTAL_SHADOWS;
    public static final ForgeConfigSpec.IntValue SHADOW_RESOLUTION;
    public static final ForgeConfigSpec.IntValue SHADOW_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue SHADOW_STRENGTH;
    public static final ForgeConfigSpec.BooleanValue SHADOW_ENTITIES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_EXPERIMENTAL_WATER_REFLECTIONS;
    public static final ForgeConfigSpec.IntValue WATER_REFLECTION_QUALITY;
    public static final ForgeConfigSpec.DoubleValue WATER_REFLECTION_STRENGTH;
    public static final ForgeConfigSpec.IntValue DYNAMIC_LIGHT_MAX_SOURCES;
    public static final ForgeConfigSpec.IntValue DYNAMIC_LIGHT_REBUILD_BUDGET;
    public static final ForgeConfigSpec.IntValue DYNAMIC_LIGHT_SCAN_INTERVAL_TICKS;
    public static final ForgeConfigSpec.DoubleValue ZOOM_FACTOR;
    public static final ForgeConfigSpec.DoubleValue WORLD_FOG_STRENGTH;
    public static final ForgeConfigSpec.DoubleValue WORLD_FOG_START;
    public static final ForgeConfigSpec.DoubleValue WORLD_FOG_END;
    public static final ForgeConfigSpec.DoubleValue WORLD_COLOR_WARMTH;
    public static final ForgeConfigSpec.DoubleValue WORLD_EXPOSURE;
    public static final ForgeConfigSpec.DoubleValue WORLD_CONTRAST;
    public static final ForgeConfigSpec.DoubleValue WORLD_SATURATION;
    public static final ForgeConfigSpec.IntValue RENDER_CACHE_BUDGET_MB;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("general");
        SHOW_FPS = builder.comment("Show a small FPS counter on the HUD.")
                .define("showFps", true);
        ENABLE_ZOOM = builder.comment("Enable hold-to-zoom.")
                .define("enableZoom", true);
        SMOOTH_ZOOM = builder.comment("Smoothly animate zoom in and out.")
                .define("smoothZoom", true);
        SHOW_CHUNK_DIAGNOSTICS = builder.comment("Show read-only chunk renderer queue diagnostics on the HUD.")
                .define("showChunkDiagnostics", false);
        SHOW_FRAME_TIME = builder.comment("Show rolling frame time and estimated 1% low FPS on the HUD.")
                .define("showFrameTime", false);
        CAPTURE_SCENE_UNIFORMS = builder.comment("Capture read-only scene matrices and camera/time data at AFTER_LEVEL for shader integration diagnostics.")
                .define("captureSceneUniforms", false);
        ENABLE_EXPERIMENTAL_WORLD_PASS = builder.comment("Capture vanilla scene color/depth and apply the experimental fullscreen GLSL color pass after the level render. Disable if your graphics setup has rendering issues.")
                .define("experimentalWorldPass", false);
        ENABLE_CONNECTED_TEXTURES = builder.comment("EXPERIMENTAL: apply OptiFine-format connected-texture rules (optifine/ctm/*.properties, method=ctm, matchBlocks) to block models. Not yet verified in a live client, so it is off by default. Takes effect after a resource reload (F3+T).")
                .define("experimentalConnectedTextures", false);
        ENABLE_DYNAMIC_LIGHT = builder.comment("EXPERIMENTAL: enable client-only dynamic light from held/dropped light-emitting blocks, burning entities, and Blazes. Requires the experimental renderer hook; off by default.")
                .define("experimentalDynamicLight", false);
        ENABLE_EXPERIMENTAL_SHADOWS = builder.comment("EXPERIMENTAL: render the sun's directional shadow depth map every frame from all loaded terrain sections. This only produces the depth map; nothing samples it yet, so it does not change the image. Off by default; costs one extra terrain draw per frame.")
                .define("experimentalShadows", false);
        SHADOW_RESOLUTION = builder.comment("Shadow depth map width and height in texels (rounded down to a power of two and reduced if the GPU or the 64 MiB budget cannot hold it).")
                .defineInRange("shadowResolution", 2048, 256, 8192);
        SHADOW_DISTANCE = builder.comment("Half-width in blocks of the area around the camera covered by the shadow map.")
                .defineInRange("shadowDistance", 96, 16, 512);
        SHADOW_STRENGTH = builder.comment("How dark sun shadows are drawn by the experimental world pass (0 hides them). Shadows are only visible when both experimentalShadows and experimentalWorldPass are enabled.")
                .defineInRange("shadowStrength", 0.5D, 0.0D, 1.0D);
        SHADOW_ENTITIES = builder.comment("EXPERIMENTAL: let entities and block entities (chests, signs, beds, banners, heads) cast shadows. They are approximated by their bounding boxes, so a mob casts a box. Up to 256 entities and 128 block entities, nearest first. Off by default.")
                .define("shadowEntities", false);
        ENABLE_EXPERIMENTAL_WATER_REFLECTIONS = builder.comment("EXPERIMENTAL: screen-space reflections on water, ice and other horizontal translucent surfaces. Needs experimentalWorldPass, Fast or Fancy graphics (not Fabulous), and costs one extra depth copy per frame plus a ray march on those pixels. Reflects only what is on screen; everything else falls back to the sky colour.")
                .define("experimentalWaterReflections", false);
        WATER_REFLECTION_QUALITY = builder.comment("Reflection ray march quality: 1 = low (16 steps), 2 = medium (32), 3 = high (48).")
                .defineInRange("waterReflectionQuality", 2, 1, 3);
        WATER_REFLECTION_STRENGTH = builder.comment("How strongly water reflects (0 hides reflections). The Fresnel term still makes water reflect more at grazing angles.")
                .defineInRange("waterReflectionStrength", 0.7D, 0.0D, 1.0D);
        DYNAMIC_LIGHT_MAX_SOURCES = builder.comment("Maximum tracked dynamic-light sources.")
                .defineInRange("dynamicLightMaxSources", 64, 1, 256);
        DYNAMIC_LIGHT_REBUILD_BUDGET = builder.comment("Maximum chunk sections invalidated for dynamic light per client tick.")
                .defineInRange("dynamicLightRebuildBudget", 4, 1, 32);
        DYNAMIC_LIGHT_SCAN_INTERVAL_TICKS = builder.comment("Client ticks between dynamic-light source scans.")
                .defineInRange("dynamicLightScanIntervalTicks", 2, 1, 20);
        RENDER_CACHE_BUDGET_MB = builder.comment("CPU-side render artifact cache budget in MiB.")
                .defineInRange("renderCacheBudgetMb", 32, 8, 512);
        ZOOM_FACTOR = builder.comment("Zoom multiplier. Lower values zoom in further.")
                .defineInRange("zoomFactor", 0.20D, 0.05D, 0.75D);
        WORLD_FOG_STRENGTH = builder.comment("Experimental depth-based atmospheric haze strength. Set to 0 to disable.")
                .defineInRange("worldFogStrength", 0.22D, 0.0D, 1.0D);
        WORLD_FOG_START = builder.comment("View-space distance where atmospheric haze begins.")
                .defineInRange("worldFogStart", 48.0D, 1.0D, 2048.0D);
        WORLD_FOG_END = builder.comment("View-space distance where atmospheric haze reaches full strength. Must be greater than worldFogStart.")
                .defineInRange("worldFogEnd", 192.0D, 2.0D, 4096.0D);
        WORLD_COLOR_WARMTH = builder.comment("Experimental world color warmth. Set to 0 for neutral colors.")
                .defineInRange("worldColorWarmth", 0.12D, 0.0D, 0.25D);
        WORLD_EXPOSURE = builder.comment("Experimental fullscreen world exposure multiplier.")
                .defineInRange("worldExposure", 1.0D, 0.5D, 1.5D);
        WORLD_CONTRAST = builder.comment("Experimental fullscreen world contrast multiplier.")
                .defineInRange("worldContrast", 1.0D, 0.5D, 1.5D);
        WORLD_SATURATION = builder.comment("Experimental fullscreen world saturation multiplier.")
                .defineInRange("worldSaturation", 1.0D, 0.0D, 2.0D);
        builder.pop();
        SPEC = builder.build();
    }

    private OptiCoreConfig() {}
}
