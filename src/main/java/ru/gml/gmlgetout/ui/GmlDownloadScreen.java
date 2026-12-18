package ru.gml.gmlgetout.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.gml.gmlgetout.GmlBridge;
import ru.gml.gmlgetout.config.GmlBridgeConfig;
import ru.gml.gmlgetout.pack.DownloadMode;
import ru.gml.gmlgetout.pack.DownloadProgress;
import ru.gml.gmlgetout.pack.DownloadRequest;
import ru.gml.gmlgetout.pack.DownloadResult;
import ru.gml.gmlgetout.pack.ManifestView;
import ru.gml.gmlgetout.ui.widgets.Ui;
import ru.gml.gmlgetout.util.CancellationToken;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Platform;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletionException;

/** Server pack download configuration and progress. All writes are delegated to PackDownloadService. */
public final class GmlDownloadScreen extends GmlScreen {
    private ManifestView view;
    private final Set<String> selectedPaths;
    private DownloadMode mode;
    private Platform platform;
    private EditBox targetField;
    private EditBox concurrencyField;
    private EditBox maxSizeField;
    private EditBox includeField;
    private EditBox excludeField;
    private Button modeButton;
    private Button platformButton;
    private Button zipModeButton;
    private Button startButton;
    private Button cancelButton;
    private Checkbox optionalCheckbox;
    private Checkbox depsCheckbox;
    private Checkbox stripCheckbox;
    private Checkbox verifyCheckbox;
    private Checkbox resumeCheckbox;
    private Checkbox zipCheckbox;
    private Checkbox keepZipCheckbox;
    private Checkbox deleteStagingCheckbox;
    private Checkbox openFolderCheckbox;
    private final java.util.List<net.minecraft.client.gui.components.AbstractWidget> formWidgets = new java.util.ArrayList<>();
    private DownloadProgress progress;
    private DownloadResult result;
    private CancellationToken token = new CancellationToken();
    private boolean running;

    public GmlDownloadScreen(Screen parent, ManifestView view, Set<String> selectedPaths) {
        super(Component.translatable("gmlgetout.screen.download"), parent);
        this.view = view;
        this.selectedPaths = selectedPaths == null ? Set.of() : new LinkedHashSet<>(selectedPaths);
        this.mode = DownloadMode.parse(GmlBridgeConfig.downloadMode());
        this.platform = GmlBridgeConfig.downloadPlatform();
    }

