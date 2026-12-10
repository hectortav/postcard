package io.postcard.desktop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.desktop.QuitHandler;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * What the desktop integration does, without the desktop.
 *
 * <p>Split out of {@link DesktopIntegration} so the behaviour is testable where the
 * desktop is not. The runner that enforces the coverage gate is headless, and
 * {@link java.awt.Desktop} cannot be used there at all, so a handler that was
 * registered inside the platform call could never be executed on CI.
 *
 * <p>Nothing here touches AWT: the platform registration is the shell, this is the
 * behaviour, and the shell is excluded from the coverage gate while this class is
 * covered on every machine.
 */
public final class DesktopActions {

    private static final Logger log = LoggerFactory.getLogger(DesktopActions.class);

    private DesktopActions() {}

    /**
     * The action to run when the app is reopened.
     *
     * <p>A failing opener is swallowed -- a browser that refuses to launch must never
     * take down a running file server.
     */
    public static Runnable reopenAction(String url, Consumer<String> opener) {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(opener, "opener");
        return () -> {
            log.info("postcard: reopened, re-opening {}", io.postcard.util.Urls.redactFragment(url));
            try {
                opener.accept(url);
            } catch (RuntimeException e) {
                log.info("postcard: reopen could not open a browser ({})", e.getMessage());
            }
        };
    }

    /**
     * The handler the platform calls when the user quits the app.
     *
     * <p>Without this, AWT answers the Apple Event with its default handler, which calls
     * {@code System.exit} on the AppKit thread. That skips the quit sequence entirely:
     * the server never drains, the window is never torn down in order, and exiting from
     * that thread while a full NSApplication is running is the shape that hangs. Cancelling
     * the platform quit and running {@code quit} instead keeps one path out of the process.
     */
    public static QuitHandler quitHandler(Runnable quit) {
        Objects.requireNonNull(quit, "quit");
        return (e, response) -> {
            log.info("postcard: quit requested by the desktop");
            try {
                quit.run();
            } finally {
                // postcard ends the process itself, once the teardown is done.
                response.cancelQuit();
            }
        };
    }
}
