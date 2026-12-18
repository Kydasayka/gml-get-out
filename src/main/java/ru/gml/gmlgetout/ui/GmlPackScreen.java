package ru.gml.gmlgetout.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlgetout.GmlBridge;
import ru.gml.gmlgetout.api.GmlModels;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.pack.LocalPackScanner;
import ru.gml.gmlgetout.pack.ManifestView;
import ru.gml.gmlgetout.pack.PackComparator;
import ru.gml.gmlgetout.ui.widgets.Ui;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.HashVerifier;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.TimeFormat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletionException;

/** Installed mods, manifest files, comparison statuses and optional component toggles. */
public final class GmlPackScreen extends GmlScreen {
    private enum Tab {
        INSTALLED, MANIFEST, COMPARE
    }

    private enum StatusFilter {
        ALL, PROBLEMS, OK
    }

    private enum PolicyFilter {
        ALL, REQUIRED, OPTIONAL
    }

    private enum SortMode {
        NAME, PATH, STATUS, SIZE
    }

    private enum OptionalFilter {
        ALL, ENABLED, DISABLED
    }

    private record DisplayRow(
            PackComparator.Row row,
            LocalPackScanner.LocalFile local,
            String name,
            String detail,
            String right,
            PackComparator.Status status,
            String sourceId,
            String optionalId,
            String projectUrl
    ) {
    }

    private Tab tab = Tab.COMPARE;
    private StatusFilter statusFilter = StatusFilter.ALL;
    private PolicyFilter policyFilter = PolicyFilter.ALL;
    private OptionalFilter optionalFilter = OptionalFilter.ALL;
    private SortMode sortMode = SortMode.NAME;
    private ManifestView view;
    private Set<String> enabledOptional = new LinkedHashSet<>();
    private List<LocalPackScanner.LocalFile> localFiles = List.of();
    private PackComparator.Result comparison;
    private List<DisplayRow> allRows = List.of();
    private PackList list;
    private EditBox search;
    private Button tabInstalled;
    private Button tabManifest;
    private Button tabCompare;
    private Button statusButton;
    private Button profileButton;
    private Button policyButton;
    private Button optionalFilterButton;
    private Button sortButton;
    private Button refreshButton;
    private Button missingButton;
    private Button selectedButton;
    private Button optionalButton;
    private Button folderButton;
    private Button projectButton;
    private Button downloadScreenButton;
    private CancellationToken loadToken = new CancellationToken();
    private ModIconCache icons;
    private String summary = "";
    private boolean loading;

    public GmlPackScreen(Screen parent) {
        super(Component.translatable("gmlgetout.screen.pack"), parent);
    }

