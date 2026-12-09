package io.postcard.net;

import java.io.IOException;
import java.net.Inet4Address;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public final class HotspotLauncher {
    public record Result(Inet4Address interfaceIp, HotspotInstructions instructions) {}
    private static final String ALPHA = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RNG = new SecureRandom();

    public static Result attempt() { return attempt(HotspotLauncher::runProcess); }

    /**
     * What to tell the user on a platform where the launcher cannot run.
     *
     * <p>macOS and Windows have no command for turning the machine into a hotspot, and
     * neither is it something postcard should do to a machine behind the user's back:
     * it reconfigures the network. So on those platforms the fallback is the manual
     * route, spelled out for the platform in front of us, plus the flag that lets the
     * user name an address themselves.
     */
    public static HotspotInstructions unsupportedPlatformSteps() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("mac")) {
            return new HotspotInstructions(
                "postcard: no usable LAN address found.\n"
              + "  macOS cannot be told to make a hotspot, so it has to be done by hand:\n"
              + "    System Settings > General > Sharing > Internet Sharing,\n"
              + "  then start postcard again with --host <the shared address>.\n"
              + "  Or connect to Wi-Fi, or name an address yourself with --host <addr>.");
        }
        if (os.contains("windows")) {
            return new HotspotInstructions(
                "postcard: no usable LAN address found.\n"
              + "  This Windows host can share its connection by hand:\n"
              + "    Settings > Network & internet > Mobile hotspot,\n"
              + "  then start postcard again with --host <the shared address>.\n"
              + "  Or connect to Wi-Fi, or name an address yourself with --host <addr>.");
        }
        return new HotspotInstructions(
            "postcard: no usable LAN address found.\n"
          + "  Connect to Wi-Fi or Ethernet, or name an address yourself with --host <addr>.");
    }

    static Result attempt(Function<String[], Process> runner) {
        if (!System.getProperty("os.name", "").toLowerCase().contains("linux")) return null;
        if (!nmcliPresent(runner)) return new Result(null, new HotspotInstructions("nmcli not present. See §9 of the design spec for manual steps."));
        String ssid = "postcard-" + random(6);
        String pw = random(12);
        var iface = pickInterface();
        if (iface == null) return new Result(null, new HotspotInstructions("No usable Wi-Fi interface found."));
        var cmd = new String[]{"sudo", "-n", "nmcli", "device", "wifi", "hotspot", "ifname", iface, "ssid", ssid, "password", pw};
        Process p = runner.apply(cmd);
        boolean ok;
        try { ok = p.waitFor(15, TimeUnit.SECONDS) && p.exitValue() == 0; } catch (Exception e) { return new Result(null, new HotspotInstructions("Hotspot creation failed: " + e.getMessage())); }
        if (!ok) return new Result(null, new HotspotInstructions("Hotspot creation failed. See §9."));
        Inet4Address ip;
        try { ip = NetworkInterfaceSelector.selectPrimary(); }
        catch (java.net.SocketException e) { ip = null; }
        var note = new HotspotInstructions(String.format("Hotspot %s created. To tear down later: sudo nmcli connection down %s", ssid, ssid));
        return new Result(ip, note);
    }

    private static boolean nmcliPresent(Function<String[], Process> runner) {
        try { Process p = runner.apply(new String[]{"which", "nmcli"}); return p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0; }
        catch (Exception e) { return false; }
    }
    private static String pickInterface() {
        try {
            var en = java.net.NetworkInterface.getNetworkInterfaces();
            while (en.hasMoreElements()) {
                var ni = en.nextElement();
                if (ni.isUp() && !ni.isLoopback() && !ni.isVirtual() && ni.getName().startsWith("wl")) return ni.getName();
            }
        } catch (Exception _) {}
        return "wlan0";
    }
    private static String random(int n) { var sb = new StringBuilder(); for (int i = 0; i < n; i++) sb.append(ALPHA.charAt(RNG.nextInt(ALPHA.length()))); return sb.toString(); }
    private static Process runProcess(String[] cmd) { try { return new ProcessBuilder(cmd).redirectErrorStream(true).start(); } catch (IOException e) { throw new RuntimeException(e); } }
    private HotspotLauncher() {}
}
