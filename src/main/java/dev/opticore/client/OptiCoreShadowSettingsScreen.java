package dev.opticore.client;

import dev.opticore.OptiCoreConfig;
import dev.opticore.client.shader.ShadowRuntime;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Controls for the experimental sun shadows. Everything here is off or conservative by default. */
public final class OptiCoreShadowSettingsScreen extends Screen {
    private static final int[] RESOLUTIONS = {512, 1024, 2048, 4096};
    private static final int[] DISTANCES = {32, 64, 96, 128, 192, 256};
    private static final double[] STRENGTHS = {0.25D, 0.50D, 0.75D, 1.00D};

    private final Screen parent;

    public OptiCoreShadowSettingsScreen(Screen parent) {
        super(Component.translatable("screen.opticore.shadows.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int center = width / 2;
        int y = 60;
        addRenderableWidget(Button.builder(enableText(), button -> {
            OptiCoreConfig.ENABLE_EXPERIMENTAL_SHADOWS.set(!OptiCoreConfig.ENABLE_EXPERIMENTAL_SHADOWS.get());
            button.setMessage(enableText());
        }).bounds(center - 150, y, 300, 22).build());

        addRenderableWidget(Button.builder(resolutionText(), button -> {
            OptiCoreConfig.SHADOW_RESOLUTION.set(nextInt(RESOLUTIONS, OptiCoreConfig.SHADOW_RESOLUTION.get()));
            button.setMessage(resolutionText());
        }).bounds(center - 150, y + 28, 300, 22).build());

        addRenderableWidget(Button.builder(distanceText(), button -> {
            OptiCoreConfig.SHADOW_DISTANCE.set(nextInt(DISTANCES, OptiCoreConfig.SHADOW_DISTANCE.get()));
            button.setMessage(distanceText());
        }).bounds(center - 150, y + 56, 300, 22).build());

        addRenderableWidget(Button.builder(strengthText(), button -> {
            OptiCoreConfig.SHADOW_STRENGTH.set(nextDouble(STRENGTHS, OptiCoreConfig.SHADOW_STRENGTH.get()));
            button.setMessage(strengthText());
        }).bounds(center - 150, y + 84, 300, 22).build());

        addRenderableWidget(Button.builder(entitiesText(), button -> {
            OptiCoreConfig.SHADOW_ENTITIES.set(!OptiCoreConfig.SHADOW_ENTITIES.get());
            button.setMessage(entitiesText());
        }).bounds(center - 150, y + 112, 300, 22).build());

        addRenderableWidget(Button.builder(Component.translatable("screen.opticore.done"),
                button -> onClose()).bounds(center - 60, height - 32, 120, 20).build());
    }

    private static int nextInt(int[] levels, int current) {
        for (int i = 0; i < levels.length; i++) {
            if (levels[i] == current) return levels[(i + 1) % levels.length];
        }
        return levels[0];
    }

    private static double nextDouble(double[] levels, double current) {
        for (int i = 0; i < levels.length; i++) {
            if (Math.abs(levels[i] - current) < 0.001D) return levels[(i + 1) % levels.length];
        }
        return levels[0];
    }

    private static Component enableText() {
        return Component.translatable("screen.opticore.shadows.enable", Component.translatable(
                OptiCoreConfig.ENABLE_EXPERIMENTAL_SHADOWS.get() ? "screen.opticore.on" : "screen.opticore.off"));
    }

    private static Component entitiesText() {
        return Component.translatable("screen.opticore.shadows.entities", Component.translatable(
                OptiCoreConfig.SHADOW_ENTITIES.get() ? "screen.opticore.on" : "screen.opticore.off"));
    }

    private static Component resolutionText() {
        return Component.translatable("screen.opticore.shadows.resolution", OptiCoreConfig.SHADOW_RESOLUTION.get());
    }

    private static Component distanceText() {
        return Component.translatable("screen.opticore.shadows.distance", OptiCoreConfig.SHADOW_DISTANCE.get());
    }

    private static Component strengthText() {
        return Component.translatable("screen.opticore.shadows.strength",
                String.format(Locale.ROOT, "%.2f", OptiCoreConfig.SHADOW_STRENGTH.get()));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        int center = width / 2;
        graphics.drawCenteredString(font, title, center, 20, 0xFFFFFF);
        graphics.drawCenteredString(font, Component.translatable("screen.opticore.shadows.performance_hint"),
                center, 38, 0xFFC857);
        super.render(graphics, mouseX, mouseY, partialTick);

        int textY = 60 + 112 + 32;
        if (OptiCoreConfig.ENABLE_EXPERIMENTAL_SHADOWS.get() && !OptiCoreConfig.ENABLE_EXPERIMENTAL_WORLD_PASS.get()) {
            graphics.drawCenteredString(font, Component.translatable("screen.opticore.shadows.needs_world_pass"),
                    center, textY, 0xFF7777);
            textY += 12;
        }
        ShadowRuntime.Status status = ShadowRuntime.status();
        Component statusText = status.rendered()
                ? Component.translatable("screen.opticore.shadows.status_active", status.sectionsDrawn(),
                        String.format(Locale.ROOT, "%.1f", status.cpuMillis()))
                        .append(Component.translatable("screen.opticore.shadows.status_boxes", status.casterBoxes()))
                : Component.translatable("screen.opticore.shadows.status_inactive");
        graphics.drawCenteredString(font, statusText, center, textY, status.rendered() ? 0x77DD77 : 0xAAAAAA);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
