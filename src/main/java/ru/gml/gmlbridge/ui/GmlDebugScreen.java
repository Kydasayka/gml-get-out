package ru.gml.gmlbridge.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlbridge.GmlBridge;
import ru.gml.gmlbridge.api.RequestLog;
import ru.gml.gmlbridge.ui.widgets.Ui;

import java.util.List;

/** Redacted in-memory HTTP request log with copy-to-cURL, retry and clear. */
public final class GmlDebugScreen extends GmlScreen {
    private DebugList list;

    public GmlDebugScreen(Screen parent) {
        super(Component.translatable("gmlbridge.screen.debug"), parent);
    }

    @Override
    protected void init() {
        int listTop = 28;
        int listHeight = Math.max(80, height - 78);
        list = new DebugList(minecraft, width, listHeight, listTop, 30);
        addRenderableWidget(list);
        list.reload(GmlBridge.get().requestLog().entries());
        addRenderableWidget(Ui.button(Component.translatable("gmlbridge.debug.copy_curl"), 8, height - 40, 110, 20,
                ignored -> copyCurl()));
        addRenderableWidget(Ui.button(Component.translatable("gmlbridge.debug.retry"), 122, height - 40, 100, 20,
                ignored -> retry()));
        addRenderableWidget(Ui.button(Component.translatable("gmlbridge.debug.clear"), 226, height - 40, 90, 20,
                ignored -> {
                    GmlBridge.get().requestLog().clear();
                    if (list != null) {
                        list.reload(List.of());
                    }
                    setStatus(Component.translatable("gmlbridge.debug.cleared").getString(), false);
                }));
        addRenderableWidget(Ui.button(Component.translatable("gmlbridge.common.back"), width - 116, height - 40, 108,
                20, ignored -> onClose()));
        setStatus(Component.translatable("gmlbridge.debug.redacted_note").getString(), Ui.COLOR_MUTED);
    }

    private RequestLog.Entry selected() {
        if (list == null) {
            return null;
        }
        DebugList.Entry entry = list.getSelected();
        return entry == null ? null : entry.value;
    }

    private void copyCurl() {
        RequestLog.Entry entry = selected();
        if (entry == null) {
            setStatus(Component.translatable("gmlbridge.debug.select_entry").getString(), true);
            return;
        }
        Ui.copy(entry.curl());
        setStatus(Component.translatable("gmlbridge.common.copied").getString(), false);
    }

    private void retry() {
        RequestLog.Entry entry = selected();
        if (entry == null || entry.originalRequest == null) {
            setStatus(Component.translatable("gmlbridge.debug.select_entry").getString(), true);
            return;
        }
        setStatus(Component.translatable("gmlbridge.debug.retrying").getString(), Ui.COLOR_ACCENT);
        GmlBridge.get().http().send(entry.originalRequest).whenComplete((response, error) -> client(() -> {
            if (error != null) {
                setStatus(error.getClass().getSimpleName(), true);
            } else {
                setStatus(Component.translatable("gmlbridge.debug.retry_status", response.status()).getString(),
                        response.status() < 400);
            }
            if (list != null) {
                list.reload(GmlBridge.get().requestLog().entries());
            }
        }));
    }

    private final class DebugList extends ObjectSelectionList<DebugList.Entry> {
        DebugList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        void reload(List<RequestLog.Entry> entries) {
            clearEntries();
            for (RequestLog.Entry entry : entries) {
                addEntry(new Entry(entry));
            }
            setScrollAmount(0);
        }

        @Override
        public int getRowWidth() {
            return Math.max(240, width - 40);
        }

        final class Entry extends ObjectSelectionList.Entry<Entry> {
            final RequestLog.Entry value;

            Entry(RequestLog.Entry value) {
                this.value = value;
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                               int mouseX, int mouseY, boolean hovered, float partialTick) {
                int color = value.status >= 400 ? Ui.COLOR_ERROR : value.status > 0 ? Ui.COLOR_OK : Ui.COLOR_WARN;
                String line1 = value.method + " " + value.url + "  [" + (value.status > 0 ? value.status : "ERR")
                        + "] " + value.durationMs + "ms " + value.bytes + "B";
                graphics.drawString(font, trim(line1, width - 12), left + 4, top + 2, 0xFFFFFF, false);
                String line2 = value.error != null ? value.error
                        : (value.responsePreview != null && !value.responsePreview.isBlank()
                        ? value.responsePreview : value.requestHeaders.toString());
                graphics.drawString(font, trim(line2, width - 12), left + 4, top + 14, color, false);
            }

            @Override
            public Component getNarration() {
                return Component.literal(value.method + " " + value.url);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                if (button == 0 && isMouseOver(mouseX, mouseY)) {
                    setSelected(this);
                    return true;
                }
                return false;
            }
        }
    }

    private String trim(String value, int maxWidth) {
        if (value == null) {
            return "";
        }
        if (font.width(value) <= maxWidth) {
            return value;
        }
        StringBuilder result = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (font.width(result.toString() + c) > maxWidth - font.width("...")) {
                break;
            }
            result.append(c);
        }
        return result + "...";
    }
}
