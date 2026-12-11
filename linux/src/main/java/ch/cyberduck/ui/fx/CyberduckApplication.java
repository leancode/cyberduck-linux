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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

public class CyberduckApplication extends Application {
    private static final Logger log = LogManager.getLogger(CyberduckApplication.class);

    /**
     * Close all windows including open dialogs, then end the application. Calling {@link Platform#exit()} while a dialog
     * is waiting in its nested event loop crashes the JVM, so the dialogs are hidden first.
     */
    public static void quit() {
        for(Window window : new ArrayList<>(Window.getWindows())) {
            if(window.isShowing()) {
                window.hide();
            }
        }
        Platform.runLater(Platform::exit);
    }

    private static SingleInstance instance;

    /**
     * A later start of the application passes a URL or asks to come to the front. Returns when it has been dealt with.
     */
    private static void received(final String line) {
        final CountDownLatch done = new CountDownLatch(1);
        Platform.runLater(() -> {
            try {
                if(SingleInstance.ACTIVATE.equals(line)) {
                    UrlHandler.front(MainController.get().getBrowsers().stream().findFirst().orElse(null));
                }
                else {
                    UrlHandler.handle(line);
                }
            }
            finally {
                done.countDown();
            }
        });
        try {
            done.await(3, TimeUnit.SECONDS);
        }
        catch(InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void init() {
        // Not on the JavaFX application thread
        Bootstrap.loadBookmarks();
    }

    @Override
    public void start(final Stage stage) {
        // The application ends when the last browser window has been closed and everything has been saved
        Platform.setImplicitExit(false);
        Theme.install();
        final BrowserController browser = MainController.get().newBrowser(stage);
        final List<String> arguments = this.getParameters().getRaw();
        // The desktop starts the application with the URL that was clicked
        arguments.stream().filter(argument -> UrlHandler.isServer(argument) || UrlHandler.isCallback(argument)).forEach(UrlHandler::handle);
        if(!arguments.contains("--smoke")) {
            // Later starts pass their URL to this one
            instance = SingleInstance.listen(SingleInstance.socket(), CyberduckApplication::received);
        }
        if(!arguments.contains("--smoke") && !arguments.contains("--exit-after")) {
            // Asks once whether to check for updates. The scripted runs neither ask nor check.
            UpdateController.get().start();
        }
        final int exit = arguments.indexOf("--exit-after");
        if(exit >= 0 && exit + 1 < arguments.size()) {
            final double seconds = Double.parseDouble(arguments.get(exit + 1));
            log.info("Exit after {} seconds", seconds);
            final PauseTransition timer = new PauseTransition(Duration.seconds(seconds));
            timer.setOnFinished(event -> quit());
            timer.play();
        }
        final int smoke = arguments.indexOf("--smoke");
        if(smoke >= 0) {
            // Scenario runs on its own thread and drives the window like a user would
            final List<String> scenario = arguments.subList(smoke + 1, arguments.size());
            final Thread thread = new Thread(() -> {
                final int code = Smoke.run(scenario, browser);
                if(code != 0 || !Smoke.endsApplication(scenario)) {
                    System.exit(code);
                }
            }, "smoke");
            thread.setDaemon(true);
            thread.start();
        }
    }
}