    @Override
    protected void init() {
        int left = 12;
        int width = this.width - 24;
        formWidgets.clear();
        targetField = Ui.field(font, left, 38, width, 20, defaultTarget(), 512);
        modeButton = Ui.button(modeLabel(), left, 60, (width - 4) / 2, 20, ignored -> cycleMode());
        platformButton = Ui.button(platformLabel(), left + (width - 4) / 2 + 4, 60, (width - 4) / 2, 20,
                ignored -> cyclePlatform());
        int col = (width - 8) / 3;
        optionalCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.include_optional"), font, left, 84,
                GmlBridgeConfig.INCLUDE_OPTIONAL.get(), (box, value) -> {
                });
        depsCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.include_deps"), font,
                left + col + 4, 84, GmlBridgeConfig.INCLUDE_OPTIONAL_DEPENDENCIES.get(), (box, value) -> {
                });
        stripCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.strip_prefix"), font,
                left + 2 * (col + 4), 84, GmlBridgeConfig.STRIP_PROFILE_PREFIX.get(), (box, value) -> {
                });
        verifyCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.verify"), font, left, 102,
                GmlBridgeConfig.VERIFY_HASHES.get(), (box, value) -> {
                });
        resumeCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.resume"), font, left + col + 4, 102,
                GmlBridgeConfig.RESUME_DOWNLOADS.get(), (box, value) -> {
                });
        zipCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.zip"), font, left + 2 * (col + 4), 102,
                GmlBridgeConfig.ZIP_ENABLED.get(), (box, value) -> {
                });
        keepZipCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.keep_zip"), font, left, 120,
                GmlBridgeConfig.KEEP_ZIP.get(), (box, value) -> {
                });
        deleteStagingCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.delete_staging"), font,
                left + col + 4, 120, GmlBridgeConfig.DELETE_STAGING_AFTER_ZIP.get(), (box, value) -> {
                });
        openFolderCheckbox = Ui.checkbox(Component.translatable("gmlgetout.download.open_folder"), font,
                left + 2 * (col + 4), 120, GmlBridgeConfig.OPEN_FOLDER_AFTER_FINISH.get(), (box, value) -> {
                });
        includeField = Ui.field(font, left, 144, (width - 4) / 2, 18, String.join(", ", GmlBridgeConfig.includeGlobs()), 512);
        excludeField = Ui.field(font, left + (width - 4) / 2 + 4, 144, (width - 4) / 2, 18,
                String.join(", ", GmlBridgeConfig.excludeGlobs()), 512);
        concurrencyField = Ui.field(font, left, 168, 54, 18, String.valueOf(GmlBridgeConfig.CONCURRENCY.get()), 3);
        maxSizeField = Ui.field(font, left + 60, 168, 70, 18, String.valueOf(GmlBridgeConfig.MAX_FILE_SIZE_MB.get()), 5);
        zipModeButton = Ui.button(zipModeLabel(), left + 136, 168, 130, 18, ignored -> cycleZipMode());
        startButton = Ui.button(Component.translatable("gmlgetout.download.start"), left, height - 44,
                (width - 4) / 2, 20, ignored -> confirmStart());
        cancelButton = Ui.button(Component.translatable("gmlgetout.download.cancel"), left + (width - 4) / 2 + 4,
                height - 44, (width - 4) / 2, 20, ignored -> cancel());
        formWidgets.add(targetField);
        formWidgets.add(modeButton);
        formWidgets.add(platformButton);
        formWidgets.add(optionalCheckbox);
        formWidgets.add(depsCheckbox);
        formWidgets.add(stripCheckbox);
        formWidgets.add(verifyCheckbox);
        formWidgets.add(resumeCheckbox);
        formWidgets.add(zipCheckbox);
        formWidgets.add(keepZipCheckbox);
        formWidgets.add(deleteStagingCheckbox);
        formWidgets.add(openFolderCheckbox);
        formWidgets.add(includeField);
        formWidgets.add(excludeField);
        formWidgets.add(concurrencyField);
        formWidgets.add(maxSizeField);
        formWidgets.add(zipModeButton);
        for (var widget : formWidgets) {
            addRenderableWidget(widget);
        }
        addRenderableWidget(startButton);
        addRenderableWidget(cancelButton);
        cancelButton.active = false;
        if (view == null) {
            setStatus(Component.translatable("gmlgetout.download.no_manifest").getString(), true);
            startButton.active = false;
        }
    }

    private String defaultTarget() {
        if (view == null) {
            return GmlBridge.get().downloadRoot().toString();
        }
        return GmlBridge.get().downloadRoot().resolve(DownloadRequest.stagingName(view, platform)).toString();
    }

    private Component modeLabel() {
        return Component.translatable("gmlgetout.download.mode", Component.translatable("gmlgetout.download.mode." + mode.name().toLowerCase(java.util.Locale.ROOT)));
    }

    private Component platformLabel() {
        return Component.translatable("gmlgetout.download.platform", platform.platformId());
    }

    private Component zipModeLabel() {
        return Component.translatable("gmlgetout.download.zip_mode", GmlBridgeConfig.zipCompression());
    }

    private void cycleMode() {
        mode = DownloadMode.values()[(mode.ordinal() + 1) % DownloadMode.values().length];
        modeButton.setMessage(modeLabel());
    }

    private void cyclePlatform() {
        Platform[] values = Platform.values();
        platform = values[(platform.ordinal() + 1) % values.length];
        platformButton.setMessage(platformLabel());
        if (targetField != null) {
            targetField.setValue(defaultTarget());
        }
    }

    private void cycleZipMode() {
        GmlBridgeConfig.ZIP_COMPRESSION.set(GmlBridgeConfig.zipCompression().equals("deflate") ? "store" : "deflate");
        zipModeButton.setMessage(zipModeLabel());
    }

    private void confirmStart() {
        if (view == null || running) {
            return;
        }
        DownloadRequest request = buildRequest();
        if (request == null) {
            return;
        }
        if (GmlBridgeConfig.CONFIRM_BEFORE_DOWNLOAD.get()) {
            Component message = Component.translatable("gmlgetout.download.confirm",
                    request.mode.id(), request.targetDir.toString());
            minecraft.setScreen(new ConfirmScreen(confirmed -> {
                minecraft.setScreen(this);
                if (confirmed) {
                    start(request);
                }
            }, Component.translatable("gmlgetout.screen.download"), message,
                    Component.translatable("gmlgetout.common.yes"), Component.translatable("gmlgetout.common.no")));
        } else {
            start(request);
        }
    }

    private DownloadRequest buildRequest() {
        Path root = GmlBridge.get().downloadRoot();
        String targetText = targetField.getValue().trim();
        if (targetText.isEmpty()) {
            setStatus(Component.translatable("gmlgetout.download.target_required").getString(), true);
            return null;
        }
        Path target = Path.of(targetText);
        if (!target.isAbsolute()) {
            target = root.resolve(target);
        }
        DownloadRequest request = new DownloadRequest(view, root);
        request.gameDir = GmlBridge.get().gameDir();
        request.mode = mode;
        request.platform = platform;
        request.targetDir = target;
        request.includeOptional = optionalCheckbox.selected();
        request.includeOptionalDependencies = depsCheckbox.selected();
        request.stripProfilePrefix = stripCheckbox.selected();
        request.verifyHashes = verifyCheckbox.selected();
        request.hashAlgorithm = GmlBridgeConfig.hashAlgorithm();
        request.resume = resumeCheckbox.selected();
        request.zipEnabled = zipCheckbox.selected();
        request.keepZip = keepZipCheckbox.selected();
        request.deleteStagingAfterZip = deleteStagingCheckbox.selected();
        request.openFolderAfterFinish = openFolderCheckbox.selected();
        request.zipKeepManifest = GmlBridgeConfig.ZIP_KEEP_MANIFEST.get();
        request.zipKeepReport = GmlBridgeConfig.ZIP_KEEP_REPORT.get();
        request.zipKeepReadme = GmlBridgeConfig.ZIP_KEEP_README.get();
        request.zipCompression = GmlBridgeConfig.zipCompression();
        request.includeGlobs = split(includeField.getValue());
        request.excludeGlobs = split(excludeField.getValue());
        request.selectedPaths = new LinkedHashSet<>(selectedPaths);
        request.enabledOptionalIds = GmlBridge.get().selections().enabled(view);
        try {
            request.concurrency = Math.max(1, Math.min(32, Integer.parseInt(concurrencyField.getValue().trim())));
        } catch (NumberFormatException e) {
            request.concurrency = GmlBridgeConfig.CONCURRENCY.get();
        }
        try {
            int maxMb = Math.max(0, Integer.parseInt(maxSizeField.getValue().trim()));
            request.maxFileSizeBytes = maxMb == 0 ? 0 : maxMb * 1024L * 1024L;
        } catch (NumberFormatException e) {
            request.maxFileSizeBytes = GmlBridgeConfig.MAX_FILE_SIZE_MB.get() * 1024L * 1024L;
        }
        request.freeSpaceReservePercent = GmlBridgeConfig.FREE_SPACE_RESERVE_PERCENT.get();
        request.zipNameTemplate = GmlBridgeConfig.ZIP_NAME_TEMPLATE.get();
        return request;
    }

    private java.util.List<String> split(String value) {
        java.util.List<String> result = new java.util.ArrayList<>();
        for (String part : value.split("[,\\n]")) {
            if (!part.isBlank()) {
                result.add(part.trim());
            }
        }
        return ListCopy.copy(result);
    }

    private void start(DownloadRequest request) {
        running = true;
        token = new CancellationToken();
        result = null;
        progress = DownloadProgress.initial(request.targetDir);
        startButton.active = false;
        cancelButton.active = true;
        setFormVisible(false);
        setStatus(Component.translatable("gmlgetout.download.starting").getString(), Ui.COLOR_ACCENT);
        GmlBridge.get().downloads().download(request, token, snapshot -> client(() -> progress = snapshot))
                .whenComplete((finished, error) -> client(() -> {
                    running = false;
                    startButton.active = true;
                    cancelButton.active = false;
                    setFormVisible(true);
                    if (error != null) {
                        setStatus(errorText(error), true);
                        return;
                    }
                    result = finished;
                    if (finished.cancelled()) {
                        setStatus(Component.translatable("gmlgetout.download.cancelled").getString(), Ui.COLOR_WARN);
                    } else if (finished.success()) {
                        String zip = finished.zipPath() == null ? "" : finished.zipPath().toString();
                        setStatus(Component.translatable("gmlgetout.download.done",
                                finished.files(), IO.formatBytes(finished.bytes()), zip).getString(), false);
                        if (request.openFolderAfterFinish) {
                            Ui.openFolder(finished.zipPath() == null ? finished.stagingDir() : finished.zipPath().getParent());
                        }
                    } else {
                        setStatus(Component.translatable("gmlgetout.download.failed",
                                finished.errors().isEmpty() ? finished.message() : finished.errors().get(0).message())
                                .getString(), true);
                    }
                }));
    }

    private void cancel() {
        token.cancel();
        setStatus(Component.translatable("gmlgetout.download.cancelling").getString(), Ui.COLOR_WARN);
    }

    private void setFormVisible(boolean visible) {
        for (var widget : formWidgets) {
            widget.visible = visible;
        }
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

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = 12;
        int width = this.width - 24;
        if (!running) {
            Ui.label(graphics, font, Component.translatable("gmlgetout.download.target"), left, 28);
            Ui.label(graphics, font, Component.translatable("gmlgetout.download.include"), left, 136);
            Ui.label(graphics, font, Component.translatable("gmlgetout.download.exclude"), left + (width - 4) / 2 + 4, 136);
            Ui.label(graphics, font, Component.literal("concurrency / max MB / zip"), left, 160, Ui.COLOR_MUTED);
        }
        if (running && progress != null) {
            int barY = 150;
            int barWidth = width;
            graphics.fill(left, barY, left + barWidth, barY + 8, 0x66000000);
            int filled = (int) (barWidth * progress.fraction());
            graphics.fill(left, barY, left + Math.max(0, filled), barY + 8, 0xAA55AAFF);
            String info = progress.phase + " | " + progress.filesDone + "/" + progress.filesTotal + " files | "
                    + IO.formatBytes(progress.bytesDownloaded) + "/" + IO.formatBytes(progress.bytesTotal) + " | "
                    + String.format(java.util.Locale.ROOT, "%.1f KiB/s", progress.bytesPerSecond / 1024.0)
                    + " | ETA " + IO.formatDuration(progress.etaSeconds);
            graphics.drawString(font, trim(info, width), left, barY - 14, Ui.COLOR_MUTED, false);
            if (progress.currentFile != null && !progress.currentFile.isBlank()) {
                graphics.drawString(font, trim(progress.currentFile, width), left, barY + 14, Ui.COLOR_MUTED, false);
            }
            if (progress.errors != null && !progress.errors.isEmpty()) {
                graphics.drawString(font, trim(progress.errors.get(0).path() + ": " + progress.errors.get(0).message(),
                        width), left, barY + 26, Ui.COLOR_ERROR, false);
            }
        }
    }

    @Override
    public void removed() {
        token.cancel();
        super.removed();
    }

    private String trim(String value, int width) {
        if (value == null) {
            return "";
        }
        if (font.width(value) <= width) {
            return value;
        }
        StringBuilder result = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (font.width(result.toString() + c) > width - font.width("...")) {
                break;
            }
            result.append(c);
        }
        return result + "...";
    }

    /** Avoids a static import and keeps the split helper readable. */
    private static final class ListCopy {
        static java.util.List<String> copy(java.util.List<String> values) {
            return java.util.List.copyOf(values);
        }
    }
}
