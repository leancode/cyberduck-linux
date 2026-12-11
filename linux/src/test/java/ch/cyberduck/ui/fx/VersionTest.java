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
import static org.junit.Assert.assertNull;

public class VersionTest {

    @Test
    public void testFormatBuildBetweenReleases() {
        assertEquals("9.8.0.47329", Version.format("9.8.0-SNAPSHOT", "47329"));
    }

    @Test
    public void testFormatRelease() {
        assertEquals("9.8.0.47329", Version.format("9.8.0", "47329"));
    }

    @Test
    public void testFormatWithoutBuildNumber() {
        assertEquals("9.8.0", Version.format("9.8.0-SNAPSHOT", null));
        assertEquals("9.8.0", Version.format("9.8.0", ""));
    }

    @Test
    public void testFormatNotStartedFromPackage() {
        assertNull(Version.format(null, null));
    }
}
