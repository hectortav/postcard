package io.postcard.desktop;

import java.util.List;

/**
 * The tray menu as data: the labels, their order, and the action each one runs.
 *
 * <p>Split out of {@link SystemTrayController} so the menu is specified in one place
 * that can be tested without a display. A {@link java.awt.PopupMenu} cannot even be
 * constructed in a headless JVM -- {@link java.awt.MenuComponent}'s constructor calls
 * {@link java.awt.GraphicsEnvironment#checkHeadless()} -- so the controller that turns
 * this into AWT objects is a shell over the windowing layer, like the embedded
 * dashboard and the webview, and is excluded from the coverage gate.
 *
 * <p>This class holds no AWT type at all: the actions are supplied by the caller, so
 * the menu can be checked on a build machine with no screen.
 */
public final class TrayMenu {

    /** One row of the menu. */
    public sealed interface Entry {
        /** A row that runs an action when it is chosen. */
        record Item(String label, Runnable action) implements Entry {}

        /** The rule that separates the items. */
        record Separator() implements Entry {}
    }

    private TrayMenu() {}

    /**
     * The menu, in the order it is shown.
     *
     * @param onOpen run by "Open Dashboard"
     * @param onCopy run by "Copy Local URL"
     * @param onQuit run by "Quit"
     */
    public static List<Entry> entries(Runnable onOpen, Runnable onCopy, Runnable onQuit) {
        return List.of(
            new Entry.Item("Open Dashboard", onOpen),
            new Entry.Item("Copy Local URL", onCopy),
            new Entry.Separator(),
            new Entry.Item("Quit", onQuit));
    }
}
