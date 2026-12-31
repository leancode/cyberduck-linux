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

import ch.cyberduck.core.preferences.MemoryPreferences;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Hyperlink;
import javafx.stage.Window;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The question of the first start and the window that shows a newer build. The tests with windows need a display.
 */
public class UpdateControllerTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private final List<String> opened = new CopyOnWriteArrayList<>();

    private LinuxApplicationPreferences preferences(final Path file) {
        final LinuxApplicationPreferences preferences = new LinuxApplicationPreferences(file);
        preferences.setFactories();
        preferences.setDefaults();
        preferences.load();
        return preferences;
    }

    private UpdateController controller(final LinuxApplicationPreferences preferences) {
        return new UpdateController(preferences, url -> {
            throw new IOException("No network in tests");
        }, "_amd64.deb", opened::add);
    }

    private static <T> T onFx(final Callable<T> callable) throws Exception {
        final FutureTask<T> task = new FutureTask<>(callable);
        Platform.runLater(task);
        return task.get(20, TimeUnit.SECONDS);
    }

    private static DialogPane dialog() throws Exception {
        return onFx(() -> {
            for(Window window : Window.getWindows()) {
                if(window.isShowing() && window.getScene() != null && window.getScene().getRoot() instanceof DialogPane pane) {
                    return pane;
                }
            }
            return null;
        });
    }

    private static DialogPane awaitDialog() throws Exception {
        final long deadline = System.currentTimeMillis() + 20000;
        while(System.currentTimeMillis() < deadline) {
            final DialogPane pane = dialog();
            if(pane != null) {
                return pane;
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("No dialog shown");
    }

    private static void awaitClosed() throws Exception {
        final long deadline = System.currentTimeMillis() + 20000;
        while(System.currentTimeMillis() < deadline) {
            if(null == dialog()) {
                return;
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("Dialog still shown");
    }

    private static void press(final DialogPane pane, final int button) throws Exception {
        onFx(() -> {
            ((Button) pane.lookupButton(pane.getButtonTypes().get(button))).fire();
            return null;
        });
    }

    @Test
    public void testUndecidedUntilStored() throws Exception {
        final Path file = folder.getRoot().toPath().resolve("cyberduck.properties");
        final LinuxApplicationPreferences first = this.preferences(file);
        // The default of the other platforms is to check. Here the user is asked first.
        assertTrue(first.getBoolean("update.check"));
        assertFalse(first.isStored("update.check"));
        assertTrue(UpdateController.isUndecided(first));
        assertFalse(UpdateController.isEnabled(first));
        first.setProperty("update.check", true);
        assertFalse(UpdateController.isUndecided(first));
        assertTrue(UpdateController.isEnabled(first));
        first.save();
        // The next start does not ask again
        final LinuxApplicationPreferences second = this.preferences(file);
        assertFalse(UpdateController.isUndecided(second));
        assertTrue(UpdateController.isEnabled(second));
        second.setProperty("update.check", false);
        assertFalse(UpdateController.isUndecided(second));
        assertFalse(UpdateController.isEnabled(second));
    }

    @Test
    public void testOtherPreferencesAreNotAsked() {
        // Only the preferences of the application know what the user has set
        assertFalse(UpdateController.isUndecided(new MemoryPreferences()));
    }

    @Test(timeout = 60000L)
    public void testQuestionDeclined() throws Exception {
        FxToolkit.init();
        final Path file = folder.getRoot().toPath().resolve("cyberduck.properties");
        final LinuxApplicationPreferences preferences = this.preferences(file);
        final UpdateController controller = this.controller(preferences);
        Platform.runLater(controller::ask);
        final DialogPane pane = awaitDialog();
        assertEquals("This is just a check, nothing is installed automatically.", onFx(pane::getContentText));
        assertEquals("Check for updates automatically?", onFx(pane::getHeaderText));
        // The second button declines
        press(pane, 1);
        awaitClosed();
        // The answer is stored when the question returns
        final long deadline = System.currentTimeMillis() + 20000;
        while(UpdateController.isUndecided(preferences) && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertFalse(UpdateController.isUndecided(preferences));
        assertFalse(UpdateController.isEnabled(preferences));
        // Saved for the next start
        final LinuxApplicationPreferences next = this.preferences(file);
        assertFalse(UpdateController.isUndecided(next));
        assertFalse(next.getBoolean("update.check"));
    }

    @Test(timeout = 60000L)
    public void testUpdateWindow() throws Exception {
        FxToolkit.init();
        final Path file = folder.getRoot().toPath().resolve("cyberduck.properties");
        final LinuxApplicationPreferences preferences = this.preferences(file);
        final UpdateController controller = this.controller(preferences);
        final Release release = Release.parse(ReleaseTest.page("9.8.0.47400"), ReleaseTest.SITE, "_amd64.deb");
        onFx(() -> {
            controller.checked(new LinuxUpdateChecker.Result(LinuxUpdateChecker.Status.available, release), true);
            return null;
        });
        final DialogPane pane = awaitDialog();
        assertTrue(onFx(pane::getHeaderText).contains("9.8.0.47400"));
        final List<Hyperlink> links = onFx(() -> {
            final List<Hyperlink> found = new ArrayList<>();
            for(Node node : pane.lookupAll(".hyperlink")) {
                found.add((Hyperlink) node);
            }
            return found;
        });
        assertEquals(2, links.size());
        final Hyperlink download = links.stream().filter(link -> "cyberduck_9.8.0.47400_amd64.deb".equals(link.getText())).findFirst().orElseThrow();
        // One click on the link opens the download in the web browser
        onFx(() -> {
            download.fire();
            return null;
        });
        assertEquals(List.of("https://github.com/leancode/cyberduck-linux/releases/download/linux-v9.8.0.47400/cyberduck_9.8.0.47400_amd64.deb"), opened);
        // So does the first button
        press(pane, 0);
        awaitClosed();
        assertEquals(2, opened.size());
        assertEquals(opened.get(0), opened.get(1));
        assertNull(preferences.getProperty(UpdateController.SKIP));
    }

    @Test(timeout = 60000L)
    public void testSkipThisVersion() throws Exception {
        FxToolkit.init();
        final Path file = folder.getRoot().toPath().resolve("cyberduck.properties");
        final LinuxApplicationPreferences preferences = this.preferences(file);
        final UpdateController controller = this.controller(preferences);
        final Release release = Release.parse(ReleaseTest.page("9.8.0.47400"), ReleaseTest.SITE, "_amd64.deb");
        final LinuxUpdateChecker.Result available = new LinuxUpdateChecker.Result(LinuxUpdateChecker.Status.available, release);
        onFx(() -> {
            controller.checked(available, true);
            return null;
        });
        // The third button skips
        press(awaitDialog(), 2);
        awaitClosed();
        assertEquals("47400", preferences.getProperty(UpdateController.SKIP));
        assertTrue(opened.isEmpty());
        // The daily check does not show this build again
        onFx(() -> {
            controller.checked(available, true);
            return null;
        });
        FxToolkit.flush();
        assertNull(dialog());
        // A newer one is shown
        final Release next = Release.parse(ReleaseTest.page("9.8.0.47401"), ReleaseTest.SITE, "_amd64.deb");
        onFx(() -> {
            controller.checked(new LinuxUpdateChecker.Result(LinuxUpdateChecker.Status.available, next), true);
            return null;
        });
        press(awaitDialog(), 1);
        awaitClosed();
        // And the skipped one when the user asks
        onFx(() -> {
            controller.checked(available, false);
            return null;
        });
        press(awaitDialog(), 1);
        awaitClosed();
    }

    @Test(timeout = 60000L)
    public void testNothingShownInBackgroundWithoutUpdate() throws Exception {
        FxToolkit.init();
        final LinuxApplicationPreferences preferences = this.preferences(folder.getRoot().toPath().resolve("cyberduck.properties"));
        final UpdateController controller = this.controller(preferences);
        final Release release = Release.parse(ReleaseTest.page("9.8.0.47400"), ReleaseTest.SITE, "_amd64.deb");
        onFx(() -> {
            controller.checked(new LinuxUpdateChecker.Result(LinuxUpdateChecker.Status.current, release), true);
            controller.checked(new LinuxUpdateChecker.Result(LinuxUpdateChecker.Status.failed, null), true);
            return null;
        });
        FxToolkit.flush();
        assertNull(dialog());
        // The user who asked is told
        onFx(() -> {
            controller.checked(new LinuxUpdateChecker.Result(LinuxUpdateChecker.Status.current, release), false);
            return null;
        });
        final DialogPane pane = awaitDialog();
        assertEquals("No newer version available.", onFx(pane::getHeaderText));
        press(pane, 0);
        awaitClosed();
    }

    @Test(timeout = 60000L)
    public void testFailedCheckIsRepeated() throws Exception {
        FxToolkit.init();
        final LinuxApplicationPreferences preferences = this.preferences(folder.getRoot().toPath().resolve("cyberduck.properties"));
        preferences.setProperty("update.check", true);
        preferences.setProperty("application.revision", "47329");
        // An hour otherwise
        assertEquals(3600L, preferences.getLong("update.check.retry.interval"));
        preferences.setProperty("update.check.retry.interval", 1L);
        final AtomicInteger checks = new AtomicInteger();
        final UpdateController controller = new UpdateController(preferences, url -> {
            if(checks.incrementAndGet() == 1) {
                throw new IOException("Status 403");
            }
            return ReleaseTest.page("9.8.0.47400");
        }, "_amd64.deb", opened::add);
        final List<String> statuses = new CopyOnWriteArrayList<>();
        onFx(() -> {
            controller.statusProperty().addListener((observable, previous, status) -> statuses.add(status));
            // Never checked before
            controller.apply();
            return null;
        });
        // The first check fails without a message, the second one finds the build
        final DialogPane pane = awaitDialog();
        assertTrue(onFx(pane::getHeaderText).contains("9.8.0.47400"));
        assertEquals(2, checks.get());
        assertTrue(statuses.get(0).startsWith("Last check failed: "));
        assertTrue(onFx(() -> controller.statusProperty().get()).startsWith("Last check: "));
        press(pane, 1);
        awaitClosed();
        // Stops the daily check
        preferences.setProperty("update.check", false);
        onFx(() -> {
            controller.apply();
            return null;
        });
    }

    /**
     * Start with a check that failed and was saved by the run before
     *
     * @param age Milliseconds since the check failed
     * @return Milliseconds between the failure and the next check
     */
    private long checkedAfterRestart(final long age) throws Exception {
        FxToolkit.init();
        final Path file = folder.newFolder().toPath().resolve("cyberduck.properties");
        final long failed = System.currentTimeMillis() - age;
        final LinuxApplicationPreferences before = this.preferences(file);
        before.setProperty("update.check", true);
        before.setProperty("update.check.timestamp", failed);
        before.setProperty(LinuxUpdateChecker.FAILED, failed);
        before.save();
        final LinuxApplicationPreferences preferences = this.preferences(file);
        preferences.setProperty("application.revision", "47400");
        assertEquals(failed, preferences.getLong(LinuxUpdateChecker.FAILED));
        final CompletableFuture<Long> checked = new CompletableFuture<>();
        final UpdateController controller = new UpdateController(preferences, url -> {
            checked.complete(System.currentTimeMillis());
            return ReleaseTest.page("9.8.0.47400");
        }, "_amd64.deb", opened::add);
        assertTrue(controller.statusProperty().get().startsWith("Last check failed: "));
        onFx(() -> {
            controller.apply();
            return null;
        });
        try {
            return checked.get(20, TimeUnit.SECONDS) - failed;
        }
        finally {
            preferences.setProperty("update.check", false);
            onFx(() -> {
                controller.apply();
                return null;
            });
        }
    }

    @Test(timeout = 60000L)
    public void testRecentFailureWaitsAfterRestart() throws Exception {
        // Three seconds are left of the hour. Not at once, and not after another hour.
        assertTrue(this.checkedAfterRestart(TimeUnit.SECONDS.toMillis(3597)) >= TimeUnit.HOURS.toMillis(1));
    }

    @Test(timeout = 60000L)
    public void testOverdueFailureIsCheckedAfterRestart() throws Exception {
        // The day since the last check is not over
        assertTrue(this.checkedAfterRestart(TimeUnit.HOURS.toMillis(2)) < TimeUnit.HOURS.toMillis(3));
    }
}
