/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/UnitTests/JUnit5TestClass.java to edit this template
 */
package com.smartatm.desktop.updates;

import java.util.regex.Pattern;

/**
 *
 * @author styve-ndabo
 */

/** Numeric MSI product version, independent of Java or backend versions. */
public record MsiVersion(int major, int minor, int patch) implements Comparable<MsiVersion> {

    private static final Pattern FORMAT =
            Pattern.compile("(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,4})");

    public MsiVersion {
        if (major < 0 || major > 255 || minor < 0 || minor > 255 || patch < 0 || patch > 65535) {
            throw new IllegalArgumentException("MSI version out of range");
        }
    }

    public static MsiVersion parse(String version) {
        if (version == null) {
            throw new IllegalArgumentException("Version is required");
        }
        var matcher = FORMAT.matcher(version);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid MSI version");
        }
        return new MsiVersion(Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3)));
    }

    @Override
    public int compareTo(MsiVersion other) {
        int result = Integer.compare(major, other.major);
        if (result == 0) result = Integer.compare(minor, other.minor);
        if (result == 0) result = Integer.compare(patch, other.patch);
        return result;
    }

    @Override
    public String toString() {
        return major + "." + minor + "." + patch;
    }
}
