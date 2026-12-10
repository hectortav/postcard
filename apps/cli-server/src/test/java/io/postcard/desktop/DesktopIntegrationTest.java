package io.postcard.desktop;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link DesktopIntegration}.
 *
 * <p>Only the shell is left here: registering with the platform needs a desktop, so
 * these tests can only assert that the call answers without throwing. The behaviour
 * it registers is in {@link DesktopActions} and is tested there.
 */
class DesktopIntegrationTest {

    @Test void installReopenHandlerReportsWhetherThePlatformSupportsIt() {
        // macOS supports APP_EVENT_REOPENED; headless CI and Linux do not. Either
        // way this must answer without throwing, so Main can call it unguarded.
        assertDoesNotThrow(() -> DesktopIntegration.installReopenHandler("http://127.0.0.1:1/", u -> {}));
    }

    @Test void installQuitHandlerReportsWhetherThePlatformSupportsIt() {
        // Same contract as the reopen handler: answer on every platform, never throw, so
        // Main can call it unguarded during tray setup.
        assertDoesNotThrow(() -> DesktopIntegration.installQuitHandler(() -> {}));
    }

    @Test void installQuitHandlerRejectsANullAction() {
        assertThrows(NullPointerException.class, () -> DesktopIntegration.installQuitHandler(null));
    }
}
