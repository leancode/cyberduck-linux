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

import ch.cyberduck.core.Controller;
import ch.cyberduck.core.preferences.Preferences;
import ch.cyberduck.core.preferences.PreferencesFactory;
import ch.cyberduck.core.proxy.ProxyFactory;
import ch.cyberduck.core.threading.DefaultMainAction;
import ch.cyberduck.core.updater.AbstractPeriodicUpdateChecker;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Asks the repository of this application for its latest release and compares the build number with the one that is
 * running. Nothing is downloaded or installed. The check runs in the background and the listeners are told on the
 * thread of the user interface.
 */
public class LinuxUpdateChecker extends AbstractPeriodicUpdateChecker {
    private static final Logger log = LogManager.getLogger(LinuxUpdateChecker.class);

    /**
     * When the last check failed. Not set when it was answered.
     */
    static final String FAILED = "update.check.failed";

    /**
     * Finds the latest release
     */
    interface Feed {
        /**
         * @param url Address that leads to the latest release
         * @return Address of the page of that release
         */
        String read(String url) throws IOException;
    }

    interface Listener {
        /**
         * @param background False when the user asked for the check
         */
        void checked(Result result, boolean background);
    }

    enum Status {
        /**
         * A newer build is published
         */
        available,
        /**
         * The running build is the latest
         */
        current,
        /**
         * The latest release could not be read
         */
        failed
    }

    /**
     * @param release Latest release or null when it could not be read
     */
    record Result(Status status, Release release) {
    }

    private final Controller controller;
    private final Preferences preferences;
    private final Feed feed;
    private final String suffix;
    private final Set<Listener> listeners = new CopyOnWriteArraySet<>();
    private final AtomicBoolean running = new AtomicBoolean();
    /**
     * The user asked for a check and waits for the answer
     */
    private final AtomicBoolean asked = new AtomicBoolean();

    public LinuxUpdateChecker(final Controller controller) {
        this(controller, PreferencesFactory.get(), new HttpFeed(), packageSuffix());
    }

    /**
     * @param suffix End of the name of the package for this computer or null when not known
     */
    LinuxUpdateChecker(final Controller controller, final Preferences preferences, final Feed feed, final String suffix) {
        super(controller);
        this.controller = controller;
        this.preferences = preferences;
        this.feed = feed;
        this.suffix = suffix;
    }

    void addListener(final Listener listener) {
        listeners.add(listener);
    }

