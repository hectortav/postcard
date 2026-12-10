package io.postcard.desktop;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link TrayMenu}.
 *
 * <p>The menu is data, so it can be checked on a build machine with no display --
 * which is the point of the split: the AWT menu that renders it cannot even be
 * constructed there.
 */
class TrayMenuTest {

    @Test void theMenuIsOpenCopySeparatorQuit() {
        List<TrayMenu.Entry> entries = TrayMenu.entries(() -> {}, () -> {}, () -> {});

        assertEquals(4, entries.size(), "the menu has four rows");
        assertEquals("Open Dashboard", labelOf(entries.get(0)));
        assertEquals("Copy Local URL", labelOf(entries.get(1)));
        assertTrue(entries.get(2) instanceof TrayMenu.Entry.Separator, "the third row is the rule");
        assertEquals("Quit", labelOf(entries.get(3)));
    }

    @Test void eachRowRunsTheActionItWasGiven() {
        List<String> ran = new ArrayList<>();

        List<TrayMenu.Entry> entries = TrayMenu.entries(
            () -> ran.add("open"), () -> ran.add("copy"), () -> ran.add("quit"));

        for (TrayMenu.Entry entry : entries) {
            if (entry instanceof TrayMenu.Entry.Item item) item.action().run();
        }

        assertEquals(List.of("open", "copy", "quit"), ran, "each item runs its own action");
    }

    private static String labelOf(TrayMenu.Entry entry) {
        assertTrue(entry instanceof TrayMenu.Entry.Item, "expected an item, got " + entry);
        return ((TrayMenu.Entry.Item) entry).label();
    }
}
