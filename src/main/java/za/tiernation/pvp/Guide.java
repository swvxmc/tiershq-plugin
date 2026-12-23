package za.tiernation.pvp;

import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** Rank-up guide (/ranks) and tier tests: reach the set rank in ranked and you're offered a real tier test for that gamemode. */
final class Guide {
    private Guide() {}

    static String testRank(TierNationPvP plugin) { String r = plugin.getConfig().getString("tiertest.rank", "HT3"); return Elo.RANKS.contains(r) ? r : "HT3"; }
    static int testGames(TierNationPvP plugin) { return plugin.getConfig().getInt("tiertest.games", 10); }
    static boolean eligible(TierNationPvP plugin, Profiles.Rating r) { return r.played() >= testGames(plugin) && Elo.RANKS.indexOf(Elo.rank(r.elo)) >= Elo.RANKS.indexOf(testRank(plugin)); }
    /** Elo for one win against someone with the same rating. */
    static int perWin(Profiles.Rating r) { return Math.max(1, Elo.after(r.elo, r.elo, true, r.played()) - r.elo); }

    private static Component tier(String t) { return Component.text(t, Ui.tierColor(t), TextDecoration.BOLD); }

    /** One line: where you are in a gamemode and what's next. */
    static Component line(String kit, Profiles.Rating r) {
        String now = Elo.rank(r.elo), next = Elo.next(now);
        Component c = Component.text(kit + ": ", NamedTextColor.GRAY).append(tier(now)).append(Component.text(" · " + r.elo + " Elo", NamedTextColor.WHITE));
        if (r.counted() < Elo.PLACEMENTS) return c.append(Component.text(" · " + (Elo.PLACEMENTS - r.counted()) + " placement games left", NamedTextColor.YELLOW));
        if (next == null) return c.append(Component.text(" · top rank!", NamedTextColor.GOLD));
        int need = Elo.floor(next) - r.elo, wins = (int) Math.ceil(need / (double) perWin(r));
        return c.append(Component.text(" · next ", NamedTextColor.GRAY)).append(tier(next)).append(Component.text(" at " + Elo.floor(next) + " (" + need + " to go, about " + wins + (wins == 1 ? " win)" : " wins)"), NamedTextColor.GRAY));
    }

    /** After every ranked match. */
    static void progress(TierNationPvP plugin, Player p, String kit, Profiles.Rating r) {
        p.sendMessage(Component.text("Rank up » ", NamedTextColor.AQUA, TextDecoration.BOLD).append(line(kit, r)).append(Component.text("  [/ranks]", NamedTextColor.DARK_AQUA).clickEvent(ClickEvent.runCommand("/ranks " + kit)).hoverEvent(HoverEvent.showText(Component.text("See the full ladder")))));
        if (!eligible(plugin, r)) {
            String goal = testRank(plugin); int toRank = Math.max(0, Elo.floor(goal) - r.elo), games = Math.max(0, testGames(plugin) - r.played());
            if (toRank > 0 && toRank <= 120 || games > 0 && toRank == 0) p.sendMessage(Component.text("  Tier test at ", NamedTextColor.GRAY).append(tier(goal)).append(Component.text(toRank > 0 ? ": " + toRank + " Elo to go" : ": play " + games + " more ranked games", NamedTextColor.GRAY)));
        }
    }

