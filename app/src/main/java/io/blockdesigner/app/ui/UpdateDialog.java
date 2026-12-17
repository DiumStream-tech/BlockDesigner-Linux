package io.blockdesigner.app.ui;

import io.blockdesigner.app.update.Updater;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import org.kordamp.ikonli.feather.Feather;
import org.kordamp.ikonli.javafx.FontIcon;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Offers a newer release: its notes, then Install and restart (download, check, hand over to the installer and quit),
 * Skip this version, or Later (the update then downloads in the background and installs when BlockDesigner closes). Copies not started from an install only get a link to the download page.
 */
final class UpdateDialog extends Dialog<Void> {
    private static final ButtonType INSTALL = new ButtonType("Install and restart", ButtonBar.ButtonData.OK_DONE);
    private static final ButtonType PAGE = new ButtonType("Open download page", ButtonBar.ButtonData.OK_DONE);
    private static final ButtonType SKIP = new ButtonType("Skip this version", ButtonBar.ButtonData.LEFT);
    private static final ButtonType LATER = new ButtonType("Later", ButtonBar.ButtonData.CANCEL_CLOSE);

    private Thread worker;

    /**
     * @param readyToQuit asked before quitting (e.g. to save the project); false cancels the install
     * @param quit        closes BlockDesigner once the installer is waiting for it
     * @param skip        remembers that the user doesn't want this version
     * @param later       the user chose Later: fetch the update in the background and install it on quit
     */
    UpdateDialog(Window owner, boolean dark, Updater updater, Updater.Release release, BooleanSupplier readyToQuit,
                 Runnable quit, Consumer<String> skip, Runnable later, Consumer<String> browser) {
        initOwner(owner);
        setTitle("Update available");
        setResizable(true);
        var dp = getDialogPane();
        Dialogs.style(dp, dark);

        Label title = new Label("BlockDesigner " + release.version() + " is available",
                new FontIcon(Feather.DOWNLOAD_CLOUD));
        title.getStyleClass().add("export-title");
        title.setGraphicTextGap(12);
        Updater.Mode mode = Updater.mode();
        Updater.Asset asset = release.assetFor(mode);
        Label sub = new Label("You have " + Updater.currentVersion() + ". " + switch (mode) {
            case PORTABLE -> "BlockDesigner will close, replace its application folder and restart. Your Linux user settings are kept.";
            case DEV -> "This copy was not started from a writable portable installation, so it can only open the download page.";
        });
        sub.getStyleClass().add("plugin-meta");
        sub.setWrapText(true);

        // The release notes are Markdown; their own "# BlockDesigner x.y.z" heading repeats the title above.
        String md = release.notes().isBlank() ? "(No release notes.)" : release.notes().strip().replaceFirst("^#\\s+BlockDesigner[^\\n]*\\n", "");
        VBox rendered = MarkdownView.render(md, browser);
        rendered.setPadding(new Insets(10, 14, 10, 12));
        javafx.scene.control.ScrollPane notes = new javafx.scene.control.ScrollPane(rendered);
        notes.setFitToWidth(true);
        notes.getStyleClass().add("release-notes");
        VBox.setVgrow(notes, Priority.ALWAYS);

        ProgressBar bar = new ProgressBar(0);
        bar.setMaxWidth(Double.MAX_VALUE);
        bar.setVisible(false);
        bar.setManaged(false);
        Label status = new Label();
        status.setWrapText(true);
        status.getStyleClass().add("plugin-meta");

        VBox body = new VBox(10, title, sub, notes, bar, status);
        body.setPadding(new Insets(4));
        body.setPrefSize(620, 460);
        dp.setContent(body);

        boolean canInstall = asset != null;
        dp.getButtonTypes().setAll(canInstall ? INSTALL : PAGE, SKIP, LATER);
        if (mode != Updater.Mode.DEV && asset == null)
            status.setText("This release has no Linux archive for " + Updater.linuxArch() + "; open the release page to download manually.");

        ((Button) dp.lookupButton(SKIP)).setOnAction(e -> skip.accept(release.version()));
        if (canInstall) ((Button) dp.lookupButton(LATER)).setOnAction(e -> later.run());
        if (!canInstall) {
            ((Button) dp.lookupButton(PAGE)).setOnAction(e -> browser.accept(release.page().toString()));
            return;
        }

        Button install = (Button) dp.lookupButton(INSTALL);
        install.getStyleClass().add("accent");
        install.addEventFilter(ActionEvent.ACTION, e -> {
            e.consume(); // stay open while downloading
            if (!readyToQuit.getAsBoolean()) return;
            install.setDisable(true);
            dp.lookupButton(SKIP).setDisable(true);
            bar.setVisible(true);
            bar.setManaged(true);
            bar.setProgress(0);
            status.setText("Downloading " + asset.name() + "…");
            worker = Thread.ofVirtual().name("update-download").start(() -> {
                try {
                    Path dir = Updater.attemptDir();
                    Path file = updater.download(asset, dir, p -> Platform.runLater(() -> bar.setProgress(p)));
                    Path ready = file;
                    if (mode == Updater.Mode.PORTABLE) {
                        Platform.runLater(() -> {
                            bar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
                            status.setText("Extracting Linux update…");
                        });
                        ready = dir.resolve("unpacked");
                        Updater.unpackTarGz(file, ready);
                        Files.deleteIfExists(file);
                        if (!Files.isRegularFile(ready.resolve("BlockDesigner/bin/BlockDesigner")))
                            throw new java.io.IOException("The Linux archive does not contain BlockDesigner/bin/BlockDesigner.");
                    }
                    Updater.launchInstaller(mode, ready);
                    Platform.runLater(() -> {
                        status.setText("Closing to install…");
                        close();
                        quit.run();
                    });
                } catch (InterruptedException ex) {
                    // dialog closed
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        bar.setVisible(false);
                        bar.setManaged(false);
                        status.setText("Update failed: " + Updater.describe(ex));
                        install.setDisable(false);
                        dp.lookupButton(SKIP).setDisable(false);
                    });
                }
            });
        });
        setOnHidden(e -> {
            if (worker != null) worker.interrupt();
        });
    }
}
