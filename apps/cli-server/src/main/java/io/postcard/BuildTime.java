package io.postcard;

/**
 * Facts about the build, frozen when the build was made.
 *
 * <p>The GraalVM native image is built without the desktop. The tray icon is AWT and
 * the dashboard window is a native webview: neither can exist in a native image, and
 * carrying them into one does not make it smaller, it makes it broken. The desktop
 * code is therefore compiled out of the image rather than carried into it and left to
 * fail at run time.
 *
 * <p>The flag is read while the image is built, so the branch it guards is dead code
 * inside the image. The desktop classes are never reached from it, and neither they
 * nor the windowing and Chromium stacks they pull in become part of the binary.
 *
 * <p>The JVM build reads the same flag and finds it unset, which is the point: the
 * desktop app and the native server are the same source, and they differ only in
 * whether this flag was set when they were built.
 */
public final class BuildTime {

    /**
     * True when this build has no desktop: the GraalVM native image.
     *
     * <p>Set with {@code -Dpostcard.no.desktop=true} at build time.
     */
    public static final boolean NO_DESKTOP = Boolean.getBoolean("postcard.no.desktop");

    private BuildTime() {}
}
