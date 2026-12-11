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

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ReleaseTest {

    static final String SITE = "https://github.com/leancode/cyberduck-linux";

    /**
     * @param version Version of the packages, for example 9.8.0.47400
     * @return The parts of the answer of GitHub that are read
     */
    static String json(final String version) {
        final String download = String.format("%s/releases/download/linux-v%s", SITE, version);
        return String.format("{\"tag_name\": \"linux-v%1$s\", \"draft\": false, \"html_url\": \"%2$s/releases/tag/linux-v%1$s\", \"assets\": ["
                + "{\"name\": \"SHA256SUMS\", \"size\": 430, \"browser_download_url\": \"%3$s/SHA256SUMS\"},"
                + "{\"name\": \"cyberduck-%1$s-1.aarch64.rpm\", \"browser_download_url\": \"%3$s/cyberduck-%1$s-1.aarch64.rpm\"},"
                + "{\"name\": \"cyberduck-%1$s-1.x86_64.rpm\", \"browser_download_url\": \"%3$s/cyberduck-%1$s-1.x86_64.rpm\"},"
                + "{\"name\": \"cyberduck_%1$s_amd64.deb\", \"browser_download_url\": \"%3$s/cyberduck_%1$s_amd64.deb\"},"
                + "{\"name\": \"cyberduck_%1$s_arm64.deb\", \"browser_download_url\": \"%3$s/cyberduck_%1$s_arm64.deb\"}]}",
            version, SITE, download);
    }

    @Test
    public void testParseDebian() {
        final Release release = Release.parse(json("9.8.0.47400"), SITE, "_amd64.deb");
        assertNotNull(release);
        assertEquals("9.8.0.47400", release.version());
        assertEquals(47400L, release.revision());
        assertEquals("https://github.com/leancode/cyberduck-linux/releases/tag/linux-v9.8.0.47400", release.page());
        assertEquals("cyberduck_9.8.0.47400_amd64.deb", release.file());
        assertEquals("https://github.com/leancode/cyberduck-linux/releases/download/linux-v9.8.0.47400/cyberduck_9.8.0.47400_amd64.deb", release.download());
    }

    @Test
    public void testParsePackageOfThisComputer() {
        assertEquals("cyberduck_9.8.0.47400_arm64.deb", Release.parse(json("9.8.0.47400"), SITE, "_arm64.deb").file());
        assertEquals("cyberduck-9.8.0.47400-1.x86_64.rpm", Release.parse(json("9.8.0.47400"), SITE, ".x86_64.rpm").file());
        assertEquals("cyberduck-9.8.0.47400-1.aarch64.rpm", Release.parse(json("9.8.0.47400"), SITE, ".aarch64.rpm").file());
    }

    @Test
    public void testParseWithoutPackage() {
        // Not installed from a package. The page of the release lists all of them.
        final Release release = Release.parse(json("9.8.0.47400"), SITE, null);
        assertNotNull(release);
        assertNull(release.file());
        assertEquals(release.page(), release.download());
        // No package of that kind in the release
        assertNull(Release.parse(json("9.8.0.47400"), SITE, ".pkg.tar.zst").file());
    }

    @Test
    public void testParseIgnoresAddressesOutsideOfTheRepository() {
        final String json = "{\"tag_name\": \"linux-v9.8.0.47400\", \"html_url\": \"https://example.net/releases/tag/linux-v9.8.0.47400\", \"assets\": ["
            + "{\"name\": \"cyberduck_9.8.0.47400_amd64.deb\", \"browser_download_url\": \"https://example.net/cyberduck_9.8.0.47400_amd64.deb\"}]}";
        final Release release = Release.parse(json, SITE, "_amd64.deb");
        assertNotNull(release);
        assertNull(release.file());
        assertEquals("https://github.com/leancode/cyberduck-linux/releases/tag/linux-v9.8.0.47400", release.page());
        assertEquals(release.page(), release.download());
    }

    @Test
    public void testParseNotARelease() {
        assertNull(Release.parse(null, SITE, "_amd64.deb"));
        assertNull(Release.parse("", SITE, "_amd64.deb"));
        assertNull(Release.parse("<html>Not found</html>", SITE, "_amd64.deb"));
        assertNull(Release.parse("[]", SITE, "_amd64.deb"));
        assertNull(Release.parse("{\"message\": \"Not Found\"}", SITE, "_amd64.deb"));
        // A release of the upstream project or a name with other text in it
        assertNull(Release.parse("{\"tag_name\": \"release-9-8-0\"}", SITE, "_amd64.deb"));
        assertNull(Release.parse("{\"tag_name\": \"linux-v9.8.0.47400/../..\"}", SITE, "_amd64.deb"));
        assertNull(Release.parse("{\"tag_name\": 47400}", SITE, "_amd64.deb"));
        assertNull(Release.parse("{\"tag_name\": \"linux-v9.8.0.999999999999999999999999\"}", SITE, "_amd64.deb"));
    }

    @Test
    public void testNewer() {
        final Release release = Release.parse(json("9.8.0.47400"), SITE, "_amd64.deb");
        assertTrue(release.isNewerThan("47329"));
        assertFalse(release.isNewerThan("47400"));
        assertFalse(release.isNewerThan("47401"));
        // The build number counts, not the version of the project
        assertTrue(Release.parse(json("9.7.9.47400"), SITE, null).isNewerThan("47329"));
        // Not started from a package
        assertTrue(release.isNewerThan(null));
        assertTrue(release.isNewerThan(""));
    }
}