    @Override
    protected void init() {
        icons = new ModIconCache(GmlBridgeConfig.ICON_CACHE_SIZE.get());
        int left = 12;
        int width = this.width - 24;
        int tabsWidth = Math.max(90, (width - 8) / 3);
        tabInstalled = Ui.button(Component.translatable("gmlgetout.pack.tab.installed"), left, 26, tabsWidth, 20,
                ignored -> switchTab(Tab.INSTALLED));
        tabManifest = Ui.button(Component.translatable("gmlgetout.pack.tab.manifest"), left + tabsWidth + 4, 26,
                tabsWidth, 20, ignored -> switchTab(Tab.MANIFEST));
        tabCompare = Ui.button(Component.translatable("gmlgetout.pack.tab.compare"), left + 2 * (tabsWidth + 4), 26,
                tabsWidth, 20, ignored -> switchTab(Tab.COMPARE));
        int statusWidth = 116;
        int profileWidth = Math.min(150, Math.max(90, width / 3));
        int statusX = left + width - statusWidth;
        int profileX = statusX - 4 - profileWidth;
        int searchWidth = Math.max(40, profileX - left - 4);
        search = Ui.field(font, left, 50, searchWidth, 20, "", 128);
        search.setResponder(value -> rebuildRows());
        search.setHint(Component.translatable("gmlgetout.pack.search_hint"));
        profileButton = Ui.button(profileLabel(), profileX, 50, profileWidth, 20, ignored -> cycleProfile());
        profileButton.active = !GmlBridgeConfig.baseUrl().isBlank();
        statusButton = Ui.button(statusLabel(), statusX, 50, statusWidth, 20, ignored -> cycleStatus());
        policyButton = Ui.button(policyLabel(), left, 74, 116, 20, ignored -> cyclePolicy());
        optionalFilterButton = Ui.button(optionalFilterLabel(), left + 120, 74, 116, 20,
                ignored -> cycleOptionalFilter());
        sortButton = Ui.button(sortLabel(), left + 240, 74, 116, 20, ignored -> cycleSort());
        addRenderableWidget(tabInstalled);
        addRenderableWidget(tabManifest);
        addRenderableWidget(tabCompare);
        addRenderableWidget(search);
        addRenderableWidget(profileButton);
        addRenderableWidget(statusButton);
        addRenderableWidget(policyButton);
        addRenderableWidget(optionalFilterButton);
        addRenderableWidget(sortButton);

        int listTop = 98;
        int listHeight = Math.max(60, height - listTop - 70);
        list = new PackList(minecraft, this.width, listHeight, listTop, GmlBridgeConfig.COMPACT_MODE.get() ? 22 : 26);
        addRenderableWidget(list);

        int bottom = height - 66;
        int quarter = (width - 12) / 4;
        refreshButton = Ui.button(Component.translatable("gmlgetout.pack.refresh"), left, bottom, quarter, 20,
                ignored -> load(true));
        missingButton = Ui.button(Component.translatable("gmlgetout.pack.install_missing"), left + quarter + 4,
                bottom, quarter, 20, ignored -> installMissing());
        selectedButton = Ui.button(Component.translatable("gmlgetout.pack.download_selected"), left + 2 * (quarter + 4),
                bottom, quarter, 20, ignored -> downloadSelected());
        downloadScreenButton = Ui.button(Component.translatable("gmlgetout.pack.download_pack"),
                left + 3 * (quarter + 4), bottom, quarter, 20, ignored -> openDownloadScreen());
        int bottom2 = height - 42;
        optionalButton = Ui.button(Component.translatable("gmlgetout.pack.toggle_optional"), left, bottom2, quarter, 20,
                ignored -> toggleOptional());
        projectButton = Ui.button(Component.translatable("gmlgetout.pack.copy_project"), left + quarter + 4, bottom2,
                quarter, 20, ignored -> copyProject());
        folderButton = Ui.button(Component.translatable("gmlgetout.pack.open_folder"), left + 2 * (quarter + 4),
                bottom2, quarter, 20, ignored -> openFolder());
        addRenderableWidget(refreshButton);
        addRenderableWidget(missingButton);
        addRenderableWidget(selectedButton);
        addRenderableWidget(downloadScreenButton);
        addRenderableWidget(optionalButton);
        addRenderableWidget(projectButton);
        addRenderableWidget(folderButton);
        addRenderableWidget(Ui.button(Component.translatable("gmlgetout.common.back"), left + 3 * (quarter + 4),
                bottom2, quarter, 20, ignored -> onClose()));
        updateTabButtons();
        if (view == null) {
            load(false);
        } else {
            rebuildRows();
        }
    }

    private void switchTab(Tab value) {
        tab = value;
        updateTabButtons();
        rebuildRows();
    }

    private void updateTabButtons() {
        if (tabInstalled == null) {
            return;
        }
        tabInstalled.active = tab != Tab.INSTALLED;
        tabManifest.active = tab != Tab.MANIFEST;
        tabCompare.active = tab != Tab.COMPARE;
        missingButton.active = tab == Tab.COMPARE || tab == Tab.MANIFEST;
        selectedButton.active = tab == Tab.MANIFEST || tab == Tab.COMPARE;
    }

    private Component statusLabel() {
        return Component.translatable("gmlgetout.pack.filter.status",
                Component.translatable("gmlgetout.pack.filter." + statusFilter.name().toLowerCase(Locale.ROOT)));
    }

    private Component policyLabel() {
        return Component.translatable("gmlgetout.pack.filter.policy",
                Component.translatable("gmlgetout.pack.filter." + policyFilter.name().toLowerCase(Locale.ROOT)));
    }

    private Component sortLabel() {
        return Component.translatable("gmlgetout.pack.sort",
                Component.translatable("gmlgetout.pack.sort." + sortMode.name().toLowerCase(Locale.ROOT)));
    }

    private Component optionalFilterLabel() {
        return Component.translatable("gmlgetout.pack.filter.optional_state",
                Component.translatable("gmlgetout.pack.filter.optional_state."
                        + optionalFilter.name().toLowerCase(Locale.ROOT)));
    }

