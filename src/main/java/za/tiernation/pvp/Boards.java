package za.tiernation.pvp;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.*;

/** Everyone gets their own scoreboard: the side panel, health under names, and the badges in front of names. */
final class Boards {
    private static final TextColor BLUE = TextColor.color(0x3FA7FF), GOLD = TextColor.color(0xFFAA00), ICON = TextColor.color(0xFFC94D); private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ENGLISH);
    private final TierNationPvP plugin; private final Map<UUID, Scoreboard> boards = new HashMap<>(); private final Map<UUID, List<Component>> shown = new HashMap<>(); private final Map<UUID, Integer> health = new HashMap<>();
    Boards(TierNationPvP plugin) { this.plugin = plugin; }

    void join(Player p) {
        Scoreboard b = Bukkit.getScoreboardManager().getNewScoreboard(); boards.put(p.getUniqueId(), b); shown.remove(p.getUniqueId()); health.remove(p.getUniqueId());
        Objective hp = b.registerNewObjective("tn_health", Criteria.DUMMY, Component.text("❤", NamedTextColor.RED)); hp.setDisplaySlot(DisplaySlot.BELOW_NAME);
        Objective side = b.registerNewObjective("tn_side", Criteria.DUMMY, Component.text("TIERSHQ", GOLD, TextDecoration.BOLD)); side.numberFormat(NumberFormat.blank());
        for (Player o : Bukkit.getOnlinePlayers()) { team(b, o, plugin.badge(o, p)); hp.getScore(o.getName()).setScore(points(o)); }
        p.setScoreboard(b);
    }
    void quit(Player p) { tabShown.remove(p.getUniqueId()); boards.remove(p.getUniqueId()); shown.remove(p.getUniqueId()); health.remove(p.getUniqueId()); for (Scoreboard b : boards.values()) { Team t = b.getTeam(id(p)); if (t != null) t.unregister(); b.resetScores(p.getName()); } }
    void renamed(Player p, String old) { for (Scoreboard b : boards.values()) { Team t = b.getTeam(id(p)); if (t != null) t.removeEntry(old); b.resetScores(old); Objective o = b.getObjective("tn_health"); if (o != null) o.getScore(p.getName()).setScore(points(p)); } health.remove(p.getUniqueId()); }
    void tagFor(Player viewer, Player p, Component badge) { Scoreboard b = boards.get(viewer.getUniqueId()); if (b != null) team(b, p, badge); }
    void tag(Player p, Component badge) { for (Scoreboard b : boards.values()) team(b, p, badge); }
    private static String id(Player p) { return "tn" + p.getUniqueId().toString().replace("-", "").substring(0, 12); }
    private static void team(Scoreboard b, Player p, Component badge) { Team t = b.getTeam(id(p)); if (t == null) t = b.registerNewTeam(id(p)); t.prefix(badge); t.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.ALWAYS); if (!t.hasEntry(p.getName())) t.addEntry(p.getName()); }
    private static int points(Player p) { return (int) Math.ceil(p.getHealth() + p.getAbsorptionAmount()); }
    /** Every other tick, but only changes are sent. */
    void healthTick() { for (Player p : Bukkit.getOnlinePlayers()) { int now = points(p); Integer old = health.put(p.getUniqueId(), now); if (old == null || old != now) for (Scoreboard b : boards.values()) { Objective o = b.getObjective("tn_health"); if (o != null) o.getScore(p.getName()).setScore(now); } } }

    /** Every second. */
    void panels() {
        int fighting = 0; for (Player p : Bukkit.getOnlinePlayers()) if (plugin.session(p) != null) fighting++; int queued = 0; for (Player p : Bukkit.getOnlinePlayers()) if (plugin.queue.entry(p.getUniqueId()) != null) queued++;
        for (Player p : Bukkit.getOnlinePlayers()) tab(p);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Scoreboard b = boards.get(p.getUniqueId()); if (b == null) continue; Objective o = b.getObjective("tn_side"); if (o == null) continue;
            boolean on = plugin.settings(p).sidebar; if (!on) { o.setDisplaySlot(null); shown.remove(p.getUniqueId()); continue; }
            List<Component> now = lines(p, fighting, queued), old = shown.getOrDefault(p.getUniqueId(), List.of()); if (now.equals(old)) continue;
            for (int i = 0; i < now.size(); i++) if (i >= old.size() || !old.get(i).equals(now.get(i)) || old.size() != now.size()) { Score s = o.getScore("line" + i); s.setScore(now.size() - i); s.customName(now.get(i)); }
            for (int i = now.size(); i < old.size(); i++) b.resetScores("line" + i);
            if (old.isEmpty()) o.setDisplaySlot(DisplaySlot.SIDEBAR); shown.put(p.getUniqueId(), now);
        }
    }
    private final Map<UUID, String> tabShown = new HashMap<>();
    /** The tab list's top and bottom: the TiersHQ logo (with the badge pack), the name, players and ping; the address underneath. */
    private void tab(Player p) {
        boolean pic = plugin.pack != null && plugin.pack.has(p); int ping = p.getPing(), online = Bukkit.getOnlinePlayers().size();
        String key = pic + "|" + ping + "|" + online; if (key.equals(tabShown.get(p.getUniqueId()))) return; tabShown.put(p.getUniqueId(), key);
        TextColor red = TextColor.color(0xFF4040), line = TextColor.color(0xFFAA00);
        Component rule = Component.text("                                                            ", line, TextDecoration.STRIKETHROUGH);
        Component header = Component.empty();
        if (pic) header = header.append(Role.glyph(Role.LOGO_GLYPH)).append(Component.newline()).append(Component.newline()).append(Component.newline()).append(Component.newline());
        else header = header.append(Component.newline());
        header = header.append(Component.text("TIERS", NamedTextColor.WHITE, TextDecoration.BOLD)).append(Component.text("HQ", red, TextDecoration.BOLD)).append(Component.newline())
            .append(Component.text("\u2694 ", GOLD)).append(Component.text("Players: ", LABEL)).append(Component.text(online, NamedTextColor.WHITE))
            .append(Component.text("  |  ", DIM)).append(Component.text("\u26A1 ", GOLD)).append(Component.text("Ping: ", LABEL)).append(ping(ping)).append(Component.newline()).append(rule);
        Component footer = rule.append(Component.newline()).append(Component.text(plugin.getConfig().getString("address", "tiershq.duckdns.org"), GOLD, TextDecoration.BOLD)).append(Component.newline());
        p.sendPlayerListHeaderAndFooter(header, footer);
    }
    void forgetTab(Player p) { tabShown.remove(p.getUniqueId()); }
    private static final TextColor LABEL = TextColor.color(0xAAAAAA), DIM = TextColor.color(0x555555);
    private static Component row(String label, Component value) { return Component.text("  " + label + ": ", LABEL).append(value); }
    private static Component row(String label, Object value) { return row(label, Component.text(String.valueOf(value), NamedTextColor.WHITE)); }
    private static Component head(String text, TextColor dot) { return Component.text("\u25CF ", dot).append(Component.text(text, NamedTextColor.WHITE, TextDecoration.BOLD)); }
    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
    private static Component ping(int ms) { return Component.text(ms + "ms", ms < 60 ? NamedTextColor.GREEN : ms < 150 ? NamedTextColor.YELLOW : NamedTextColor.RED); }
    /** PvPHQ style: a greeting (or your fight), then where you are, then the address. */
    private static Component icon(String glyph, Component text) { return Component.text(glyph + " ", ICON).append(text); }
    private List<Component> lines(Player p, int fighting, int queued) {
        List<Component> l = new ArrayList<>(); Session s = plugin.session(p); Match watched = s == null ? plugin.watching(p) : null; Match m = s instanceof Match x ? x : watched;
        String where;
        if (m != null) {
            Player foe = watched != null ? null : m.opponent(p);
            Component vs = Component.text(foe != null ? foe.getName() : "Spectating", NamedTextColor.WHITE); if (foe != null) vs = vs.append(Component.text("  ")).append(ping(foe.getPing()));
            l.add(icon("⚔", vs));
            l.add(icon("✦", m.scoreLine(watched != null ? null : p)));
            l.add(icon("◆", Component.text("First to " + m.firstTo(), NamedTextColor.WHITE)));
            where = "game_" + m.slot();
        } else if (s != null && !s.info(p).isEmpty()) {
            List<String[]> info = s.info(p); l.add(icon("⚔", Component.text(cap(info.get(0)[0]) + " " + info.get(0)[1], NamedTextColor.WHITE)));
            for (int i = 1; i < info.size(); i++) l.add(Component.text("  " + cap(info.get(i)[0]) + ": ", LABEL).append(Component.text(info.get(i)[1], NamedTextColor.WHITE)));
            where = "game";
        } else {
            l.add(Component.text("Hi, ", NamedTextColor.WHITE).append(Component.text(p.getName(), GOLD)).append(Component.text("! ", NamedTextColor.WHITE)).append(Match.face(p)));
            l.add(Component.text(" "));
            l.add(icon("ⓘ", Component.text("Use ", NamedTextColor.WHITE).append(Component.text("⚔", GOLD)).append(Component.text(" or /duel", NamedTextColor.WHITE))));
            var q = plugin.queue.entry(p.getUniqueId()); if (q != null) l.add(icon("⌛", Component.text("Queued " + (System.currentTimeMillis() - q.since()) / 1000 + "s", NamedTextColor.YELLOW)));
            where = "lobby";
        }
        l.add(Component.text("  "));
        l.add(icon("⚑", Component.text(plugin.getConfig().getString("region-name", "Johannesburg"), NamedTextColor.WHITE)));
        l.add(icon("⚡", Component.text("Ping ", NamedTextColor.WHITE).append(ping(p.getPing()))));
        l.add(icon("◎", Component.text(where, NamedTextColor.WHITE).append(Component.text("  " + Bukkit.getOnlinePlayers().size() + " online", DIM))));
        l.add(icon("⌚", Component.text(LocalDate.now(ZoneId.of("Africa/Johannesburg")).format(DATE), NamedTextColor.WHITE)));
        l.add(Component.text("   ")); l.add(Component.text(plugin.getConfig().getString("address", "tiershq.duckdns.org"), GOLD)); return l;
    }
}
