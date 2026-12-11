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
import ch.cyberduck.core.preferences.PreferencesFactory;

import org.apache.commons.lang3.StringUtils;

public final class Version {

    private Version() {
        //
    }

    /**
     * @return Application version with the build number, as in the name of the package
     */
    public static String get() {
        final Preferences preferences = PreferencesFactory.get();
        return format(preferences.getProperty("application.version"), preferences.getProperty("application.revision"));
    }

    /**
     * @param version  Version of the project, for example 9.8.0-SNAPSHOT
     * @param revision Build number. May be missing when not started from a package.
     * @return Version of the package, for example 9.8.0.47329
     */
    static String format(final String version, final String revision) {
        if(StringUtils.isBlank(version)) {
            return version;
        }
        // Builds between two releases of the project carry this suffix. The build number tells them apart.
        final String release = StringUtils.removeEnd(version, "-SNAPSHOT");
        if(StringUtils.isBlank(revision)) {
            return release;
        }
        return String.format("%s.%s", release, revision);
    }
}