    private void cycleOptionalFilter() {
        optionalFilter = OptionalFilter.values()[(optionalFilter.ordinal() + 1) % OptionalFilter.values().length];
        optionalFilterButton.setMessage(optionalFilterLabel());
        rebuildRows();
    }

    private void cycleStatus() {
        statusFilter = StatusFilter.values()[(statusFilter.ordinal() + 1) % StatusFilter.values().length];
        statusButton.setMessage(statusLabel());
        rebuildRows();
    }

    private void cyclePolicy() {
        policyFilter = PolicyFilter.values()[(policyFilter.ordinal() + 1) % PolicyFilter.values().length];
        policyButton.setMessage(policyLabel());
        rebuildRows();
    }

    private void cycleSort() {
        sortMode = SortMode.values()[(sortMode.ordinal() + 1) % SortMode.values().length];
        sortButton.setMessage(sortLabel());
        rebuildRows();
    }

    private Component profileLabel() {
        String slug = GmlBridgeConfig.GAME_SESSION_PROFILE.get();
        if ((slug == null || slug.isBlank()) && view != null && view.slug() != null && !view.slug().isBlank()) {
            slug = view.slug();
        }
        if (slug == null || slug.isBlank()) {
            List<GmlModels.ProfileEntry> profiles = GmlBridge.get().manifests().profileCache();
            for (GmlModels.ProfileEntry profile : profiles) {
                if (profile != null && profile.enabled && profile.profileSlug != null) {
                    slug = profile.profileSlug;
                    break;
                }
            }
            if ((slug == null || slug.isBlank()) && !profiles.isEmpty() && profiles.get(0) != null) {
                slug = profiles.get(0).profileSlug;
            }
        }
        return slug == null || slug.isBlank()
                ? Component.translatable("gmlgetout.pack.profile_none")
                : Component.translatable("gmlgetout.pack.profile", slug);
    }

    private void updateProfileButton() {
        if (profileButton != null) {
            profileButton.setMessage(profileLabel());
            profileButton.active = !GmlBridgeConfig.baseUrl().isBlank();
        }
    }

