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
    private static final TextColor BLUE = TextColor.color(0x3FA7FF); private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH);
    private final TierNationPvP plugin; private final Map<UUID, Scoreboard> boards = new HashMap<>(); private final Map<UUID, List<Component>> shown = new HashMap<>(); private final Map<UUID, Integer> health = new HashMap<>();
    Boards(TierNationPvP plugin) { this.plugin = plugin; }

    void join(Player p) {
        Scoreboard b = Bukkit.getScoreboardManager().getNewScoreboard(); boards.put(p.getUniqueId(), b); shown.remove(p.getUniqueId()); health.remove(p.getUniqueId());
        Objective hp = b.registerNewObjective("tn_health", Criteria.DUMMY, Component.text("❤", NamedTextColor.RED)); hp.setDisplaySlot(DisplaySlot.BELOW_NAME);
        Objective side = b.registerNewObjective("tn_side", Criteria.DUMMY, Component.text("TIERS", NamedTextColor.WHITE, TextDecoration.BOLD).append(Component.text("HQ", TextColor.color(0xFF3B3B), TextDecoration.BOLD))); side.numberFormat(NumberFormat.blank());
        for (Player o : Bukkit.getOnlinePlayers()) { team(b, o, plugin.badge(o)); hp.getScore(o.getName()).setScore(points(o)); }
        p.setScoreboard(b);
    }
    void quit(Player p) { boards.remove(p.getUniqueId()); shown.remove(p.getUniqueId()); health.remove(p.getUniqueId()); for (Scoreboard b : boards.values()) { Team t = b.getTeam(id(p)); if (t != null) t.unregister(); b.resetScores(p.getName()); } }
    void renamed(Player p, String old) { for (Scoreboard b : boards.values()) { Team t = b.getTeam(id(p)); if (t != null) t.removeEntry(old); b.resetScores(old); Objective o = b.getObjective("tn_health"); if (o != null) o.getScore(p.getName()).setScore(points(p)); } health.remove(p.getUniqueId()); }
    void tag(Player p, Component badge) { for (Scoreboard b : boards.values()) team(b, p, badge); }
    private static String id(Player p) { return "tn" + p.getUniqueId().toString().replace("-", "").substring(0, 12); }
    private static void team(Scoreboard b, Player p, Component badge) { Team t = b.getTeam(id(p)); if (t == null) t = b.registerNewTeam(id(p)); t.prefix(badge); t.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.ALWAYS); if (!t.hasEntry(p.getName())) t.addEntry(p.getName()); }
    private static int points(Player p) { return (int) Math.ceil(p.getHealth() + p.getAbsorptionAmount()); }
    /** Every other tick, but only changes are sent. */
    void healthTick() { for (Player p : Bukkit.getOnlinePlayers()) { int now = points(p); Integer old = health.put(p.getUniqueId(), now); if (old == null || old != now) for (Scoreboard b : boards.values()) { Objective o = b.getObjective("tn_health"); if (o != null) o.getScore(p.getName()).setScore(now); } } }

    /** Every second. */
    void panels() {
        int fighting = 0; for (Player p : Bukkit.getOnlinePlayers()) if (plugin.session(p) != null) fighting++; int queued = 0; for (Player p : Bukkit.getOnlinePlayers()) if (plugin.queue.entry(p.getUniqueId()) != null) queued++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Scoreboard b = boards.get(p.getUniqueId()); if (b == null) continue; Objective o = b.getObjective("tn_side"); if (o == null) continue;
            boolean on = plugin.settings(p).sidebar; if (!on) { o.setDisplaySlot(null); shown.remove(p.getUniqueId()); continue; }
            List<Component> now = lines(p, fighting, queued), old = shown.getOrDefault(p.getUniqueId(), List.of()); if (now.equals(old)) continue;
            for (int i = 0; i < now.size(); i++) if (i >= old.size() || !old.get(i).equals(now.get(i)) || old.size() != now.size()) { Score s = o.getScore("line" + i); s.setScore(now.size() - i); s.customName(now.get(i)); }
            for (int i = now.size(); i < old.size(); i++) b.resetScores("line" + i);
            if (old.isEmpty()) o.setDisplaySlot(DisplaySlot.SIDEBAR); shown.put(p.getUniqueId(), now);
        }
    }
    private static final TextColor LABEL = TextColor.color(0xAAAAAA), DIM = TextColor.color(0x555555);
    private static Component row(String label, Component value) { return Component.text("  " + label + ": ", LABEL).append(value); }
    private static Component row(String label, Object value) { return row(label, Component.text(String.valueOf(value), NamedTextColor.WHITE)); }
    private static Component head(String text, TextColor dot) { return Component.text("\u25CF ", dot).append(Component.text(text, NamedTextColor.WHITE, TextDecoration.BOLD)); }
    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
    private static Component ping(int ms) { return Component.text(ms + "ms", ms < 60 ? NamedTextColor.GREEN : ms < 150 ? NamedTextColor.YELLOW : NamedTextColor.RED); }
    /** Short and tidy: who you are, what you're doing, and the server, with a blank line between each part. */
    private List<Component> lines(Player p, int fighting, int queued) {
        List<Component> l = new ArrayList<>(); Session s = plugin.session(p);
        l.add(Component.text(LocalDate.now(ZoneId.of("Africa/Johannesburg")).format(DATE), DIM));
        Match watched = s == null ? plugin.watching(p) : null;
        if (s != null && !s.info(p).isEmpty() || watched != null) {
            List<String[]> info = watched != null ? watched.watchInfo() : s.info(p); l.add(head(cap(info.get(0)[0]) + " " + info.get(0)[1], NamedTextColor.RED));
            for (int i = 1; i < info.size(); i++) l.add(row(cap(info.get(i)[0]), info.get(i)[1]));
            l.add(row("Ping", ping(p.getPing())));
        } else {
            Role r = plugin.role(p); var t = plugin.shownTier(p, null);
            l.add(head("Hi, " + p.getName(), NamedTextColor.GREEN));
            l.add(Component.text(" Use ", DIM).append(Component.text("⚔", NamedTextColor.GOLD)).append(Component.text(" or /duel", DIM)));
            l.add(row("Rank", r == null ? Component.text("Member", NamedTextColor.WHITE) : Component.text(r.title(), r.colour)));
            l.add(row("Tier", t == null ? Component.text("Untested", NamedTextColor.WHITE) : Component.empty().append(Kits.sprite(t.getKey())).append(Component.text(" " + t.getValue(), Ui.tierColor(t.getValue())))));
            l.add(row("Ping", ping(p.getPing())));
            var q = plugin.queue.entry(p.getUniqueId()); if (q != null) l.add(row("Queue", Component.text((System.currentTimeMillis() - q.since()) / 1000 + "s", NamedTextColor.YELLOW)));
        }
        l.add(Component.text(" "));
        l.add(head("Server", BLUE)); l.add(row("Online", Bukkit.getOnlinePlayers().size())); l.add(row("In queue", queued)); l.add(row("In fight", fighting));
        l.add(Component.text("  ")); l.add(Component.text(plugin.getConfig().getString("address", "tiershq.duckdns.org"), BLUE)); return l;
    }
}
