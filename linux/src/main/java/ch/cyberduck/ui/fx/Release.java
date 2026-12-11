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

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

/**
 * A published build of this application, as the repository describes its latest release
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
     * @param json   Description of a release as returned by GitHub
     * @param site   Address of the repository. Addresses that are not below its releases are never used.
     * @param suffix End of the name of the package for this computer, for example _amd64.deb, or null when not known
     * @return Null when the text does not describe a release of this application
     */
    static Release parse(final String json, final String site, final String suffix) {
        if(StringUtils.isBlank(json) || StringUtils.isBlank(site)) {
            return null;
        }
        try {
            final JsonElement root = JsonParser.parseString(json);
            if(!root.isJsonObject()) {
                return null;
            }
            final JsonObject release = root.getAsJsonObject();
            final Matcher tag = TAG.matcher(string(release, "tag_name"));
            if(!tag.matches()) {
                return null;
            }
            final String releases = String.format("%s/releases/", site);
            String page = string(release, "html_url");
            if(!page.startsWith(releases)) {
                page = String.format("%stag/%s", releases, tag.group());
            }
            String file = null;
            String download = page;
            final JsonElement assets = release.get("assets");
            if(suffix != null && assets != null && assets.isJsonArray()) {
                for(JsonElement element : assets.getAsJsonArray()) {
                    if(!element.isJsonObject()) {
                        continue;
                    }
                    final String name = string(element.getAsJsonObject(), "name");
                    final String address = string(element.getAsJsonObject(), "browser_download_url");
                    if(name.endsWith(suffix) && address.startsWith(String.format("%sdownload/", releases))) {
                        file = name;
                        download = address;
                        break;
                    }
                }
            }
            return new Release(tag.group(1), Long.parseLong(tag.group(2)), page, file, download);
        }
        catch(JsonParseException | IllegalStateException | NumberFormatException e) {
            return null;
        }
    }

    private static String string(final JsonObject object, final String name) {
        final JsonElement value = object.get(name);
        if(null == value || !value.isJsonPrimitive()) {
            return StringUtils.EMPTY;
        }
        return value.getAsString();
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
