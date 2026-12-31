package ch.cyberduck.ui.fx;

/*
 * Copyright (c) 2002-2026 iterate GmbH. All rights reserved.
 * https://cyberduck.io/
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 */

import ch.cyberduck.core.UserDateFormatterFactory;
import ch.cyberduck.core.local.BrowserLauncherFactory;
import ch.cyberduck.core.preferences.Preferences;
import ch.cyberduck.core.preferences.PreferencesFactory;

import org.apache.commons.lang3.StringUtils;

import java.text.MessageFormat;
import java.util.Timer;
import java.util.TimerTask;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

/**
 * Tells the user about a newer build. The check is switched on or off by the user, who is asked once. A newer build
 * is shown with a link to its package, which the web browser downloads. Nothing is installed by the application. Use
 * on the JavaFX application thread.
 */
public final class UpdateController implements LinuxUpdateChecker.Listener {

    /**
     * Build number that the user does not want to be told about again
     */
    static final String SKIP = "update.check.skip";

    private static UpdateController instance;

    /**
     * @return The one of the application
     */
    public static synchronized UpdateController get() {
        if(null == instance) {
            instance = new UpdateController(PreferencesFactory.get(), new LinuxUpdateChecker.HttpFeed(), LinuxUpdateChecker.packageSuffix(),
                url -> BrowserLauncherFactory.get().open(url));
        }
        return instance;
    }

    private final Preferences preferences;
    private final LinuxUpdateChecker.Feed feed;
    private final String suffix;
    private final Consumer<String> browser;
    private final FxController controller = new FxController();
    private final DialogService dialogs = new FxDialogService(controller);
    private final StringProperty status = new SimpleStringProperty(this, "status", StringUtils.EMPTY);
    private LinuxUpdateChecker checker;
    private boolean scheduled;
    /**
     * Checks again after a check that failed
     */
    private Timer retry;
    private Alert shown;

    /**
     * @param suffix  End of the name of the package for this computer or null when not known
     * @param browser Opens an address in the web browser
     */
    UpdateController(final Preferences preferences, final LinuxUpdateChecker.Feed feed, final String suffix, final Consumer<String> browser) {
        this.preferences = preferences;
        this.feed = feed;
        this.suffix = suffix;
        this.browser = browser;
        this.status.set(this.lastCheck());
    }

    /**
     * @return True if the user has not yet been asked whether to check for updates
     */
    static boolean isUndecided(final Preferences preferences) {
        return preferences instanceof LinuxApplicationPreferences linux && !linux.isStored("update.check");
    }

    /**
     * @return True if the user wants the check. Never before the user has decided.
     */
    static boolean isEnabled(final Preferences preferences) {
        return !isUndecided(preferences) && preferences.getBoolean("update.check");
    }

    /**
     * Call when the first window is showing. Asks once whether to check for updates, and checks if that was accepted.
     */
    public void start() {
        if(isUndecided(preferences)) {
            // After the window has been drawn
            Platform.runLater(this::ask);
            return;
        }
        this.apply();
    }

    /**
     * Ask whether to check for updates and remember the answer
     */
    void ask() {
        final boolean accepted = dialogs.confirm(Messages.get("Check for updates automatically?"),
            Messages.get("This is just a check, nothing is installed automatically."),
            Messages.get("Check Automatically"), Messages.get("Don't Check"), false).accepted();
        preferences.setProperty("update.check", accepted);
        preferences.save();
        this.apply();
    }

    /**
     * Follow the setting in the preferences: check now if the last check is a day old and then once a day, or stop. A
     * check that failed is repeated after an hour.
     */
    void apply() {
        this.cancelRetry();
        if(scheduled) {
            // A stopped timer cannot be started again
            checker.unregister();
            checker = null;
            scheduled = false;
        }
        if(!isEnabled(preferences)) {
            return;
        }
        final long failed = preferences.getLong(LinuxUpdateChecker.FAILED);
        final long next = failed > 0L ? failed + this.retryInterval() :
            preferences.getLong("update.check.timestamp") + preferences.getLong("update.check.interval") * 1000L;
        final long remaining = next - System.currentTimeMillis();
        if(remaining < 0L) {
            this.checker().check(true);
        }
        else if(failed > 0L) {
            this.retryAfter(Math.min(remaining, this.retryInterval()));
        }
        this.checker().register();
        scheduled = true;
    }

    private long retryInterval() {
        return preferences.getLong("update.check.retry.interval") * 1000L;
    }

    private void retryAfter(final long millis) {
        this.cancelRetry();
        retry = new Timer("updater-retry", true);
        retry.schedule(new TimerTask() {
            @Override
            public void run() {
                Platform.runLater(() -> {
                    if(isEnabled(preferences)) {
                        checker().check(true);
                    }
                });
            }
        }, millis);
    }

