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
     * @return The address that GitHub redirects to from the address of the latest release
     */
    static String page(final String version) {
        return String.format("%s/releases/tag/linux-v%s", SITE, version);
    }

    @Test
    public void testParseDebian() {
        final Release release = Release.parse(page("9.8.0.47400"), SITE, "_amd64.deb");
        assertNotNull(release);
        assertEquals("9.8.0.47400", release.version());
        assertEquals(47400L, release.revision());
        assertEquals("https://github.com/leancode/cyberduck-linux/releases/tag/linux-v9.8.0.47400", release.page());
        assertEquals("cyberduck_9.8.0.47400_amd64.deb", release.file());
        assertEquals("https://github.com/leancode/cyberduck-linux/releases/download/linux-v9.8.0.47400/cyberduck_9.8.0.47400_amd64.deb", release.download());
    }

    @Test
    public void testParsePackageOfThisComputer() {
        assertEquals("cyberduck_9.8.0.47400_arm64.deb", Release.parse(page("9.8.0.47400"), SITE, "_arm64.deb").file());
        assertEquals("cyberduck-9.8.0.47400-1.x86_64.rpm", Release.parse(page("9.8.0.47400"), SITE, ".x86_64.rpm").file());
        assertEquals("cyberduck-9.8.0.47400-1.aarch64.rpm", Release.parse(page("9.8.0.47400"), SITE, ".aarch64.rpm").file());
        assertEquals("cyberduck-9.8.0.47400-x86_64.AppImage", Release.parse(page("9.8.0.47400"), SITE, "-x86_64.AppImage").file());
        assertEquals("cyberduck-9.8.0.47400-aarch64.AppImage", Release.parse(page("9.8.0.47400"), SITE, "-aarch64.AppImage").file());
    }

    @Test
    public void testParseWithoutPackage() {
        // Not installed from a package. The page of the release lists all of them.
        final Release release = Release.parse(page("9.8.0.47400"), SITE, null);
        assertNotNull(release);
        assertNull(release.file());
        assertEquals(release.page(), release.download());
        // No package of that kind is published
        assertNull(Release.parse(page("9.8.0.47400"), SITE, ".pkg.tar.zst").file());
    }

    @Test
    public void testParseIgnoresAddressesOutsideOfTheRepository() {
        assertNull(Release.parse("https://example.net/releases/tag/linux-v9.8.0.47400", SITE, "_amd64.deb"));
        assertNull(Release.parse("https://github.com/iterate-ch/cyberduck/releases/tag/linux-v9.8.0.47400", SITE, "_amd64.deb"));
        assertNull(Release.parse("http://github.com/leancode/cyberduck-linux/releases/tag/linux-v9.8.0.47400", SITE, "_amd64.deb"));
        assertNull(Release.parse("/leancode/cyberduck-linux/releases/tag/linux-v9.8.0.47400", SITE, "_amd64.deb"));
    }

    @Test
    public void testParseNotARelease() {
        assertNull(Release.parse(null, SITE, "_amd64.deb"));
        assertNull(Release.parse("", SITE, "_amd64.deb"));
        assertNull(Release.parse("<html>Not found</html>", SITE, "_amd64.deb"));
        // The answer when there is no release
        assertNull(Release.parse(SITE + "/releases", SITE, "_amd64.deb"));
        assertNull(Release.parse(SITE + "/releases/latest", SITE, "_amd64.deb"));
        // A release of the upstream project or a name with other text in it
        assertNull(Release.parse(SITE + "/releases/tag/release-9-8-0", SITE, "_amd64.deb"));
        assertNull(Release.parse(page("9.8.0.47400/../.."), SITE, "_amd64.deb"));
        assertNull(Release.parse(page("9.8.0.47400?a=b"), SITE, "_amd64.deb"));
        assertNull(Release.parse(page("9.8.0.999999999999999999999999"), SITE, "_amd64.deb"));
    }

    @Test
    public void testNewer() {
        final Release release = Release.parse(page("9.8.0.47400"), SITE, "_amd64.deb");
        assertTrue(release.isNewerThan("47329"));
        assertFalse(release.isNewerThan("47400"));
        assertFalse(release.isNewerThan("47401"));
        // The build number counts, not the version of the project
        assertTrue(Release.parse(page("9.7.9.47400"), SITE, null).isNewerThan("47329"));
        // Not started from a package
        assertTrue(release.isNewerThan(null));
        assertTrue(release.isNewerThan(""));
    }
}
