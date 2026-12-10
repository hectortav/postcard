package io.postcard.desktop;

import org.junit.jupiter.api.Test;

import java.awt.desktop.QuitHandler;
import java.awt.desktop.QuitResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class DesktopActionsTest {

    @Test void reopenActionOpensTheServerUrl() {
        List<String> opened = new ArrayList<>();
        DesktopActions.reopenAction("http://192.168.1.5:8080/", opened::add).run();
        assertEquals(List.of("http://192.168.1.5:8080/"), opened,
            "a dock/taskbar reopen must re-open the server URL");
    }

    @Test void reopenActionSurvivesAFailingOpener() {
        // A browser that refuses to launch must not take down the running server.
        Runnable action = DesktopActions.reopenAction("http://192.168.1.5:8080/", url -> {
            throw new RuntimeException("no browser");
        });
        assertDoesNotThrow(action::run);
    }

    @Test void reopenActionRejectsNulls() {
        assertThrows(NullPointerException.class,
            () -> DesktopActions.reopenAction(null, u -> {}));
        assertThrows(NullPointerException.class,
            () -> DesktopActions.reopenAction("http://127.0.0.1:1/", null));
    }

    @Test void quitHandlerRunsTheShutdownAndCancelsThePlatformQuit() {
        AtomicBoolean ran = new AtomicBoolean();
        AtomicBoolean cancelled = new AtomicBoolean();

        DesktopActions.quitHandler(() -> ran.set(true))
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

        QuitHandler handler = DesktopActions.quitHandler(() -> {
            throw new IllegalStateException("shutdown failed");
        });

        assertThrows(IllegalStateException.class, () -> handler.handleQuitRequestWith(null, new QuitResponse() {
            @Override public void cancelQuit() { cancelled.set(true); }
            @Override public void performQuit() { }
        }));
        assertTrue(cancelled.get(),
            "the platform quit must be cancelled even when the shutdown fails");
    }

    @Test void quitHandlerRejectsANullAction() {
        assertThrows(NullPointerException.class, () -> DesktopActions.quitHandler(null));
    }
}