    private void cancelRetry() {
        if(retry != null) {
            retry.cancel();
            retry = null;
        }
    }

    /**
     * Check now because the user asked for it. The answer is shown in any case.
     */
    public void check() {
        status.set(Messages.get("Checking for updates…"));
        this.checker().check(false);
    }

    private LinuxUpdateChecker checker() {
        if(null == checker) {
            checker = new LinuxUpdateChecker(controller, preferences, feed, suffix);
            checker.addListener(this);
        }
        return checker;
    }

    /**
     * When the last check was made, or that one is running
     */
    public ReadOnlyStringProperty statusProperty() {
        return status;
    }

    private String lastCheck() {
        final long timestamp = preferences.getLong("update.check.timestamp");
        if(timestamp <= 0L) {
            return StringUtils.EMPTY;
        }
        final String label = preferences.getLong(LinuxUpdateChecker.FAILED) > 0L ? Messages.get("Last check failed") : Messages.get("Last check");
        return String.format("%s: %s", label, UserDateFormatterFactory.get().getMediumFormat(timestamp, false));
    }

    @Override
    public void checked(final LinuxUpdateChecker.Result result, final boolean background) {
        status.set(this.lastCheck());
        this.cancelRetry();
        if(LinuxUpdateChecker.Status.failed == result.status() && isEnabled(preferences)) {
            this.retryAfter(this.retryInterval());
        }
        switch(result.status()) {
            case available:
                if(background && String.valueOf(result.release().revision()).equals(preferences.getProperty(SKIP))) {
                    return;
                }
                this.show(result.release());
                break;
            case current:
                if(!background) {
                    final Alert alert = new Alert(Alert.AlertType.INFORMATION, String.format("%s %s", preferences.getProperty("application.name"), Version.get()), ButtonType.OK);
                    this.owner(alert);
                    alert.setTitle(Messages.get("Software Update"));
                    alert.setHeaderText(Messages.get("No newer version available."));
                    alert.show();
                }
                break;
            default:
                if(!background) {
                    dialogs.error(Messages.get("Software Update"), Messages.get("There was a problem checking for an update. Please try again later."));
                }
                break;
        }
    }

    /**
     * Show the newer build with the link to its package. Does not block.
     */
    void show(final Release release) {
        if(shown != null && shown.isShowing()) {
            ((Stage) shown.getDialogPane().getScene().getWindow()).toFront();
            return;
        }
        final ButtonType download = new ButtonType(Messages.get("Download"), ButtonBar.ButtonData.OK_DONE);
        final ButtonType later = new ButtonType(Messages.get("Remind Me Later"), ButtonBar.ButtonData.CANCEL_CLOSE);
        final ButtonType skip = new ButtonType(Messages.get("Skip This Version"), ButtonBar.ButtonData.LEFT);
        final Alert alert = new Alert(Alert.AlertType.INFORMATION, null, download, later, skip);
        this.owner(alert);
        alert.initModality(Modality.NONE);
        alert.setTitle(Messages.get("Software Update"));
        alert.setHeaderText(MessageFormat.format(Messages.get("Version {0} is now available"), release.version()));
        final Label installed = new Label(String.format(Messages.get("You have version %s."), Version.get()));
        // One click opens the download in the web browser
        final Hyperlink file = new Hyperlink(null == release.file() ? release.download() : release.file());
        file.setUserData(release.download());
        file.setOnAction(event -> browser.accept(release.download()));
        final Hyperlink notes = new Hyperlink(Messages.get("Release Notes"));
        notes.setUserData(release.page());
        notes.setOnAction(event -> browser.accept(release.page()));
        final Label hint = new Label(StringUtils.endsWith(release.file(), ".AppImage") ?
            Messages.get("The web browser downloads the new file. Make it executable and use it in place of the old one.") :
            Messages.get("The web browser downloads the package. Install it to update."));
        hint.setWrapText(true);
        final VBox content = new VBox(8, installed, file, notes, hint);
        content.setMinWidth(420);
        alert.getDialogPane().setContent(content);
        alert.resultProperty().addListener((observable, previous, chosen) -> {
            if(chosen == download) {
                browser.accept(release.download());
            }
            else if(chosen == skip) {
                preferences.setProperty(SKIP, String.valueOf(release.revision()));
                preferences.save();
            }
        });
        shown = alert;
        alert.show();
    }

    /**
     * Show above the first browser window
     */
    private void owner(final Alert alert) {
        MainController.get().getBrowsers().stream().findFirst().map(BrowserController::getStage)
            .filter(Stage::isShowing).ifPresent(alert::initOwner);
    }
}
