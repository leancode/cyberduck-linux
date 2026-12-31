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

import org.apache.commons.lang3.StringUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A published build of this application
 *
 * @param version  Version of the packages, for example 9.8.0.47329
 * @param revision Build number, the last part of the version
 * @param page     Address of the page of the release
 * @param file     Name of the package for this computer or null when none was found
 * @param download Address of that package, or of the page of the release when none was found
 */
public record Release(String version, long revision, String page, String file, String download) {

    /**
     * Name of a release of this application. The last number is the build number.
     */
    private static final Pattern TAG = Pattern.compile("linux-v(\\d+(?:\\.\\d+)*\\.(\\d+))");

    /**
     * The packages are named after the version, so the address of the page is all that has to be known. Every release has
     * the packages for all computers, because it is only published when all of them were built.
     *
     * @param address Address of the page of the release
     * @param site    Address of the repository. Addresses that are not below its releases are never used.
     * @param suffix  End of the name of the package for this computer, for example _amd64.deb, or null when not known
     * @return Null when the address is not the one of a release of this application
     */
    static Release parse(final String address, final String site, final String suffix) {
        if(StringUtils.isBlank(address) || StringUtils.isBlank(site)) {
            return null;
        }
        final String page = address.trim();
        final String pages = String.format("%s/releases/tag/", site);
        if(!page.startsWith(pages)) {
            return null;
        }
        final Matcher tag = TAG.matcher(page.substring(pages.length()));
        if(!tag.matches()) {
            return null;
        }
        final long revision = revision(tag.group(2));
        if(revision < 0L) {
            return null;
        }
        final String version = tag.group(1);
        final String file = file(version, suffix);
        return new Release(version, revision, page, file,
            null == file ? page : String.format("%s/releases/download/%s/%s", site, tag.group(), file));
    }

    /**
     * @return Name of the package or null when none of that kind is published
     */
    private static String file(final String version, final String suffix) {
        if(null == suffix) {
            return null;
        }
        return switch(suffix) {
            case "_amd64.deb", "_arm64.deb" -> String.format("cyberduck_%s%s", version, suffix);
            case ".x86_64.rpm", ".aarch64.rpm" -> String.format("cyberduck-%s-1%s", version, suffix);
            case "-x86_64.AppImage", "-aarch64.AppImage" -> String.format("cyberduck-%s%s", version, suffix);
            default -> null;
        };
    }

    /**
     * @param text Build number
     * @return -1 when it is not a number
     */
    static long revision(final String text) {
        try {
            return Long.parseLong(StringUtils.trimToEmpty(text));
        }
        catch(NumberFormatException e) {
            return -1L;
        }
    }

    /**
     * @param current Build number of the running application
     */
    public boolean isNewerThan(final String current) {
        return revision > revision(current);
    }
}