    @Override
    public void check(final boolean background) {
        if(!background) {
            asked.set(true);
        }
        if(!running.compareAndSet(false, true)) {
            log.debug("Check for update already running");
            return;
        }
        final Thread thread = new Thread(() -> {
            final Result found = this.lookup();
            final boolean quiet = !asked.getAndSet(false);
            running.set(false);
            controller.invoke(new DefaultMainAction() {
                @Override
                public void run() {
                    for(Listener listener : listeners) {
                        listener.checked(found, quiet);
                    }
                }
            });
        }, "updater-check");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Read the latest release and compare it with the running build. Remembers when that was and if it failed. Blocks.
     */
    Result lookup() {
        final long now = System.currentTimeMillis();
        preferences.setProperty("update.check.timestamp", now);
        Result result;
        try {
            result = this.compare();
        }
        catch(RuntimeException e) {
            log.warn("Failure checking for update. {}", e.getMessage());
            result = new Result(Status.failed, null);
        }
        if(Status.failed == result.status()) {
            preferences.setProperty(FAILED, now);
        }
        else {
            preferences.deleteProperty(FAILED);
        }
        return result;
    }

    private Result compare() {
        final String url = preferences.getProperty(String.format("update.feed.%s", preferences.getProperty("update.feed")));
        if(StringUtils.isBlank(url)) {
            log.warn("No address to check for updates");
            return new Result(Status.failed, null);
        }
        final Release release;
        try {
            release = Release.parse(feed.read(url), preferences.getProperty("website.linux"), suffix);
        }
        catch(IOException e) {
            log.warn("Failure reading {}. {}", url, e.getMessage());
            return new Result(Status.failed, null);
        }
        if(null == release) {
            log.warn("No release found at {}", url);
            return new Result(Status.failed, null);
        }
        if(release.isNewerThan(preferences.getProperty("application.revision"))) {
            log.info("Found update {}", release);
            return new Result(Status.available, release);
        }
        return new Result(Status.current, release);
    }

    /**
     * @return End of the name of the package that was installed on this computer, or of the AppImage that is running, or
     * null when it was not started from one of them
     */
    static String packageSuffix() {
        return packageSuffix(System.getProperty("os.arch"),
            isAppImage(System.getenv("APPIMAGE"), System.getenv("APPDIR"), System.getProperty("java.home")),
            Files.exists(Paths.get("/var/lib/dpkg/info/cyberduck.list")),
            Files.isDirectory(Paths.get("/usr/lib/sysimage/rpm")) || Files.isDirectory(Paths.get("/var/lib/rpm")));
    }

    /**
     * The variables are inherited by every program that is started from an AppImage, such as a terminal. So look if the
     * files of this application are in there.
     *
     * @param file   Path of the AppImage or null
     * @param folder Where its content is mounted or null
     * @param home   Folder of the Java runtime of this application
     */
    static boolean isAppImage(final String file, final String folder, final String home) {
        return StringUtils.isNotBlank(file) && StringUtils.isNotBlank(folder) && StringUtils.isNotBlank(home)
            && Paths.get(home).startsWith(Paths.get(folder));
    }

    /**
     * @param architecture Processor as named by the runtime
     * @param appimage     Running from an AppImage, whatever else is installed
     * @param deb          Installed with dpkg
     * @param rpm          The computer has a database of rpm packages
     */
    static String packageSuffix(final String architecture, final boolean appimage, final boolean deb, final boolean rpm) {
        final boolean arm = "aarch64".equals(architecture) || "arm64".equals(architecture);
        if(!arm && !"amd64".equals(architecture) && !"x86_64".equals(architecture)) {
            return null;
        }
        if(appimage) {
            return arm ? "-aarch64.AppImage" : "-x86_64.AppImage";
        }
        if(deb) {
            return arm ? "_arm64.deb" : "_amd64.deb";
        }
        if(rpm) {
            return arm ? ".aarch64.rpm" : ".x86_64.rpm";
        }
        return null;
    }

    /**
     * GitHub answers the address of the latest release with a redirect to its page. Nothing but that answer is read. The
     * API is not used, because it only allows 60 requests in an hour from one address when not logged in, and that
     * address can be shared by many customers of an internet provider. Uses the proxy of the system when that is
     * switched on in the preferences. A file has the address of the page as its content.
     */
    static final class HttpFeed implements Feed {
        private static final int TIMEOUT_MILLIS = 15000;
        private static final int LIMIT_BYTES = 1 << 20;

        @Override
        public String read(final String url) throws IOException {
            final URL address;
            try {
                address = new URI(url).toURL();
            }
            catch(URISyntaxException | IllegalArgumentException e) {
                throw new IOException(String.format("Invalid address %s", url), e);
            }
            final URLConnection connection;
            if(address.getProtocol().startsWith("http")) {
                connection = address.openConnection(proxy(url));
            }
            else {
                connection = address.openConnection();
            }
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            if(connection instanceof HttpURLConnection http) {
                http.setRequestMethod("HEAD");
                http.setInstanceFollowRedirects(false);
                // Only the name and the version of the application
                http.setRequestProperty("User-Agent", String.format("Cyberduck/%s", Version.get()));
                try {
                    final int status = http.getResponseCode();
                    final String location = http.getHeaderField("Location");
                    if(status < 300 || status > 399 || StringUtils.isBlank(location)) {
                        throw new IOException(String.format("Status %d", status));
                    }
                    return location;
                }
                finally {
                    http.disconnect();
                }
            }
            try(InputStream in = connection.getInputStream()) {
                return new String(in.readNBytes(LIMIT_BYTES), StandardCharsets.UTF_8);
            }
        }

        private static Proxy proxy(final String url) {
            final ch.cyberduck.core.proxy.Proxy found = ProxyFactory.get().find(url);
            if(null == found || StringUtils.isBlank(found.getHostname())) {
                return Proxy.NO_PROXY;
            }
            switch(found.getType()) {
                case HTTP:
                case HTTPS:
                    return new Proxy(Proxy.Type.HTTP, new InetSocketAddress(found.getHostname(), found.getPort()));
                case SOCKS:
                    return new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(found.getHostname(), found.getPort()));
                default:
                    return Proxy.NO_PROXY;
            }
        }
    }
}
