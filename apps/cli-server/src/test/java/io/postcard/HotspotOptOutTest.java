package io.postcard;

import io.postcard.net.HotspotInstructions;
import io.postcard.net.HotspotLauncher;
import io.postcard.server.PostcardOptions;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The hotspot fallback is the one branch of postcard that changes the machine: when no
 * LAN address can be found it shells out to {@code sudo nmcli} and turns the host's Wi-Fi
 * into a hotspot. That is a reasonable thing to try, and it is not a reasonable thing to
 * be unable to refuse.
 *
 * <p>These tests pin the refusal: {@code --no-hotspot} has to be a real flag, and with it
 * the launcher must not be called at all -- not called and then ignored, which would still
 * leave a hotspot behind on the user's network.
 */
class HotspotOptOutTest {

    @Test
    void noHotspotIsARealOption() {
        assertNotNull(new CommandLine(new PostcardOptions()).getCommandSpec().findOption("--no-hotspot"),
            "--no-hotspot must be a real option");
    }

    @Test
    void noHotspotIsAcceptedAndTurnsTheFallbackOff() {
        var opts = new PostcardOptions();
        assertTrue(opts.hotspotAllowed(), "the hotspot fallback is on unless it is refused");
        new CommandLine(opts).parseArgs("--no-hotspot");
        assertFalse(opts.hotspotAllowed(), "--no-hotspot must turn the hotspot fallback off");
    }

    @Test
    void theLauncherIsNeverCalledWhenTheHotspotIsRefused() {
        var opts = new PostcardOptions();
        opts.noHotspot = true;
        var called = new AtomicBoolean(false);
        var result = Main.attemptHotspot(opts, () -> {
            called.set(true);
            return new HotspotLauncher.Result(null, null);
        });
        assertNull(result);
        assertFalse(called.get(), "the hotspot launcher must not even be reached when it is refused");
    }

    @Test
    void theLauncherIsCalledWhenTheHotspotIsAllowed() {
        var opts = new PostcardOptions();
        var called = new AtomicBoolean(false);
        var expected = new HotspotLauncher.Result(null, null);
        var result = Main.attemptHotspot(opts, () -> {
            called.set(true);
            return expected;
        });
        assertTrue(called.get(), "without --no-hotspot the launcher must still run");
        assertSame(expected, result);
    }

    @Test
    void theRefusalIsNamedInTheMessage() {
        // The user has to be told why nothing happened, and which flag decided it.
        var message = Main.noInterfaceMessage(true, null);
        assertTrue(message.contains("--no-hotspot"), "the message must name the flag that caused it");
    }

    @Test
    void aFailedHotspotLeavesItsOwnInstructions() {
        var message = Main.noInterfaceMessage(false,
            new HotspotLauncher.Result(null, new HotspotInstructions("install nmcli first")));
        assertTrue(message.contains("nmcli"), "the launcher's own instructions must reach the user");
    }

    @Test
    void everyPathNamesTheWayOut() {
        // The launcher ran and failed, so its own instructions are printed. The user is
        // still on a machine with no usable address, and naming one themselves is the
        // one thing that always works -- so it is named here too.
        var message = Main.noInterfaceMessage(false,
            new HotspotLauncher.Result(null, new HotspotInstructions("Hotspot creation failed.")));
        assertTrue(message.contains("--host"), "every path must name --host");
    }

    @Test
    void withoutAHotspotTheMessageStillSaysHowToNameAnAddress() {
        // Two ways out when there is no LAN address: connect one, or name one.
        var message = Main.noInterfaceMessage(false, null);
        assertTrue(message.contains("--host"), "the user needs a way out");
    }
}
