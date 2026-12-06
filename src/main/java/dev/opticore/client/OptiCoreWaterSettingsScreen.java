package dev.opticore.client;

import dev.opticore.OptiCoreConfig;
import dev.opticore.client.shader.WaterReflectionRuntime;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Controls for the experimental screen-space water reflections. Off by default. */
public final class OptiCoreWaterSettingsScreen extends Screen {
    private static final double[] STRENGTHS = {0.25D, 0.50D, 0.70D, 1.00D};

    private final Screen parent;

    public OptiCoreWaterSettingsScreen(Screen parent) {
        super(Component.translatable("screen.opticore.water.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int center = width / 2;
        int y = 60;
        addRenderableWidget(Button.builder(enableText(), button -> {
            OptiCoreConfig.ENABLE_EXPERIMENTAL_WATER_REFLECTIONS.set(
                    !OptiCoreConfig.ENABLE_EXPERIMENTAL_WATER_REFLECTIONS.get());
            button.setMessage(enableText());
        }).bounds(center - 150, y, 300, 22).build());

        addRenderableWidget(Button.builder(qualityText(), button -> {
            int next = OptiCoreConfig.WATER_REFLECTION_QUALITY.get() % 3 + 1;
            OptiCoreConfig.WATER_REFLECTION_QUALITY.set(next);
            button.setMessage(qualityText());
        }).bounds(center - 150, y + 28, 300, 22).build());

        addRenderableWidget(Button.builder(strengthText(), button -> {
            double current = OptiCoreConfig.WATER_REFLECTION_STRENGTH.get();
            double next = STRENGTHS[0];
            for (int i = 0; i < STRENGTHS.length; i++) {
                if (Math.abs(STRENGTHS[i] - current) < 0.001D) {
                    next = STRENGTHS[(i + 1) % STRENGTHS.length];
                    break;
                }
            }
            OptiCoreConfig.WATER_REFLECTION_STRENGTH.set(next);
            button.setMessage(strengthText());
        }).bounds(center - 150, y + 56, 300, 22).build());

        addRenderableWidget(Button.builder(Component.translatable("screen.opticore.done"),
                button -> onClose()).bounds(center - 60, height - 32, 120, 20).build());
    }

    private static Component enableText() {
        return Component.translatable("screen.opticore.water.enable", Component.translatable(
                OptiCoreConfig.ENABLE_EXPERIMENTAL_WATER_REFLECTIONS.get() ? "screen.opticore.on" : "screen.opticore.off"));
    }

    private static Component qualityText() {
        Component level = switch (Math.max(1, Math.min(3, OptiCoreConfig.WATER_REFLECTION_QUALITY.get()))) {
            case 1 -> Component.translatable("screen.opticore.water.quality.1");
            case 3 -> Component.translatable("screen.opticore.water.quality.3");
            default -> Component.translatable("screen.opticore.water.quality.2");
        };
        return Component.translatable("screen.opticore.water.quality", level);
    }

    private static Component strengthText() {
        return Component.translatable("screen.opticore.water.strength",
                String.format(Locale.ROOT, "%.2f", OptiCoreConfig.WATER_REFLECTION_STRENGTH.get()));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        int center = width / 2;
        graphics.drawCenteredString(font, title, center, 20, 0xFFFFFF);
        graphics.drawCenteredString(font, Component.translatable("screen.opticore.water.info"),
                center, 38, 0xFFC857);
        super.render(graphics, mouseX, mouseY, partialTick);

        int textY = 60 + 56 + 32;
        if (OptiCoreConfig.ENABLE_EXPERIMENTAL_WATER_REFLECTIONS.get() && !OptiCoreConfig.ENABLE_EXPERIMENTAL_WORLD_PASS.get()) {
            graphics.drawCenteredString(font, Component.translatable("screen.opticore.water.needs_world_pass"),
                    center, textY, 0xFF7777);
            textY += 12;
        }
        WaterReflectionRuntime.State state = WaterReflectionRuntime.state();
        Component stateText = switch (state) {
            case DISABLED -> Component.translatable("screen.opticore.water.state.disabled");
            case ACTIVE -> Component.translatable("screen.opticore.water.state.active");
            case FABULOUS -> Component.translatable("screen.opticore.water.state.fabulous");
            case IN_FLUID -> Component.translatable("screen.opticore.water.state.in_fluid");
            case NEEDS_WORLD_PASS -> Component.translatable("screen.opticore.water.state.needs_world_pass");
            case FAILED -> Component.translatable("screen.opticore.water.state.failed");
            case NO_WORLD -> Component.translatable("screen.opticore.water.state.no_world");
        };
        graphics.drawCenteredString(font, Component.translatable("screen.opticore.water.status", stateText),
                center, textY, state == WaterReflectionRuntime.State.ACTIVE ? 0x77DD77 : 0xAAAAAA);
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
