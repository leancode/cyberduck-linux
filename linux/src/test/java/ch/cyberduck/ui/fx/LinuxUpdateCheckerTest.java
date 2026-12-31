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

import ch.cyberduck.core.preferences.Preferences;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Compares the running build with a release that is given to the checker. Nothing is asked from the network.
 */
public class LinuxUpdateCheckerTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    /**
     * @param revision Build number of the running application
     */
    private Preferences preferences(final String revision) throws Exception {
        final LinuxApplicationPreferences preferences = new LinuxApplicationPreferences(folder.newFolder().toPath().resolve("cyberduck.properties"));
        preferences.setFactories();
        preferences.setDefaults();
        preferences.load();
        preferences.setProperty("application.revision", revision);
        return preferences;
    }

    @Test
    public void testAvailable() throws Exception {
        final Preferences preferences = this.preferences("47329");
        final AtomicReference<String> asked = new AtomicReference<>();
        final LinuxUpdateChecker checker = new LinuxUpdateChecker(new HeadlessController(), preferences, url -> {
            asked.set(url);
            return ReleaseTest.page("9.8.0.47400");
        }, "_amd64.deb");
        final long before = System.currentTimeMillis();
        final LinuxUpdateChecker.Result result = checker.lookup();
        assertEquals(LinuxUpdateChecker.Status.available, result.status());
        assertEquals("9.8.0.47400", result.release().version());
        assertEquals("cyberduck_9.8.0.47400_amd64.deb", result.release().file());
        assertEquals("https://github.com/leancode/cyberduck-linux/releases/latest", asked.get());
        // When the last check was made
        assertTrue(preferences.getLong("update.check.timestamp") >= before);
    }

    @Test
    public void testCurrent() throws Exception {
        final LinuxUpdateChecker same = new LinuxUpdateChecker(new HeadlessController(), this.preferences("47400"),
            url -> ReleaseTest.page("9.8.0.47400"), "_amd64.deb");
        assertEquals(LinuxUpdateChecker.Status.current, same.lookup().status());
        // A build that is not published yet
        final LinuxUpdateChecker ahead = new LinuxUpdateChecker(new HeadlessController(), this.preferences("47401"),
            url -> ReleaseTest.page("9.8.0.47400"), "_amd64.deb");
        assertEquals(LinuxUpdateChecker.Status.current, ahead.lookup().status());
    }

    @Test
    public void testFailed() throws Exception {
        final LinuxUpdateChecker offline = new LinuxUpdateChecker(new HeadlessController(), this.preferences("47329"), url -> {
            throw new IOException("No route to host");
        }, "_amd64.deb");
        assertEquals(LinuxUpdateChecker.Status.failed, offline.lookup().status());
        assertNull(offline.lookup().release());
        final LinuxUpdateChecker without = new LinuxUpdateChecker(new HeadlessController(), this.preferences("47329"),
            url -> "https://github.com/leancode/cyberduck-linux/releases", "_amd64.deb");
        assertEquals(LinuxUpdateChecker.Status.failed, without.lookup().status());
    }

    @Test
    public void testFailureIsRemembered() throws Exception {
        final Preferences preferences = this.preferences("47329");
        final AtomicReference<String> answer = new AtomicReference<>();
        final LinuxUpdateChecker checker = new LinuxUpdateChecker(new HeadlessController(), preferences, url -> {
            if(null == answer.get()) {
                throw new IOException("Status 403");
            }
            return answer.get();
        }, "_amd64.deb");
        assertNull(preferences.getProperty(LinuxUpdateChecker.FAILED));
        checker.lookup();
        assertEquals(preferences.getLong("update.check.timestamp"), preferences.getLong(LinuxUpdateChecker.FAILED));
        // Until a check is answered
        answer.set(ReleaseTest.page("9.8.0.47329"));
        assertEquals(LinuxUpdateChecker.Status.current, checker.lookup().status());
        assertNull(preferences.getProperty(LinuxUpdateChecker.FAILED));
    }

    @Test
    public void testFailedWithoutAddress() throws Exception {
        final Preferences preferences = this.preferences("47329");
        // No builds of that kind are published for Linux
        preferences.setProperty("update.feed", "beta");
        final LinuxUpdateChecker checker = new LinuxUpdateChecker(new HeadlessController(), preferences,
            url -> ReleaseTest.page("9.8.0.47400"), "_amd64.deb");
        assertEquals(LinuxUpdateChecker.Status.failed, checker.lookup().status());
    }

    @Test(timeout = 30000L)
    public void testListenerIsTold() throws Exception {
        final LinuxUpdateChecker checker = new LinuxUpdateChecker(new HeadlessController(), this.preferences("47329"),
            url -> ReleaseTest.page("9.8.0.47400"), null);
        final AtomicReference<LinuxUpdateChecker.Result> found = new AtomicReference<>();
        final AtomicReference<Boolean> quiet = new AtomicReference<>();
        final CountDownLatch done = new CountDownLatch(1);
        checker.addListener((result, background) -> {
            found.set(result);
            quiet.set(background);
            done.countDown();
        });
        checker.check(false);
        assertTrue(done.await(20, TimeUnit.SECONDS));
        assertEquals(LinuxUpdateChecker.Status.available, found.get().status());
        // Asked for by the user
        assertFalse(quiet.get());
        // Not installed from a package: the page of the release
        assertEquals(found.get().release().page(), found.get().release().download());
    }

    @Test(timeout = 30000L)
    public void testListenerIsToldInBackground() throws Exception {
        final LinuxUpdateChecker checker = new LinuxUpdateChecker(new HeadlessController(), this.preferences("47400"),
            url -> ReleaseTest.page("9.8.0.47400"), null);
        final AtomicReference<Boolean> quiet = new AtomicReference<>();
        final CountDownLatch done = new CountDownLatch(1);
        checker.addListener((result, background) -> {
            quiet.set(background);
            done.countDown();
        });
        checker.check(true);
        assertTrue(done.await(20, TimeUnit.SECONDS));
        assertTrue(quiet.get());
    }

    @Test
    public void testPackageSuffix() {
        assertEquals("_amd64.deb", LinuxUpdateChecker.packageSuffix("amd64", false, true, false));
        assertEquals("_arm64.deb", LinuxUpdateChecker.packageSuffix("aarch64", false, true, false));
        assertEquals(".x86_64.rpm", LinuxUpdateChecker.packageSuffix("amd64", false, false, true));
        assertEquals(".aarch64.rpm", LinuxUpdateChecker.packageSuffix("aarch64", false, false, true));
        // A Debian system that also has the rpm tool
        assertEquals("_amd64.deb", LinuxUpdateChecker.packageSuffix("amd64", false, true, true));
        // An AppImage on a system that also has the package
        assertEquals("-x86_64.AppImage", LinuxUpdateChecker.packageSuffix("amd64", true, true, false));
        assertEquals("-aarch64.AppImage", LinuxUpdateChecker.packageSuffix("aarch64", true, false, true));
        assertNull(LinuxUpdateChecker.packageSuffix("riscv64", true, false, false));
        // Not installed from a package
        assertNull(LinuxUpdateChecker.packageSuffix("amd64", false, false, false));
        // No packages for this processor
        assertNull(LinuxUpdateChecker.packageSuffix("riscv64", false, true, false));
        assertNull(LinuxUpdateChecker.packageSuffix(null, false, true, false));
    }

    @Test
    public void testAppImage() {
        assertTrue(LinuxUpdateChecker.isAppImage("/home/u/cyberduck.AppImage", "/tmp/.mount_cyberdAbC", "/tmp/.mount_cyberdAbC/usr/lib/cyberduck/lib/runtime"));
        assertFalse(LinuxUpdateChecker.isAppImage(null, null, "/opt/cyberduck/lib/runtime"));
        // Installed from a package and started from another program that is an AppImage
        assertFalse(LinuxUpdateChecker.isAppImage("/home/u/terminal.AppImage", "/tmp/.mount_termXyZ", "/opt/cyberduck/lib/runtime"));
        assertFalse(LinuxUpdateChecker.isAppImage("/home/u/terminal.AppImage", "/tmp/.mount_term", "/tmp/.mount_termXyZ/lib/runtime"));
    }

    @Test
    public void testFeedReadsFile() throws Exception {
        final java.nio.file.Path file = folder.newFile("latest.txt").toPath();
        java.nio.file.Files.writeString(file, ReleaseTest.page("9.8.0.47400"));
        assertEquals(ReleaseTest.page("9.8.0.47400"), new LinuxUpdateChecker.HttpFeed().read(file.toUri().toString()));
    }

    @Test(expected = IOException.class)
    public void testFeedInvalidAddress() throws Exception {
        new LinuxUpdateChecker.HttpFeed().read("not an address");
    }

    @Test(timeout = 30000L)
    public void testFeedReadsRedirect() throws Exception {
        final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        final List<String> requests = new CopyOnWriteArrayList<>();
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            switch(exchange.getRequestURI().getPath()) {
                case "/latest":
                    exchange.getResponseHeaders().add("Location", ReleaseTest.page("9.8.0.47400"));
                    exchange.sendResponseHeaders(302, -1);
                    break;
                case "/limited":
                    exchange.sendResponseHeaders(403, -1);
                    break;
                default:
                    exchange.sendResponseHeaders(200, -1);
                    break;
            }
            exchange.close();
        });
        server.start();
        try {
            final String site = String.format("http://%s:%d", server.getAddress().getAddress().getHostAddress(), server.getAddress().getPort());
            final LinuxUpdateChecker.HttpFeed feed = new LinuxUpdateChecker.HttpFeed();
            assertEquals(ReleaseTest.page("9.8.0.47400"), feed.read(site + "/latest"));
            // Only the answer is read and the redirect is not followed
            assertEquals(List.of("HEAD /latest"), requests);
            assertEquals("Status 403", assertThrows(IOException.class, () -> feed.read(site + "/limited")).getMessage());
            assertEquals("Status 200", assertThrows(IOException.class, () -> feed.read(site + "/page")).getMessage());
        }
        finally {
            server.stop(0);
        }
    }
}
