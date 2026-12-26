package za.tiernation.pvp;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/**
 * Restarts the server when it stays laggy: TPS below lag-restart.min-tps, or memory still nearly full straight after Java cleans up,
 * for lag-restart.seconds in a row. Everyone gets an announcement and a countdown first. Not in the first minutes after a start.
 */
final class LagWatch {
    private final TierNationPvP plugin; private final long started = System.currentTimeMillis(); private int bad, countdown = -1; private String why = "";
    LagWatch(TierNationPvP plugin) { this.plugin = plugin; Bukkit.getScheduler().runTaskTimer(plugin, this::check, 20 * 60, 20); }

    /** Share of the heap still in use after the last full clean-up of old objects (0 to 1), or -1 if unknown. */
    static double memoryAfterGc() {
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            if (!pool.getName().contains("Old Gen") || pool.getCollectionUsage() == null) continue;
            long used = pool.getCollectionUsage().getUsed(), max = Runtime.getRuntime().maxMemory();
            return max > 0 ? (double) used / max : -1;
        }
        return -1;
    }
    private void check() {
        var c = plugin.getConfig(); if (!c.getBoolean("lag-restart.enabled", true)) return;
        if (countdown >= 0) { tick(); return; }
        if (System.currentTimeMillis() - started < c.getInt("lag-restart.warmup-minutes", 10) * 60_000L) return;
        double tps = Bukkit.getTPS()[0], mem = memoryAfterGc(); boolean lagging = tps < c.getDouble("lag-restart.min-tps", 16), full = mem > c.getDouble("lag-restart.max-memory", 0.9);
        if (lagging || full) { bad++; why = lagging ? String.format("TPS %.1f", tps) : String.format("memory %d%% full", Math.round(mem * 100)); } else bad = Math.max(0, bad - 2);
        if (bad >= c.getInt("lag-restart.seconds", 60)) {
            countdown = c.getInt("lag-restart.countdown", 60); plugin.getLogger().warning("The server has been lagging (" + why + "): restarting in " + countdown + " s.");
            announce(Component.text("\u26a0 The server is lagging", NamedTextColor.RED, TextDecoration.BOLD).append(Component.text(" (" + why + "). It restarts in " + countdown + " seconds to fix it. Your ratings and kits are saved.", NamedTextColor.YELLOW).decoration(TextDecoration.BOLD, false)));
        }
    }
    private void tick() {
        if (--countdown <= 0) { countdown = -1; plugin.getLogger().warning("Lag restart now (" + why + ")."); plugin.restart(); return; }
        if (countdown == 30 || countdown == 10 || countdown <= 5) announce(Component.text("Restarting to fix lag in " + countdown + "...", NamedTextColor.YELLOW));
    }
    private static void announce(Component text) { for (Player p : Bukkit.getOnlinePlayers()) { p.sendMessage(text); p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BELL, 1, 0.8f); } Bukkit.getConsoleSender().sendMessage(text); }
}
