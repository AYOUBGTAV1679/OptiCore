package dev.opticore.client;

import dev.opticore.diagnostics.DiagnosticsReport;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Scrollable view of the {@link DiagnosticsReport}. Report lines are computed once when the screen opens. */
public class OptiCoreDiagnosticsScreen extends Screen {
    private record Row(FormattedCharSequence text, int color) {}

    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private int firstVisible;

    public OptiCoreDiagnosticsScreen(Screen parent) {
        super(Component.translatable("screen.opticore.diagnostics.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        rows.clear();
        int wrapWidth = Math.max(120, width - 24);
        for (DiagnosticsReport.Line line : OptiCoreDiagnostics.collect()) {
            int color = switch (line.severity()) {
                case ERROR -> 0xFF6666;
                case WARN -> 0xFFCC55;
                case INFO -> 0xCCCCCC;
            };
            for (FormattedCharSequence part : font.split(Component.literal(line.text()), wrapWidth)) {
                rows.add(new Row(part, color));
            }
        }
        addRenderableWidget(Button.builder(Component.translatable("screen.opticore.back"), b -> minecraft.setScreen(parent))
                .bounds(width / 2 - 50, height - 28, 100, 20).build());
    }

    private int maxRows() {
        return Math.max(1, (height - 60) / 11);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        int maxRows = maxRows();
        firstVisible = Math.max(0, Math.min(firstVisible, Math.max(0, rows.size() - maxRows)));
        int y = 26;
        int end = Math.min(rows.size(), firstVisible + maxRows);
        for (int i = firstVisible; i < end; i++) {
            Row row = rows.get(i);
            graphics.drawString(font, row.text(), 12, y, row.color());
            y += 11;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int maxStart = Math.max(0, rows.size() - maxRows());
        firstVisible = Math.max(0, Math.min(maxStart, firstVisible - (int) Math.signum(delta) * 3));
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
