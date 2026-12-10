package io.postcard;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The helpers around {@code main}, which is otherwise only reachable by starting the
 * whole server. Each of these decides something that is hard to notice when it is
 * wrong: which port is bound, which platform's window is opened, and whether the
 * temporary share is cleaned up on the way out.
 */
class MainHelpersTest {

    @Test void theInnermostMessageIsTheOneThatIsUseful() {
        // A bind failure is wrapped several deep, and the useful part is at the bottom.
        var e = new IllegalStateException("outer", new RuntimeException("middle", new java.io.IOException("address already in use")));
        assertEquals("address already in use", Main.rootCauseMessage(e));
    }

    @Test void aCauseWithoutAMessageFallsBackToItsType() {
        var e = new IllegalStateException("outer", new RuntimeException());
        assertEquals("RuntimeException", Main.rootCauseMessage(e));
    }

    @Test void aMessageLessCauseFallsBackToItsTypeToo() {
        assertEquals("IllegalStateException", Main.rootCauseMessage(new IllegalStateException()));
    }

    @Test void autoMeansAnyFreePort() {
        assertEquals(0, Main.parsePortOrZero("auto"));
        assertEquals(0, Main.parsePortOrZero("AUTO"));
        assertEquals(8080, Main.parsePortOrZero("8080"));
    }

    @Test void aPortThatIsNotANumberIsRejected() {
        assertThrows(NumberFormatException.class, () -> Main.parsePortOrZero("eighty"));
    }

    @Test void macOsIsRecognisedByItsName() {
        var orig = System.getProperty("os.name");
        try {
            System.setProperty("os.name", "Mac OS X");
            assertTrue(Main.isMacOs());
            System.setProperty("os.name", "Linux");
            assertFalse(Main.isMacOs());
            System.setProperty("os.name", "Windows 11");
            assertFalse(Main.isMacOs());
        } finally {
            System.setProperty("os.name", orig);
        }
    }

    @Test void theTemporaryShareIsRemovedWithEverythingInIt() throws Exception {
        // The share is a directory with a file and a subdirectory in it; the walk has to
        // empty the directories before it can delete them.
        var root = Files.createTempDirectory("postcard-delete-");
        Files.writeString(root.resolve("a.txt"), "x");
        Files.createDirectories(root.resolve("sub"));
        Files.writeString(root.resolve("sub/b.txt"), "y");

        Main.deleteTree(root);

        assertFalse(Files.exists(root), "the share directory should be gone");
    }

    @Test void deletingSomethingThatIsNotThereIsNotAnError() throws Exception {
        // The teardown runs on every exit path, including one where the directory was
        // already removed; it must not throw on the way out.
        var root = Files.createTempDirectory("postcard-delete-");
        Files.delete(root);
        Main.deleteTree(root);
    }
}