    /** Offers a tier test the first time you reach the test rank in a gamemode. */
    static void tierTest(TierNationPvP plugin, Player p, String kit, Profiles.Rating r) {
        var prof = plugin.profiles.of(p.getUniqueId(), null);
        if (!eligible(plugin, r) || prof.tests.contains(kit)) return;
        prof.tests.add(kit); plugin.profiles.touch();
        Ui.title(p, Component.text("TIER TEST UNLOCKED", NamedTextColor.GOLD, TextDecoration.BOLD), Component.text(kit + " · you reached " + Elo.rank(r.elo), NamedTextColor.YELLOW), 10, 80, 20);
        p.playSound(p, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
        p.sendMessage(Component.text("★ You can take a real tier test in " + kit + "! (" + bracketText(kit) + ")", NamedTextColor.GOLD, TextDecoration.BOLD));
        p.sendMessage(Component.text("  " + plugin.getConfig().getString("tiertest.how", "Apply in the TierNation Discord with /apply") + ". A tester will fight you and set your tier on the website.", NamedTextColor.YELLOW));
        Component staff = Component.text("[Tier test] ", NamedTextColor.GOLD).append(Component.text(plugin.auth.realName(p) + " reached " + Elo.rank(r.elo) + " in " + kit + " (" + r.elo + " Elo) and can take a tier test.", NamedTextColor.YELLOW));
        for (Player o : Bukkit.getOnlinePlayers()) { Role role = plugin.role(o); if (o != p && (o.hasPermission("tiernation.admin") || role == Role.TESTER || role == Role.STAFF || role == Role.ADMIN || role == Role.OWNER)) o.sendMessage(staff); }
        plugin.getLogger().info(plugin.auth.realName(p) + " can take a tier test in " + kit);
    }

    /** /ranks: every gamemode you've played, or the full ladder for one. */
    static void show(TierNationPvP plugin, Player p, String kit) {
        var prof = plugin.profiles.of(p.getUniqueId(), null);
        Component bar = Component.text("                                        ", NamedTextColor.DARK_AQUA, TextDecoration.STRIKETHROUGH);
        p.sendMessage(bar);
        if (kit == null) {
            p.sendMessage(Component.text(" HOW TO RANK UP", NamedTextColor.AQUA, TextDecoration.BOLD));
            p.sendMessage(Component.text(" Win ranked games (/play) to gain Elo. Every " + 60 + " Elo is a rank, from LT5 up to HT1.", NamedTextColor.GRAY));
            p.sendMessage(Component.text(" Your first " + Elo.PLACEMENTS + " games place you. Reach ", NamedTextColor.GRAY).append(tier(testRank(plugin))).append(Component.text(" after " + testGames(plugin) + " games to unlock a real tier test.", NamedTextColor.GRAY)));
            boolean any = false;
            for (Map.Entry<String, Profiles.Rating> e : prof.ratings.entrySet()) if (e.getValue().played() > 0) { any = true; p.sendMessage(Component.text(" ").append(line(e.getKey(), e.getValue())).clickEvent(ClickEvent.runCommand("/ranks " + e.getKey())).hoverEvent(HoverEvent.showText(Component.text("Full " + e.getKey() + " ladder")))); }
            if (!any) p.sendMessage(Component.text(" You haven't played ranked yet. Use /play to start!", NamedTextColor.YELLOW));
            p.sendMessage(Component.text(" /ranks <gamemode> shows the full ladder.", NamedTextColor.DARK_GRAY));
        } else {
            Profiles.Rating r = prof.ratings.getOrDefault(kit, new Profiles.Rating()); String mine = Elo.rank(r.elo);
            p.sendMessage(Component.text(" " + kit.toUpperCase() + " LADDER", NamedTextColor.AQUA, TextDecoration.BOLD));
            List<String> ranks = Elo.RANKS;
            for (int i = ranks.size() - 1; i >= 0; i--) {
                String t = ranks.get(i); boolean here = t.equals(mine);
                Component row = Component.text(here ? " ▶ " : "   ", NamedTextColor.GREEN).append(tier(t)).append(Component.text("  " + (i == 0 ? "start" : Elo.floor(t) + "+ Elo"), here ? NamedTextColor.WHITE : NamedTextColor.GRAY));
                if (here) row = row.append(Component.text("  ← you (" + r.elo + ")", NamedTextColor.GREEN));
                if (t.equals(testRank(plugin))) row = row.append(Component.text("  tier test", NamedTextColor.GOLD));
                p.sendMessage(row);
            }
            p.sendMessage(Component.text(" ").append(line(kit, r)));
        }
        p.sendMessage(bar);
    }

    /** /tiertest */
    /** First-to rounds for a tier test, the same brackets as the TierNation Discord: eval (LT3 and below) and High Tier (HT3+). Some turn FT3 once the testee wins a round. */
    record Bracket(int eval, int high, boolean ft3) {}
    static final Map<String, Bracket> BRACKETS = Map.ofEntries(
        Map.entry("Sword", new Bracket(7, 10, false)), Map.entry("Axe", new Bracket(7, 10, false)), Map.entry("NethPot", new Bracket(3, 4, false)), Map.entry("SMP", new Bracket(3, 4, false)),
        Map.entry("Crystal", new Bracket(3, 4, false)), Map.entry("Mace", new Bracket(3, 4, false)), Map.entry("Spear Mace", new Bracket(3, 4, false)), Map.entry("Diamond Pot", new Bracket(5, 7, false)),
        Map.entry("UHC", new Bracket(3, 5, false)), Map.entry("Diamond SMP", new Bracket(3, 4, false)), Map.entry("Creeper", new Bracket(4, 5, false)), Map.entry("Bed", new Bracket(5, 7, false)),
        Map.entry("Hole Fights", new Bracket(3, 4, false)), Map.entry("Rocket Mace", new Bracket(2, 3, false)), Map.entry("Cart", new Bracket(2, 3, false)),
        Map.entry("Speed", new Bracket(2, 4, true)), Map.entry("OGV", new Bracket(2, 4, true)), Map.entry("Diamond Vanilla", new Bracket(2, 4, true)), Map.entry("Money SMP", new Bracket(3, 4, false)), Map.entry("Xbow", new Bracket(3, 4, false)));
    static Bracket bracket(String kit) { return BRACKETS.getOrDefault(kit, new Bracket(3, 4, false)); }
    static String bracketText(String kit) { Bracket b = bracket(kit); return "LT3 and below FT" + b.eval() + (b.ft3() ? " (FT3 once you win a round)" : "") + " · HT3+ FT" + b.high(); }
    static boolean tester(TierNationPvP plugin, Player p) { Role r = plugin.role(p); return p.hasPermission("tiernation.admin") || r == Role.TESTER || r == Role.STAFF || r == Role.ADMIN || r == Role.OWNER; }
    static void tests(TierNationPvP plugin, Player p) {
        var prof = plugin.profiles.of(p.getUniqueId(), null); boolean any = false;
        p.sendMessage(Component.text("Tier tests unlock at ", NamedTextColor.AQUA).append(tier(testRank(plugin))).append(Component.text(" after " + testGames(plugin) + " ranked games in a gamemode.", NamedTextColor.AQUA)));
        for (var e : prof.ratings.entrySet()) {
            Profiles.Rating r = e.getValue(); if (r.played() == 0) continue; any = true;
            if (eligible(plugin, r)) p.sendMessage(Component.text(" ✔ " + e.getKey() + " (" + bracketText(e.getKey()) + "): ready! ", NamedTextColor.GREEN).append(Component.text(plugin.getConfig().getString("tiertest.how", "Apply in the TierNation Discord with /apply"), NamedTextColor.YELLOW)));
            else { int toRank = Math.max(0, Elo.floor(testRank(plugin)) - r.elo), games = Math.max(0, testGames(plugin) - r.played());
                p.sendMessage(Component.text(" ✘ " + e.getKey() + ": " + (toRank > 0 ? toRank + " Elo to go" : "") + (toRank > 0 && games > 0 ? ", " : "") + (games > 0 ? games + " more games" : ""), NamedTextColor.GRAY)); }
        }
        if (!any) p.sendMessage(Component.text(" Play ranked with /play to start climbing.", NamedTextColor.YELLOW));
    }
}
