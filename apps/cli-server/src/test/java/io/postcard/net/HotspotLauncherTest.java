package io.postcard.net;

import org.junit.jupiter.api.Test;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Covers the Linux-only hotspot launcher contract:
 *  - non-Linux hosts return null (we don't try to launch on macOS/Windows),
 *  - missing nmcli returns manual-instructions only (no auto-launch).
 *
 * <p>Note: `java.lang.Process` is `final` in JDK 21 and Mockito 5.x without
 * the inline mock-maker cannot mock final classes. The brief's `mock(Process.class)`
 * pattern therefore uses a real `ProcessBuilder` instead: `true` exits 0,
 * `false` exits 1, and `waitFor(timeout, unit)` works on the real process.
 * The contract (return a `Process` whose `waitFor` / `exitValue` the launcher
 * can read) is identical; only the construction site is real.
 */
class HotspotLauncherTest {

    /**
     * Build a real {@link Process} that exits with the given code. `true` and
     * `false` are POSIX no-op commands with deterministic exit codes (0 / 1),
     * and are present on macOS and Linux dev hosts. The test only cares about
     * `waitFor(timeout, unit)` and `exitValue()`; stdin/stdout are unused.
     *
     * <p>Wrapped to throw {@link RuntimeException} (via {@link UncheckedIOException})
     * so the runner lambda can be a plain {@link Function} without a `throws`
     * clause, matching the production runner signature.
     */
    static Process fakeProcess(int exitValue) {
        String cmd = exitValue == 0 ? "true" : "false";
        try {
            return new ProcessBuilder(cmd).redirectErrorStream(true).start();
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void nullOnNonLinux() {
        var orig = System.getProperty("os.name");
        System.setProperty("os.name", "Mac OS X");
        try {
            assertNull(HotspotLauncher.attempt());
        } finally {
            System.setProperty("os.name", orig);
        }
    }

    @Test
    void nmcliMissingReturnsInstructions() {
        var orig = System.getProperty("os.name");
        System.setProperty("os.name", "Linux");
        try {
            Process whichFails = fakeProcess(1);
            Process okProcess = fakeProcess(0);
            Function<String[], Process> runner = cmd -> cmd[0].equals("which") ? whichFails : okProcess;
            var r = HotspotLauncher.attempt(runner);
            assertNotNull(r);
            assertNull(r.interfaceIp());
            assertNotNull(r.instructions().text());
            assertTrue(r.instructions().text().toLowerCase().contains("nmcli"),
                    "instructions must mention nmcli so the user knows what to install");
        } finally {
            System.setProperty("os.name", orig);
        }
    }

    @Test
    void theHotspotCommandIsTheOneThatIsExpected() {
        // The command runs as root, with -n so it never waits for a password prompt on
        // somebody's screen, and it names the interface it is using.
        var orig = System.getProperty("os.name");
        System.setProperty("os.name", "Linux");
        try {
            var seen = new java.util.ArrayList<String[]>();
            Function<String[], Process> runner = cmd -> { seen.add(cmd); return fakeProcess(0); };
            var r = HotspotLauncher.attempt(runner);
            assertNotNull(r);
            assertEquals(2, seen.size(), "which nmcli, then the hotspot itself");
            var hotspot = seen.get(1);
            assertEquals("sudo", hotspot[0]);
            assertEquals("-n", hotspot[1]);
            assertEquals("nmcli", hotspot[2]);
            assertEquals("ifname", hotspot[6]);
            assertEquals("ssid", hotspot[8]);
            assertEquals("password", hotspot[10]);
            assertTrue(hotspot[9].startsWith("postcard-"), "the network it creates is named for the app");
            assertFalse(hotspot[7].isBlank(), "the command has to name the interface it uses");
            assertTrue(r.instructions().text().contains("To tear down later"),
                "postcard never tears the hotspot down itself, so it has to say how");
        } finally {
            System.setProperty("os.name", orig);
        }
    }

    @Test
    void everyPlatformIsToldHowToTakeOver() {
        // Whatever the machine runs, the way out has to be named: --host. A message
        // that only explains the machine's own hotspot leaves a user on a network with
        // no second device on it with nothing to do.
        for (var os : new String[] {"Mac OS X", "Windows 11", "Linux", "SunOS"}) {
            var orig = System.getProperty("os.name");
            System.setProperty("os.name", os);
            try {
                assertTrue(HotspotLauncher.unsupportedPlatformSteps().text().contains("--host"),
                    "the message must name --host on " + os);
            } finally {
                System.setProperty("os.name", orig);
            }
        }
    }

    @Test
    void macOsIsToldHowToShareItsConnection() {
        // macOS has no command for it, so the steps have to be the ones the system
        // actually has.
        var orig = System.getProperty("os.name");
        System.setProperty("os.name", "Mac OS X");
        try {
            assertTrue(HotspotLauncher.unsupportedPlatformSteps().text().contains("Internet Sharing"),
                "macOS shares a connection through Internet Sharing");
        } finally {
            System.setProperty("os.name", orig);
        }
    }

    @Test
    void windowsIsToldHowToShareItsConnection() {
        var orig = System.getProperty("os.name");
        System.setProperty("os.name", "Windows 11");
        try {
            assertTrue(HotspotLauncher.unsupportedPlatformSteps().text().contains("Mobile hotspot"),
                "Windows shares a connection through Mobile hotspot");
        } finally {
            System.setProperty("os.name", orig);
        }
    }
}
