package za.tiernation.pvp;

import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

/** Chat extras: @ pings when someone types your name, and an automute for sending the same message over and over. */
final class ChatGuard implements Listener {
    /** Same message this many times in a row (within WINDOW) = muted. */
    static final int REPEATS = 5; static final long WINDOW = 120_000;
    /** 1st offence 20 minutes, 2nd 1 day, 3rd 3 days, 4th and after 7 days. */
    static final long[] MUTES = {20 * 60_000L, 24 * 3_600_000L, 3 * 24 * 3_600_000L, 7 * 24 * 3_600_000L};
    private static final Set<String> MESSAGE_COMMANDS = Set.of("msg", "tell", "w", "whisper", "m", "dm", "r", "reply", "pc", "partychat", "me", "say");
    private final TierNationPvP plugin;
    private record Last(String text, int count, long at) {}
    private final Map<UUID, Last> last = new ConcurrentHashMap<>();

    ChatGuard(TierNationPvP plugin) { this.plugin = plugin; }

    static long muteLength(int offence) { return MUTES[Math.min(Math.max(offence, 1), MUTES.length) - 1]; }
    static String length(long ms) { long m = ms / 60_000; if (m < 60) return m + " minute" + (m == 1 ? "" : "s"); long h = m / 60; if (h < 48) return h + " hour" + (h == 1 ? "" : "s"); long d = h / 24; return d + " day" + (d == 1 ? "" : "s"); }
    /** Lowercase, no colour codes or extra spaces, so "HI", "hi " and "h i"-style padding all count as the same message. */
    static String normal(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("&[0-9a-fk-or]", "").replaceAll("[^a-z0-9]+", ""); }

    long mutedFor(Player p) { var pr = plugin.profiles.of(p.getUniqueId(), null); return Math.max(0, pr.muteUntil - System.currentTimeMillis()); }

    /** Counts a message. Returns true if this one got them muted. */
    boolean count(Player p, String text) {
        String n = normal(text); if (n.isEmpty()) return false; long now = System.currentTimeMillis();
        Last before = last.get(p.getUniqueId());
        int c = before != null && before.text.equals(n) && now - before.at < WINDOW ? before.count + 1 : 1;
        last.put(p.getUniqueId(), new Last(n, c, now));
        if (c < REPEATS || p.hasPermission("tiernation.admin")) return false;
        last.remove(p.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> mute(p, "Spamming the same message", null));
        return true;
    }
    void mute(Player p, String why, Long forMs) {
        var pr = plugin.profiles.of(p.getUniqueId(), null); pr.muteOffenses++; long len = forMs != null ? forMs : muteLength(pr.muteOffenses);
        pr.muteUntil = System.currentTimeMillis() + len; plugin.profiles.touch();
        p.sendMessage(Ui.bad("You're muted for " + length(len) + ": " + why + ". (Offence " + pr.muteOffenses + ")"));
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_BASS, 1, 0.6f);
        Component staff = Component.text("[AutoMute] ", NamedTextColor.RED).append(Component.text(plugin.auth.realName(p) + " muted for " + length(len) + " (" + why + ", offence " + pr.muteOffenses + ")", NamedTextColor.GRAY));
        for (Player o : Bukkit.getOnlinePlayers()) if (o != p && plugin.staffUp(o)) o.sendMessage(staff);
        plugin.getLogger().info(plugin.auth.realName(p) + " muted for " + length(len) + ": " + why);
    }
    void unmute(Player p) { var pr = plugin.profiles.of(p.getUniqueId(), null); pr.muteUntil = 0; plugin.profiles.touch(); }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void chat(AsyncChatEvent e) {
        Player p = e.getPlayer(); long left = mutedFor(p);
        if (left > 0) { e.setCancelled(true); p.sendMessage(Ui.bad("You're muted for another " + length(left) + ".")); return; }
        String text = PlainTextComponentSerializer.plainText().serialize(e.message());
        if (count(p, text)) { e.setCancelled(true); return; }
        // @ pings: anyone whose full name is in the message hears a ding and sees their name highlighted.
        List<Player> pinged = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) if (o != p && named(text, o) != null) pinged.add(o);
        if (pinged.isEmpty()) return;
        Bukkit.getScheduler().runTask(plugin, () -> { for (Player o : pinged) if (o.isOnline() && plugin.settings(o).pings) o.playSound(o, Sound.BLOCK_NOTE_BLOCK_BELL, 0.7f, 1.6f); });
        for (Player o : pinged) {
            String name = named(text, o); Pattern at = Pattern.compile("@?\\b" + Pattern.quote(name) + "\\b", Pattern.CASE_INSENSITIVE);
            e.message(e.message().replaceText(TextReplacementConfig.builder().match(at).replacement(m -> Component.text("@" + name, NamedTextColor.YELLOW, TextDecoration.BOLD)).build()));
        }
    }
    /** The name of o that appears in the text as a whole word (their in-game name or nickname), or null. */
    private String named(String text, Player o) {
        for (String n : new LinkedHashSet<>(List.of(o.getName(), plugin.auth.realName(o)))) if (n.length() >= 3 && Pattern.compile("(?i)(^|[^A-Za-z0-9_])@?" + Pattern.quote(n) + "($|[^A-Za-z0-9_])").matcher(text).find()) return n;
        return null;
    }
    /** Muted players can't use private messages or party chat either. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true) public void command(PlayerCommandPreprocessEvent e) {
        String cmd = e.getMessage().substring(1).split(" ", 2)[0].toLowerCase(Locale.ROOT); if (cmd.contains(":")) cmd = cmd.substring(cmd.indexOf(':') + 1);
        if (!MESSAGE_COMMANDS.contains(cmd)) return;
        long left = mutedFor(e.getPlayer()); if (left > 0) { e.setCancelled(true); e.getPlayer().sendMessage(Ui.bad("You're muted for another " + length(left) + ".")); return; }
        String[] parts = e.getMessage().split(" ", cmd.equals("msg") || cmd.equals("tell") || cmd.equals("w") || cmd.equals("whisper") || cmd.equals("m") || cmd.equals("dm") ? 3 : 2);
        if (parts.length == (parts.length > 2 ? 3 : 2) && count(e.getPlayer(), parts[parts.length - 1])) e.setCancelled(true);
    }
}
