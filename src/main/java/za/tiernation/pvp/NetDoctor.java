package za.tiernation.pvp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * Lag help for a home-hosted server behind the relay.
 * 1. Finds where the lag is: it times the tunnel between this PC and the relay every 30 s, so a player's ping can be split into
 *    "their internet to the relay" and "the relay to this PC". /ping shows that split; the 5-minute usage line logs it.
 * 2. Sends less: players far from the host get a smaller chunk send distance (arenas are small), so teleports into matches and
 *    drills don't flood the home upload and hold up the hit and movement packets queued behind the chunks.
 */
final class NetDoctor {
    private final TierNationPvP plugin;
    private final String relay; private final int relayPort, arenaView, lobbyView; private final boolean trim;
    private volatile int tunnel = -1; // ms, round trip between this PC and the relay; -1 = unknown

    NetDoctor(TierNationPvP plugin) {
        this.plugin = plugin;
        var c = plugin.getConfig();
        relay = c.getString("network.relay", "10.66.0.1"); relayPort = c.getInt("network.relay-port", 22);
        trim = c.getBoolean("network.trim-view", true); arenaView = Math.clamp(c.getInt("network.arena-view", 5), 2, 32); lobbyView = Math.clamp(c.getInt("network.lobby-view", 6), 2, 32);
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::measure, 40, 600);
        Bukkit.getScheduler().runTaskTimer(plugin, this::trimViews, 100, 40);
    }

    /** One TCP handshake to the relay is one round trip (a refused port answers just as fast). */
    private void measure() {
        int best = Integer.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            long t = System.nanoTime();
            try (Socket s = new Socket()) { s.setTcpNoDelay(true); s.connect(new InetSocketAddress(relay, relayPort), 1500); }
            catch (ConnectException e) { /* refused still came back from the relay */ }
            catch (SocketTimeoutException e) { continue; }
            catch (Exception e) { continue; }
            best = (int) Math.min(best, (System.nanoTime() - t) / 1_000_000);
        }
        tunnel = best == Integer.MAX_VALUE ? -1 : best;
    }

    static boolean local(Player p) {
        var a = p.getAddress(); if (a == null) return false;
        InetAddress ip = a.getAddress();
        return ip.isLoopbackAddress() || (ip.isSiteLocalAddress() && !ip.getHostAddress().startsWith("10.66."));
    }

    private void trimViews() {
        if (!trim) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (local(p)) continue; // the host's own client has no upload to save
            int want = Math.min(plugin.session(p) != null ? arenaView : lobbyView, Bukkit.getViewDistance());
            try { if (p.getSendViewDistance() != want) p.setSendViewDistance(want); } catch (Throwable ignored) { return; }
        }
    }

    /** For the usage line in the log. */
    String report() {
        StringJoiner j = new StringJoiner(", ");
        for (Player p : Bukkit.getOnlinePlayers()) j.add(p.getName() + " " + (local(p) ? "host" : p.getPing() + " ms"));
        return "tunnel to relay " + (tunnel < 0 ? "?" : tunnel + " ms") + "; ping: " + (j.length() == 0 ? "nobody" : j);
    }

    void show(Player p, Player who) {
        String tps = String.format(Locale.ROOT, "%.1f", Math.min(20, Bukkit.getTPS()[0])); double mspt = Bukkit.getAverageTickTime();
        boolean serverOk = Bukkit.getTPS()[0] >= 19.5 && mspt < 40;
        p.sendMessage(Ui.line("Server: TPS " + tps + String.format(Locale.ROOT, ", %.1f ms per tick", mspt) + (serverOk ? " (not lagging)" : " (struggling)"), serverOk ? NamedTextColor.GREEN : NamedTextColor.RED));
        if (local(who)) { p.sendMessage(Ui.line(who.getName() + " is playing on the host PC: no network lag.", NamedTextColor.GRAY)); return; }
        int ping = who.getPing(), t = tunnel;
        Component line = Component.text((who.equals(p) ? "Your" : who.getName() + "'s") + " ping: " + ping + " ms", ping < 60 ? NamedTextColor.GREEN : ping < 120 ? NamedTextColor.YELLOW : NamedTextColor.RED);
        p.sendMessage(line);
        if (t >= 0) {
            int yours = Math.max(0, ping - t);
            p.sendMessage(Ui.line("  " + (who.equals(p) ? "your internet" : "their internet") + " → relay: about " + yours + " ms", yours < 50 ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            p.sendMessage(Ui.line("  relay → server PC: about " + t + " ms", t < 30 ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            if (yours > t * 2 && yours > 50) p.sendMessage(Ui.line("Most of the delay is between " + (who.equals(p) ? "you" : "them") + " and the relay: wired internet, closing downloads/streams or a closer connection helps.", NamedTextColor.GRAY));
            else if (t > 40) p.sendMessage(Ui.line("The host's link to the relay is slow right now; staff have been told in the log.", NamedTextColor.GRAY));
        }
    }
}
