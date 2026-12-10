package io.postcard.desktop;

import org.junit.jupiter.api.Test;

import java.awt.desktop.QuitHandler;
import java.awt.desktop.QuitResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class DesktopIntegrationTest {

    @Test void reopenActionOpensTheServerUrl() {
        List<String> opened = new ArrayList<>();
        DesktopIntegration.reopenAction("http://192.168.1.5:8080/", opened::add).run();
        assertEquals(List.of("http://192.168.1.5:8080/"), opened,
            "a dock/taskbar reopen must re-open the server URL");
    }

    @Test void reopenActionSurvivesAFailingOpener() {
        // A browser that refuses to launch must not take down the running server.
        Runnable action = DesktopIntegration.reopenAction("http://192.168.1.5:8080/", url -> {
            throw new RuntimeException("no browser");
        });
        assertDoesNotThrow(action::run);
    }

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

    @Test void rejectsNullUrl() {
        assertThrows(NullPointerException.class,
            () -> DesktopIntegration.reopenAction(null, u -> {}));
    }

    // ---------------------------------------------------------------------
    // The quit handler, without a desktop.
    //
    // setQuitHandler is macOS-only, so on the headless CI runner the handler body
    // was never executed. The handler itself is a plain lambda over a QuitResponse,
    // which needs no display.
    // ---------------------------------------------------------------------

    @Test void quitHandlerRunsTheShutdownAndCancelsThePlatformQuit() {
        AtomicBoolean ran = new AtomicBoolean();
        AtomicBoolean cancelled = new AtomicBoolean();

        DesktopIntegration.quitHandler(() -> ran.set(true))
            .handleQuitRequestWith(null, new QuitResponse() {
                @Override public void cancelQuit() { cancelled.set(true); }
                @Override public void performQuit() { }
            });

        assertTrue(ran.get(), "the platform quit must run postcard's own shutdown");
        assertTrue(cancelled.get(),
            "the platform quit must be cancelled so postcard ends the process itself");
    }

    @Test void quitHandlerCancelsThePlatformQuitEvenWhenTheShutdownFails() {
        AtomicBoolean cancelled = new AtomicBoolean();

        QuitHandler handler = DesktopIntegration.quitHandler(() -> {
            throw new IllegalStateException("shutdown failed");
        });

        assertThrows(IllegalStateException.class, () -> handler.handleQuitRequestWith(null, new QuitResponse() {
            @Override public void cancelQuit() { cancelled.set(true); }
            @Override public void performQuit() { }
        }));
        assertTrue(cancelled.get(),
            "the platform quit must be cancelled even when the shutdown fails");
    }
}