    private void cycleProfile() {
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.pack.no_preset").getString(), Ui.COLOR_WARN);
            return;
        }
        if (loading) {
            return;
        }
        List<GmlModels.ProfileEntry> profiles = GmlBridge.get().manifests().profileCache();
        if (profiles.isEmpty()) {
            load(true);
            return;
        }
        String currentSlug = view != null && view.slug() != null && !view.slug().isBlank()
                ? view.slug() : GmlBridgeConfig.GAME_SESSION_PROFILE.get();
        int current = -1;
        for (int i = 0; i < profiles.size(); i++) {
            GmlModels.ProfileEntry profile = profiles.get(i);
            if (profile != null && profile.profileSlug != null && profile.profileSlug.equalsIgnoreCase(currentSlug)) {
                current = i;
                break;
            }
        }
        int next = current < 0 ? 0 : (current + 1) % profiles.size();
        GmlModels.ProfileEntry selected = profiles.get(next);
        if (selected == null || selected.profileSlug == null || selected.profileSlug.isBlank()) {
            return;
        }
        GmlBridgeConfig.GAME_SESSION_PROFILE.set(selected.profileSlug);
        GmlBridgeConfig.SPEC.save();
        updateProfileButton();
        load(false);
    }

    private void load(boolean force) {
        if (GmlBridgeConfig.baseUrl().isBlank()) {
            setStatus(Component.translatable("gmlgetout.pack.no_preset").getString(), Ui.COLOR_WARN);
            return;
        }
        if (loading) {
            return;
        }
        loading = true;
        loadToken.cancel();
        loadToken = new CancellationToken();
        setStatus(Component.translatable("gmlgetout.pack.loading").getString(), Ui.COLOR_ACCENT);
        refreshButton.active = false;
        CancellationToken token = loadToken;
        GmlBridge.get().manifests().resolveView(force, token).thenCompose(loaded -> {
            view = loaded;
            GmlBridge.get().catalog().index(loaded);
            GmlBridge.get().session().setView(loaded);
            enabledOptional = GmlBridge.get().selections().enabled(loaded);
            String algorithm = loaded.hashAlgorithm();
            if (algorithm == null || algorithm.isBlank()) {
                algorithm = GmlBridgeConfig.hashAlgorithm();
            }
            return GmlBridge.get().scanner().scan(GmlBridge.get().gameDir(), true, token,
                            HashVerifier.forAlgorithm(algorithm))
                    .thenApply(files -> {
                        localFiles = files;
                        comparison = PackComparator.compare(loaded, files, enabledOptional, true, true,
                                (file, component) -> GmlBridge.get().catalog().lookup(file, component));
                        return comparison;
                    });
        }).whenComplete((result, error) -> client(() -> {
            loading = false;
            refreshButton.active = true;
            updateProfileButton();
            if (error != null) {
                setStatus(errorText(error), true);
                return;
            }
            summary = Component.translatable("gmlgetout.pack.summary",
                    result.summary().ok(), result.summary().missing(), result.summary().mismatch(),
                    result.summary().extras(), result.summary().optionalDisabled()).getString();
            setStatus(summary, result.summary().totalProblems() == 0 ? Ui.COLOR_OK : Ui.COLOR_WARN);
            rebuildRows();
        }));
    }

    private void rebuildRows() {
        if (view == null) {
            return;
        }
        List<DisplayRow> rows = new ArrayList<>();
        String needle = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        if (tab == Tab.INSTALLED) {
            for (LocalPackScanner.LocalFile file : localFiles) {
                String name = file.info() != null && !file.info().name().isBlank()
                        ? file.info().name() : ru.gml.gmlgetout.pack.ModMetadataReader.fallbackName(file.absolutePath());
                String detail = (file.info() == null || file.info().version().isBlank() ? "?" : file.info().version())
                        + " | " + IO.formatBytes(file.size()) + " | " + file.relativePath();
                DisplayRow row = new DisplayRow(null, file, name, detail, file.disabled()
                        ? Component.translatable("gmlgetout.pack.state.disabled").getString()
                        : Component.translatable("gmlgetout.pack.state.local").getString(),
                        statusOfLocal(file), null, null, "");
                if (matches(row, needle)) {
                    rows.add(row);
                }
            }
        } else {
            PackComparator.Result source = comparison;
            List<PackComparator.Row> sourceRows = source == null ? List.of() : source.rows();
            for (PackComparator.Row row : sourceRows) {
                if (tab == Tab.MANIFEST && row.file() == null) {
                    continue;
                }
                String name = row.name();
                String detail = row.path() + (row.file() == null ? "" : " | " + IO.formatBytes(row.file().size)
                        + " | " + (row.file().policy == null ? "" : row.file().policy)
                        + (row.file().optionalId == null ? "" : " | " + row.file().optionalId)
                        + (row.file().sourceId == null ? "" : " | " + row.file().sourceId)
                        + (row.file().hash == null ? "" : " | " + trimHash(row.file().hash)));
                String optional = row.file() == null ? null : row.file().optionalId;
                DisplayRow display = new DisplayRow(row, row.local(), name, detail, row.status().name(),
                        row.status(), row.file() == null ? null : row.file().sourceId, optional, row.projectUrl());
                if (matchesFilter(row) && matches(display, needle)) {
                    rows.add(display);
                }
            }
        }
        rows.sort(comparator());
        allRows = List.copyOf(rows);
        if (list != null) {
            list.setRows(allRows);
        }
    }

    private boolean matches(DisplayRow row, String needle) {
        return needle.isEmpty() || row.name().toLowerCase(Locale.ROOT).contains(needle)
                || row.detail().toLowerCase(Locale.ROOT).contains(needle);
    }

    private boolean matchesFilter(PackComparator.Row row) {
        if (policyFilter != PolicyFilter.ALL) {
            String policy = row.file() == null ? "" : String.valueOf(row.file().policy).toLowerCase(Locale.ROOT);
            if (policyFilter == PolicyFilter.REQUIRED && !policy.equals("required")) {
                return false;
            }
            if (policyFilter == PolicyFilter.OPTIONAL && !policy.equals("optional")) {
                return false;
            }
        }
        if (optionalFilter != OptionalFilter.ALL) {
            boolean isOptional = row.file() != null && row.file().optionalId != null;
            if (!isOptional) {
                return false;
            }
            boolean enabled = row.file().optionalId != null && enabledOptional.contains(row.file().optionalId);
            if (optionalFilter == OptionalFilter.ENABLED && !enabled) {
                return false;
            }
            if (optionalFilter == OptionalFilter.DISABLED && enabled) {
                return false;
            }
        }
        return switch (statusFilter) {
            case ALL -> true;
            case OK -> row.status() == PackComparator.Status.OK;
            case PROBLEMS -> row.status() != PackComparator.Status.OK && row.status() != PackComparator.Status.PLATFORM_OTHER;
        };
    }

    private Comparator<DisplayRow> comparator() {
        Comparator<DisplayRow> comparator = switch (sortMode) {
            case PATH -> Comparator.comparing(row -> row.row() == null ? row.local().relativePath() : row.row().path(),
                    String.CASE_INSENSITIVE_ORDER);
            case STATUS -> Comparator.comparing(row -> row.status().ordinal());
            case SIZE -> Comparator.comparingLong(row -> row.row() == null ? row.local().size()
                    : row.row().file() == null ? 0 : row.row().file().size);
            default -> Comparator.comparing(DisplayRow::name, String.CASE_INSENSITIVE_ORDER);
        };
        return comparator.thenComparing(DisplayRow::detail, String.CASE_INSENSITIVE_ORDER);
    }

    private static PackComparator.Status statusOfLocal(LocalPackScanner.LocalFile file) {
        return file.disabled() ? PackComparator.Status.OPTIONAL_DISABLED : PackComparator.Status.OK;
    }

    private PackComparator.Row selectedComparison() {
        if (list == null) {
            return null;
        }
        PackList.Entry entry = list.getSelected();
        return entry == null || entry.row == null ? null : entry.row.row();
    }

    private DisplayRow selectedDisplay() {
        if (list == null) {
            return null;
        }
        PackList.Entry entry = list.getSelected();
        return entry == null ? null : entry.row;
    }

    private void installMissing() {
        if (comparison == null) {
            setStatus(Component.translatable("gmlgetout.pack.no_manifest").getString(), true);
            return;
        }
        List<PackComparator.Row> rows = comparison.rows().stream()
                .filter(row -> row.status() == PackComparator.Status.MISSING
                        || row.status() == PackComparator.Status.MISSING_OPTIONAL
                        || row.status() == PackComparator.Status.HASH_MISMATCH)
                .toList();
        if (rows.isEmpty()) {
            setStatus(Component.translatable("gmlgetout.pack.nothing_missing").getString(), false);
            return;
        }
        Component message = Component.translatable("gmlgetout.pack.confirm_install", rows.size());
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            minecraft.setScreen(this);
            if (!confirmed) {
                return;
            }
            setStatus(Component.translatable("gmlgetout.pack.installing").getString(), Ui.COLOR_ACCENT);
            GmlBridge.get().installer().installMissing(view, GmlBridge.get().gameDir(), rows, CancellationToken.none())
                    .whenComplete((result, error) -> client(() -> {
                        if (error != null) {
                            setStatus(errorText(error), true);
                        } else if (result.success()) {
                            setStatus(Component.translatable("gmlgetout.pack.installed_restart",
                                    result.installed()).getString(), Ui.COLOR_WARN);
                            load(true);
                        } else {
                            setStatus(Component.translatable("gmlgetout.pack.install_errors",
                                    result.errors().size()).getString(), true);
                        }
                    }));
        }, Component.translatable("gmlgetout.screen.pack"), message,
                Component.translatable("gmlgetout.common.yes"), Component.translatable("gmlgetout.common.no")));
    }

    private void downloadSelected() {
        DisplayRow selected = selectedDisplay();
        if (selected == null || selected.row() == null || selected.row().file() == null) {
            setStatus(Component.translatable("gmlgetout.pack.select_file").getString(), true);
            return;
        }
        minecraft.setScreen(new GmlDownloadScreen(this, view, Set.of(selected.row().file().path)));
    }

    private void openDownloadScreen() {
        if (view == null) {
            setStatus(Component.translatable("gmlgetout.pack.no_manifest").getString(), true);
            return;
        }
        minecraft.setScreen(new GmlDownloadScreen(this, view, Set.of()));
    }

    private void toggleOptional() {
        PackComparator.Row selected = selectedComparison();
        if (selected == null || selected.file() == null || selected.file().optionalId == null) {
            setStatus(Component.translatable("gmlgetout.pack.select_optional").getString(), true);
            return;
        }
        String id = selected.file().optionalId;
        boolean enable = !enabledOptional.contains(id);
        var result = GmlBridge.get().selections().setEnabled(view, enabledOptional, id, enable, false);
        if (!result.success()) {
            setStatus(String.join("; ", result.warnings()), true);
            return;
        }
        enabledOptional = result.enabled();
        setStatus(Component.translatable("gmlgetout.pack.optional_changed", String.join("; ", result.warnings()))
                .getString(), Ui.COLOR_WARN);
        load(false);
    }

    private void copyProject() {
        DisplayRow selected = selectedDisplay();
        if (selected == null) {
            return;
        }
        String url = selected.projectUrl();
        if (url == null || url.isBlank()) {
            setStatus(Component.translatable("gmlgetout.pack.no_project").getString(), true);
            return;
        }
        Ui.copy(url);
        setStatus(Component.translatable("gmlgetout.common.copied").getString(), false);
    }

    private void openFolder() {
        Path folder = tab == Tab.INSTALLED ? GmlBridge.get().gameDir().resolve("mods") : GmlBridge.get().downloadRoot();
        try {
            java.nio.file.Files.createDirectories(folder);
        } catch (Exception ignored) {
        }
        Ui.openFolder(folder);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (summary.isBlank() && view == null) {
            graphics.drawCenteredString(font, Component.translatable("gmlgetout.pack.load_hint"), width / 2, height / 2,
                    Ui.COLOR_MUTED);
        }
    }

    @Override
    public void removed() {
        loadToken.cancel();
        super.removed();
    }

    private static String errorText(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof java.util.concurrent.ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current instanceof ru.gml.gmlgetout.api.GmlApiException api ? api.userMessage()
                : current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private final class PackList extends ObjectSelectionList<PackList.Entry> {
        PackList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        void setRows(List<DisplayRow> rows) {
            clearEntries();
            int index = 0;
            for (DisplayRow row : rows) {
                addEntry(new Entry(row, index++));
            }
            setScrollAmount(0);
        }

        @Override
        public int getRowWidth() {
            return Math.max(120, width - 40);
        }

        final class Entry extends ObjectSelectionList.Entry<Entry> {
            final DisplayRow row;
            final int index;

            Entry(DisplayRow row, int index) {
                this.row = row;
                this.index = index;
            }

            @Override
            public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
                               int mouseX, int mouseY, boolean hovered, float partialTick) {
                int color = switch (row.status()) {
                    case OK -> Ui.COLOR_OK;
                    case MISSING, MISSING_OPTIONAL -> Ui.COLOR_ERROR;
                    case HASH_MISMATCH -> Ui.COLOR_WARN;
                    case EXTRA, OPTIONAL_DISABLED, PLATFORM_OTHER -> Ui.COLOR_MUTED;
                };
                int iconX = left + 2;
                int textX = left + 22;
                if (row.sourceId() != null) {
                    var icon = icons.get(row.sourceId(), view);
                    if (icon != null) {
                        graphics.blit(icon, iconX, top + 4, 0, 0, 16, 16, 16, 16);
                    } else {
                        graphics.fill(iconX, top + 4, iconX + 16, top + 20, 0x33000000);
                    }
                }
                graphics.drawString(font, trim(row.name(), Math.max(20, width - 150)), textX, top + 2, 0xFFFFFF, false);
                graphics.drawString(font, trim(row.detail(), Math.max(20, width - 20)), textX, top + 13,
                        Ui.COLOR_MUTED, false);
                String right = row.right();
                graphics.drawString(font, right, left + width - font.width(right) - 2, top + 2, color, false);
                if (hovered && row.row() != null && row.row().description() != null
                        && !row.row().description().isBlank()) {
                    graphics.renderTooltip(font, Component.literal(row.row().description()), mouseX, mouseY);
                }
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                if (button == 0 && isMouseOver(mouseX, mouseY)) {
                    setSelected(this);
                    return true;
                }
                return false;
            }

            @Override
            public Component getNarration() {
                return Component.literal(row.name() + " " + row.right());
            }
        }
    }

    private String trim(String value, int width) {
        if (value == null) {
            return "";
        }
        if (font.width(value) <= width) {
            return value;
        }
        String ellipsis = "...";
        int allowed = width - font.width(ellipsis);
        StringBuilder result = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (font.width(result.toString() + c) > allowed) {
                break;
            }
            result.append(c);
        }
        return result + ellipsis;
    }

    private static String trimHash(String hash) {
        return hash.length() > 12 ? hash.substring(0, 12) + "..." : hash;
    }
}
