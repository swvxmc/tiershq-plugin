package za.tiernation.pvp;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

/** Friends, private messages and parties, like PvPClub. */
final class Social {
    static final int MAX_PARTY = 16;
    static final class Party { UUID leader; final LinkedHashSet<UUID> members = new LinkedHashSet<>(); final Set<UUID> invited = new HashSet<>(); final Map<UUID, Integer> sides = new HashMap<>(); boolean open; long announced; }
    private record PartyDuel(UUID from, String kit, long until) {}
    private final TierNationPvP plugin;
    private final Map<UUID, Party> parties = new HashMap<>();
    private final Map<UUID, Set<UUID>> requests = new HashMap<>(); // who a friend request is to, and from whom
    private final Map<UUID, UUID> replyTo = new HashMap<>();
    private final Map<UUID, PartyDuel> partyDuels = new HashMap<>(); // to leader, from leader

    Social(TierNationPvP plugin) {
        this.plugin = plugin;
        // Public parties are announced again every three minutes.
        Bukkit.getScheduler().runTaskTimer(plugin, () -> { for (Party p : Set.copyOf(parties.values())) if (p.open && System.currentTimeMillis() - p.announced > 180_000) announce(p); }, 20 * 30, 20 * 30);
    }

    /* ---------- helpers ---------- */
    private static Component tag(String what, NamedTextColor c) { return Component.text(what + " ", c, TextDecoration.BOLD).append(Component.text("» ", NamedTextColor.DARK_GRAY).decoration(TextDecoration.BOLD, false)); }
    private static Component party(String text, NamedTextColor c) { return tag("Party", NamedTextColor.LIGHT_PURPLE).append(Component.text(text, c).decoration(TextDecoration.BOLD, false)); }
    private static Component friend(String text, NamedTextColor c) { return tag("Friends", NamedTextColor.GREEN).append(Component.text(text, c).decoration(TextDecoration.BOLD, false)); }
    private static Component button(String label, NamedTextColor c, String command, String hover) { return Component.text("[" + label + "]", c, TextDecoration.BOLD).clickEvent(ClickEvent.runCommand(command)).hoverEvent(HoverEvent.showText(Component.text(hover, NamedTextColor.GRAY))); }
    private Profiles.Profile profile(Player p) { return plugin.profiles.of(p.getUniqueId(), p.getName()); }
    private Profiles.Profile profile(UUID id) { return plugin.profiles.of(id, null); }
    private String name(UUID id) { Player p = Bukkit.getPlayer(id); return p != null ? p.getName() : profile(id).name; }
    boolean friends(UUID a, UUID b) { return profile(a).friends.contains(b); }
    /** Does this player's setting (0 anyone, 1 friends, 2 nobody) let them hear from that one? */
    private boolean allows(int setting, Player to, Player from) { return setting == 0 || setting == 1 && friends(to.getUniqueId(), from.getUniqueId()) || plugin.staffUp(from); }
    private Player online(Player p, String name) { Player t = name == null ? null : Bukkit.getPlayerExact(name); if (t == null) t = name == null ? null : Bukkit.getPlayer(name); if (t == null || t.hasMetadata("NPC")) { p.sendMessage(Ui.bad((name == null ? "That player" : name) + " isn't online.")); return null; } if (t.equals(p)) { p.sendMessage(Ui.bad("That's you.")); return null; } return t; }
    Party partyOf(Player p) { return parties.get(p.getUniqueId()); }
    List<Player> members(Party party) { return party.members.stream().map(Bukkit::getPlayer).filter(Objects::nonNull).toList(); }
    private void tell(Party party, Component c) { for (Player m : members(party)) m.sendMessage(c); }

    /* ---------- friends ---------- */
    void friendCommand(Player p, String[] a) {
        String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT); String target = a.length > 1 ? a[1] : null;
        switch (sub) {
            case "add", "request" -> addFriend(p, target);
            case "accept" -> acceptFriend(p, target);
            case "deny", "decline" -> { UUID from = target == null ? null : plugin.profiles.find(target); if (from != null && requests.getOrDefault(p.getUniqueId(), Set.of()).remove(from)) p.sendMessage(friend("Request from " + target + " denied.", NamedTextColor.YELLOW)); else p.sendMessage(Ui.bad("No request from " + target + ".")); }
            case "remove", "unfriend" -> { UUID id = target == null ? null : plugin.profiles.find(target); if (id == null || !profile(p).friends.remove(id)) { p.sendMessage(Ui.bad(target + " isn't your friend.")); return; } profile(id).friends.remove(p.getUniqueId()); plugin.profiles.touch(); p.sendMessage(friend("Removed " + name(id) + ".", NamedTextColor.YELLOW)); }
            case "list", "menu" -> friendsMenu(p);
            default -> { if (a.length == 1) addFriend(p, a[0]); else p.sendMessage(Ui.bad("/friend <add|accept|deny|remove|list> <player>")); }
        }
    }
    void addFriend(Player p, String name) {
        Player t = online(p, name); if (t == null) return;
        if (friends(p.getUniqueId(), t.getUniqueId())) { p.sendMessage(Ui.bad("You're already friends with " + t.getName() + ".")); return; }
        if (requests.getOrDefault(p.getUniqueId(), Set.of()).contains(t.getUniqueId())) { acceptFriend(p, t.getName()); return; } // they asked first
        if (!profile(t).settings().friendRequests) { p.sendMessage(Ui.bad(t.getName() + " isn't taking friend requests.")); return; }
        if (!requests.computeIfAbsent(t.getUniqueId(), k -> new HashSet<>()).add(p.getUniqueId())) { p.sendMessage(Ui.bad("You already asked " + t.getName() + ".")); return; }
        p.sendMessage(friend("Friend request sent to " + t.getName() + ".", NamedTextColor.GREEN));
        t.sendMessage(friend(p.getName() + " wants to be friends. ", NamedTextColor.WHITE).append(button("Accept", NamedTextColor.GREEN, "/friend accept " + p.getName(), "Become friends")).append(Component.text(" ")).append(button("Deny", NamedTextColor.RED, "/friend deny " + p.getName(), "Say no")));
        t.playSound(t, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f);
    }
    void acceptFriend(Player p, String name) {
        Set<UUID> mine = requests.getOrDefault(p.getUniqueId(), new HashSet<>());
        UUID from = name == null ? (mine.size() == 1 ? mine.iterator().next() : null) : plugin.profiles.find(name);
        if (from == null || !mine.remove(from)) { p.sendMessage(Ui.bad(name == null ? "/friend accept <player>" : "No friend request from " + name + ".")); return; }
        profile(p).friends.add(from); profile(from).friends.add(p.getUniqueId()); plugin.profiles.touch();
        p.sendMessage(friend("You're now friends with " + name(from) + "!", NamedTextColor.GREEN));
        Player o = Bukkit.getPlayer(from); if (o != null) o.sendMessage(friend(p.getName() + " accepted your friend request!", NamedTextColor.GREEN));
    }
    void joined(Player p) { for (UUID f : profile(p).friends) { Player o = Bukkit.getPlayer(f); if (o != null) o.sendMessage(friend(p.getName() + " joined.", NamedTextColor.GREEN)); } }
    void quit(Player p) {
        for (UUID f : profile(p).friends) { Player o = Bukkit.getPlayer(f); if (o != null && !o.equals(p)) o.sendMessage(friend(p.getName() + " left.", NamedTextColor.RED)); }
        replyTo.remove(p.getUniqueId()); Party party = partyOf(p); if (party != null) leaveParty(p, true);
    }
    private static ItemStack head(String owner, Component name, List<Component> lore, boolean online) {
        ItemStack i = new ItemStack(online ? Material.PLAYER_HEAD : Material.SKELETON_SKULL);
        i.editMeta(m -> { m.displayName(name.decoration(TextDecoration.ITALIC, false)); m.lore(lore); if (online && m instanceof SkullMeta s) { Player o = Bukkit.getPlayerExact(owner); if (o != null) s.setPlayerProfile(o.getPlayerProfile()); } m.addItemFlags(org.bukkit.inventory.ItemFlag.values()); });
        return i;
    }
    void friendsMenu(Player p) {
        Ui.Menu m = new Ui.Menu("Friends", 6); int slot = 0;
        for (UUID from : requests.getOrDefault(p.getUniqueId(), Set.of())) {
            if (slot >= 9) break; String n = name(from);
            m.put(slot++, head(n, Component.text(n, NamedTextColor.YELLOW), List.of(Ui.plain("Wants to be your friend", NamedTextColor.GRAY), Component.empty(), Ui.plain("Left click: accept", NamedTextColor.GREEN), Ui.plain("Right click: deny", NamedTextColor.RED)), Bukkit.getPlayer(from) != null),
                c -> { if (c.isRightClick()) requests.getOrDefault(p.getUniqueId(), new HashSet<>()).remove(from); else acceptFriend(p, n); friendsMenu(p); });
        }
        slot = 9; List<UUID> list = new ArrayList<>(profile(p).friends); list.sort(Comparator.comparing((UUID id) -> Bukkit.getPlayer(id) == null).thenComparing(this::name, String.CASE_INSENSITIVE_ORDER));
        for (UUID id : list) {
            if (slot >= 45) break; Player o = Bukkit.getPlayer(id); String n = name(id); Session s = o == null ? null : plugin.session(o);
            List<Component> lore = new ArrayList<>(List.of(Ui.plain(o == null ? "Offline" : s != null ? "Playing " + s.kit() : "In spawn", o == null ? NamedTextColor.RED : NamedTextColor.GREEN), Component.empty()));
            if (o != null) { lore.add(Ui.plain("Left click: duel", NamedTextColor.YELLOW)); lore.add(Ui.plain("Right click: invite to party", NamedTextColor.LIGHT_PURPLE)); }
            lore.add(Ui.plain("Shift click: remove friend", NamedTextColor.RED));
            m.put(slot++, head(n, Component.text(n, o == null ? NamedTextColor.GRAY : NamedTextColor.GREEN), lore, o != null), c -> {
                if (c.isShiftClick()) { friendCommand(p, new String[]{"remove", n}); friendsMenu(p); return; }
                Player now = Bukkit.getPlayer(id); if (now == null) return; p.closeInventory();
                if (c.isRightClick()) invite(p, n); else if (plugin.session(p) == null) Ui.duelKit(plugin, p, now);
            });
        }
        if (list.isEmpty()) m.put(22, Ui.icon(Material.PAPER, Component.text("No friends yet", NamedTextColor.GRAY), "/friend add <player>"), null);
        m.put(49, Ui.icon(Material.WRITABLE_BOOK, Component.text("Add a friend", NamedTextColor.GREEN), "Type /friend add <player>"), c -> { p.closeInventory(); p.sendMessage(friend("Type ", NamedTextColor.GRAY).append(Component.text("/friend add <player>", NamedTextColor.WHITE).clickEvent(ClickEvent.suggestCommand("/friend add ")))); });
        p.openInventory(m.inv);
    }

    /* ---------- messages ---------- */
    void message(Player p, String to, String text) {
        Player t = online(p, to); if (t == null) return;
        if (text.isBlank()) { p.sendMessage(Ui.bad("/msg <player> <message>")); return; }
        if (!allows(profile(t).settings().messages, t, p)) { p.sendMessage(Ui.bad(t.getName() + " isn't taking messages" + (profile(t).settings().messages == 1 ? " from non-friends." : "."))); return; }
        p.sendMessage(Component.text("To " + t.getName() + ": ", NamedTextColor.LIGHT_PURPLE).append(Component.text(text, NamedTextColor.GRAY)));
        t.sendMessage(Component.text("From " + p.getName() + ": ", NamedTextColor.LIGHT_PURPLE).append(Component.text(text, NamedTextColor.GRAY)).clickEvent(ClickEvent.suggestCommand("/msg " + p.getName() + " ")));
        t.playSound(t, Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1.8f);
        replyTo.put(t.getUniqueId(), p.getUniqueId()); replyTo.put(p.getUniqueId(), t.getUniqueId());
    }
    void reply(Player p, String text) { UUID to = replyTo.get(p.getUniqueId()); Player t = to == null ? null : Bukkit.getPlayer(to); if (t == null) { p.sendMessage(Ui.bad("Nobody to reply to.")); return; } message(p, t.getName(), text); }

    /* ---------- parties ---------- */
    void partyCommand(Player p, String[] a) {
        String sub = a.length == 0 ? "menu" : a[0].toLowerCase(Locale.ROOT); String arg = a.length > 1 ? a[1] : null;
        switch (sub) {
            case "menu" -> partyMenu(p);
            case "create" -> create(p);
            case "invite", "inv" -> invite(p, arg);
            case "join", "accept" -> join(p, arg);
            case "leave" -> leaveParty(p, false);
            case "kick" -> kick(p, arg);
            case "disband" -> disband(p);
            case "public", "open" -> open(p, true);
            case "private", "close" -> open(p, false);
            case "list", "info" -> list(p);
            case "leader", "transfer" -> transfer(p, arg);
            case "chat", "c" -> chat(p, String.join(" ", Arrays.copyOfRange(a, 1, a.length)));
            case "split", "ffa" -> { String kit = a.length > 1 ? Kits.find(String.join("", Arrays.copyOfRange(a, 1, a.length))) : null; if (kit == null) kitMenu(p, sub.equals("split") ? "Party Split" : "Party FFA", k -> fight(p, k, sub.equals("split"))); else fight(p, kit, sub.equals("split")); }
            case "duel" -> { if (arg == null) { p.sendMessage(Ui.bad("/party duel <leader> [kit]")); return; } String kit = a.length > 2 ? Kits.find(String.join("", Arrays.copyOfRange(a, 2, a.length))) : null; if (kit == null) kitMenu(p, "Party Duel", k -> partyDuel(p, arg, k)); else partyDuel(p, arg, kit); }
            case "acceptduel" -> acceptDuel(p, arg);
            default -> { if (a.length == 1) invite(p, a[0]); else p.sendMessage(Ui.bad("/party <create|invite|join|leave|kick|disband|public|list|split|ffa|duel|chat>")); }
        }
    }
    Party create(Player p) {
        Party have = partyOf(p); if (have != null) { p.sendMessage(Ui.bad("You're already in a party.")); return have; }
        Party party = new Party(); party.leader = p.getUniqueId(); party.members.add(p.getUniqueId()); parties.put(p.getUniqueId(), party);
        p.sendMessage(party("Party created! Invite people with /party invite <player>.", NamedTextColor.GREEN)); plugin.lobbyItems(p); return party;
    }
    private boolean leader(Player p, Party party) { if (party == null) { p.sendMessage(Ui.bad("You're not in a party. /party create")); return false; } if (!party.leader.equals(p.getUniqueId())) { p.sendMessage(Ui.bad("Only the party leader can do that.")); return false; } return true; }
    void invite(Player p, String name) {
        Party party = partyOf(p); if (party == null) party = create(p); if (!leader(p, party)) return;
        Player t = online(p, name); if (t == null) return;
        if (party.members.contains(t.getUniqueId())) { p.sendMessage(Ui.bad(t.getName() + " is already in your party.")); return; }
        if (!allows(profile(t).settings().partyInvites, t, p)) { p.sendMessage(Ui.bad(t.getName() + " isn't taking party invites" + (profile(t).settings().partyInvites == 1 ? " from non-friends." : "."))); return; }
        party.invited.add(t.getUniqueId());
        tell(party, party(p.getName() + " invited " + t.getName() + ".", NamedTextColor.YELLOW));
        t.sendMessage(party(p.getName() + " invited you to their party. ", NamedTextColor.WHITE).append(button("Join", NamedTextColor.GREEN, "/party join " + p.getName(), "Join " + p.getName() + "'s party")));
        t.playSound(t, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
    }
    void join(Player p, String leaderName) {
        if (leaderName == null) { p.sendMessage(Ui.bad("/party join <leader>")); return; }
        Player l = Bukkit.getPlayerExact(leaderName); Party party = l == null ? null : partyOf(l);
        if (party == null) { p.sendMessage(Ui.bad(leaderName + " doesn't have a party.")); return; }
        if (partyOf(p) == party) { p.sendMessage(Ui.bad("You're already in that party.")); return; }
        if (!party.open && !party.invited.contains(p.getUniqueId())) { p.sendMessage(Ui.bad("You need an invite to that party.")); return; }
        if (party.members.size() >= MAX_PARTY) { p.sendMessage(Ui.bad("That party is full.")); return; }
        if (partyOf(p) != null) leaveParty(p, false);
        party.invited.remove(p.getUniqueId()); party.members.add(p.getUniqueId()); parties.put(p.getUniqueId(), party);
        tell(party, party(p.getName() + " joined the party. (" + party.members.size() + "/" + MAX_PARTY + ")", NamedTextColor.GREEN)); if (plugin.session(p) == null) plugin.lobbyItems(p);
    }
    void leaveParty(Player p, boolean quit) {
        Party party = partyOf(p); if (party == null) { if (!quit) p.sendMessage(Ui.bad("You're not in a party.")); return; }
        party.members.remove(p.getUniqueId()); parties.remove(p.getUniqueId());
        if (!quit) { p.sendMessage(party("You left the party.", NamedTextColor.YELLOW)); if (plugin.session(p) == null) plugin.lobbyItems(p); }
        if (party.members.isEmpty()) return;
        tell(party, party(p.getName() + " left the party.", NamedTextColor.YELLOW));
        if (party.leader.equals(p.getUniqueId())) { party.leader = party.members.iterator().next(); tell(party, party(name(party.leader) + " is the new leader.", NamedTextColor.GOLD)); }
    }
    void kick(Player p, String name) {
        Party party = partyOf(p); if (!leader(p, party)) return; UUID id = name == null ? null : party.members.stream().filter(u -> name(u).equalsIgnoreCase(name)).findFirst().orElse(null);
        if (id == null || id.equals(p.getUniqueId())) { p.sendMessage(Ui.bad(name + " isn't in your party.")); return; }
        party.members.remove(id); parties.remove(id); tell(party, party(name(id) + " was kicked.", NamedTextColor.RED));
        Player o = Bukkit.getPlayer(id); if (o != null) { o.sendMessage(party("You were kicked from the party.", NamedTextColor.RED)); if (plugin.session(o) == null) plugin.lobbyItems(o); }
    }
    void disband(Player p) {
        Party party = partyOf(p); if (!leader(p, party)) return;
        tell(party, party("The party was disbanded.", NamedTextColor.RED));
        for (UUID id : List.copyOf(party.members)) { parties.remove(id); Player o = Bukkit.getPlayer(id); if (o != null && plugin.session(o) == null) plugin.lobbyItems(o); }
        party.members.clear();
    }
    void transfer(Player p, String name) {
        Party party = partyOf(p); if (!leader(p, party)) return; UUID id = name == null ? null : party.members.stream().filter(u -> name(u).equalsIgnoreCase(name)).findFirst().orElse(null);
        if (id == null) { p.sendMessage(Ui.bad(name + " isn't in your party.")); return; }
        party.leader = id; tell(party, party(name(id) + " is the new leader.", NamedTextColor.GOLD));
    }
    void open(Player p, boolean open) {
        Party party = partyOf(p); if (party == null) party = create(p); if (!leader(p, party)) return;
        party.open = open; tell(party, party(open ? "The party is now public. Anyone can join." : "The party is now private.", NamedTextColor.YELLOW));
        if (open) announce(party);
    }
    private void announce(Party party) {
        party.announced = System.currentTimeMillis(); String l = name(party.leader);
        Component c = Component.text("(" + party.members.size() + "/" + MAX_PARTY + ") ", NamedTextColor.DARK_GRAY).append(Component.text(l, NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD)).append(Component.text(" is hosting a public party! ", NamedTextColor.WHITE)).append(button("✔ Join", NamedTextColor.GREEN, "/party join " + l, "Join " + l + "'s party"));
        for (Player o : Bukkit.getOnlinePlayers()) if (partyOf(o) != party) o.sendMessage(c);
    }
    void list(Player p) {
        Party party = partyOf(p); if (party == null) { p.sendMessage(Ui.bad("You're not in a party. /party create")); return; }
        p.sendMessage(party("Party (" + party.members.size() + "/" + MAX_PARTY + ", " + (party.open ? "public" : "private") + ")", NamedTextColor.WHITE));
        for (UUID id : party.members) p.sendMessage(Component.text("  " + (id.equals(party.leader) ? "★ " : "• ") + name(id), Bukkit.getPlayer(id) == null ? NamedTextColor.GRAY : id.equals(party.leader) ? NamedTextColor.GOLD : NamedTextColor.WHITE));
    }
    void chat(Player p, String text) {
        Party party = partyOf(p); if (party == null) { p.sendMessage(Ui.bad("You're not in a party.")); return; } if (text.isBlank()) { p.sendMessage(Ui.bad("/pc <message>")); return; }
        tell(party, tag("Party", NamedTextColor.LIGHT_PURPLE).append(Component.text(p.getName() + ": ", NamedTextColor.LIGHT_PURPLE).decoration(TextDecoration.BOLD, false)).append(Component.text(text, NamedTextColor.WHITE).decoration(TextDecoration.BOLD, false)));
    }
    /** Everyone in the party must be online and in spawn. */
    private List<Player> ready(Player p, Party party) {
        List<Player> ps = members(party);
        for (Player m : ps) if (plugin.session(m) != null) { p.sendMessage(Ui.bad(m.getName() + " is still busy. Everyone needs to be in spawn.")); return null; }
        return ps;
    }
    void fight(Player p, String kit, boolean split) {
        Party party = partyOf(p); if (!leader(p, party)) return; List<Player> ps = ready(p, party); if (ps == null) return;
        if (ps.size() < 2) { p.sendMessage(Ui.bad("You need at least 2 people in the party.")); return; }
        List<Player> shuffled = new ArrayList<>(ps); Collections.shuffle(shuffled); List<List<Player>> teams = new ArrayList<>();
        if (split) {
            teams.add(new ArrayList<>()); teams.add(new ArrayList<>());
            for (Player m : shuffled) { Integer side = party.sides.get(m.getUniqueId()); if (side != null) teams.get(side).add(m); } // the teams the leader picked
            for (Player m : shuffled) if (!party.sides.containsKey(m.getUniqueId())) teams.get(teams.get(0).size() <= teams.get(1).size() ? 0 : 1).add(m); // anyone not picked fills the smaller team
            if (teams.get(0).isEmpty() || teams.get(1).isEmpty()) { p.sendMessage(Ui.bad("Both teams need at least one player. Change the teams in the party menu.")); return; }
        }
        else for (Player m : shuffled) teams.add(new ArrayList<>(List.of(m)));
        if (!plugin.teamFight(kit, split ? "Party Split" : "Party FFA", teams)) p.sendMessage(Ui.bad("All arenas are busy. Try again in a moment."));
    }
    void partyDuel(Player p, String name, String kit) {
        Party party = partyOf(p); if (!leader(p, party)) return; Player t = online(p, name); if (t == null) return; Party other = partyOf(t);
        if (other == null || other == party || !other.leader.equals(t.getUniqueId())) { p.sendMessage(Ui.bad(t.getName() + " isn't leading another party.")); return; }
        partyDuels.put(t.getUniqueId(), new PartyDuel(p.getUniqueId(), kit, System.currentTimeMillis() + 60_000));
        tell(party, party("Party duel (" + kit + ") sent to " + t.getName() + "'s party.", NamedTextColor.YELLOW));
        t.sendMessage(party(p.getName() + "'s party (" + party.members.size() + ") wants a " + kit + " party duel. ", NamedTextColor.WHITE).append(button("Accept", NamedTextColor.GREEN, "/party acceptduel " + p.getName(), "Fight their party")));
    }
    void acceptDuel(Player p, String name) {
        PartyDuel d = partyDuels.get(p.getUniqueId()); Player from = d == null ? null : Bukkit.getPlayer(d.from());
        if (d == null || from == null || d.until() < System.currentTimeMillis() || name != null && !from.getName().equalsIgnoreCase(name)) { p.sendMessage(Ui.bad("That party duel has run out.")); return; }
        Party mine = partyOf(p), theirs = partyOf(from); if (!leader(p, mine) || theirs == null || !theirs.leader.equals(from.getUniqueId())) return;
        List<Player> a = ready(p, theirs), b = a == null ? null : ready(p, mine); if (a == null || b == null) return;
        partyDuels.remove(p.getUniqueId());
        if (!plugin.teamFight(d.kit(), "Party Duel", List.of(new ArrayList<>(a), new ArrayList<>(b)))) p.sendMessage(Ui.bad("All arenas are busy. Try again in a moment."));
    }

    /* ---------- menus ---------- */
    void partyMenu(Player p) {
        Party party = partyOf(p);
        if (party == null) {
            Ui.Menu m = new Ui.Menu("Create Party", 3);
            m.put(11, Ui.icon(Material.GOAT_HORN, Component.text("Create Party", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD), "Start a party and invite friends", "", "Click to create"), c -> { create(p); partyMenu(p); });
            m.put(15, Ui.icon(Material.OAK_SIGN, Component.text("Join a public party", NamedTextColor.GREEN, TextDecoration.BOLD), "Click [Join] on a public party in chat,", "or /party join <leader>"), null);
            p.openInventory(m.inv); return;
        }
        boolean lead = party.leader.equals(p.getUniqueId());
        Ui.Menu m = new Ui.Menu("Party (" + party.members.size() + "/" + MAX_PARTY + ")", 6); int slot = 0;
        for (UUID id : party.members) { String n = name(id); boolean l = id.equals(party.leader); m.put(slot++, head(n, Component.text((l ? "★ " : "") + n, l ? NamedTextColor.GOLD : NamedTextColor.WHITE), lead && !l ? List.of(Ui.plain("Left click: make leader", NamedTextColor.YELLOW), Ui.plain("Shift click: kick", NamedTextColor.RED)) : List.of(Ui.plain(l ? "Party leader" : "Member", NamedTextColor.GRAY)), Bukkit.getPlayer(id) != null), lead && !l ? c -> { if (c.isShiftClick()) kick(p, n); else transfer(p, n); partyMenu(p); } : null); }
        if (lead) {
            m.put(29, Ui.icon(Material.IRON_SWORD, Component.text("Party Split", NamedTextColor.RED, TextDecoration.BOLD), "Two teams: you choose who's on which", "", "Click to pick the teams"), c -> teamMenu(p));
            m.put(31, Ui.icon(Material.NETHER_STAR, Component.text("Party FFA", NamedTextColor.GOLD, TextDecoration.BOLD), "Everyone for themselves", "", "Click to pick a kit"), c -> kitMenu(p, "Party FFA", k -> fight(p, k, false)));
            m.put(33, Ui.icon(Material.SHIELD, Component.text("Party Duel", NamedTextColor.AQUA, TextDecoration.BOLD), "Fight another party", "", "/party duel <their leader>"), c -> { p.closeInventory(); p.sendMessage(party("Type ", NamedTextColor.GRAY).append(Component.text("/party duel <leader>", NamedTextColor.WHITE).clickEvent(ClickEvent.suggestCommand("/party duel ")))); });
            m.put(45, Ui.icon(party.open ? Material.LIME_DYE : Material.GRAY_DYE, Component.text("Public: " + (party.open ? "ON" : "OFF"), party.open ? NamedTextColor.GREEN : NamedTextColor.GRAY, TextDecoration.BOLD), "Anyone can join a public party", "", "Click to change"), c -> { open(p, !party.open); partyMenu(p); });
            m.put(47, Ui.icon(Material.WRITABLE_BOOK, Component.text("Invite", NamedTextColor.GREEN, TextDecoration.BOLD), "Pick someone online"), c -> inviteMenu(p));
            m.put(53, Ui.icon(Material.BARRIER, Component.text("Disband", NamedTextColor.RED, TextDecoration.BOLD)), c -> { disband(p); p.closeInventory(); });
        } else m.put(53, Ui.icon(Material.BARRIER, Component.text("Leave Party", NamedTextColor.RED, TextDecoration.BOLD)), c -> { leaveParty(p, false); p.closeInventory(); });
        m.put(49, Ui.icon(Material.PAPER, Component.text("Party chat", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD), "/pc <message>"), null);
        p.openInventory(m.inv);
    }
    /** Party Split: click members to move them between red and blue, or shuffle, then pick a kit. */
    void teamMenu(Player p) {
        Party party = partyOf(p); if (!leader(p, party)) return;
        party.sides.keySet().retainAll(party.members);
        Ui.Menu m = new Ui.Menu("Party Split Teams", 6); int red = 0, blue = 0, none = 0;
        for (int c = 0; c < 9; c++) { m.put(c, Ui.icon(c < 4 ? Material.RED_STAINED_GLASS_PANE : c > 4 ? Material.BLUE_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE, Component.text(c < 4 ? "Red team" : c > 4 ? "Blue team" : "Not picked (fills the smaller team)", c < 4 ? NamedTextColor.RED : c > 4 ? NamedTextColor.BLUE : NamedTextColor.GRAY)), null); }
        for (UUID id : party.members) {
            Integer side = party.sides.get(id); String n = name(id);
            int slot = side == null ? 13 + 9 * none++ : side == 0 ? 9 + (red % 4) + 9 * (red++ / 4) : 14 + (blue % 4) + 9 * (blue++ / 4);
            if (slot >= 45) continue;
            m.put(slot, head(n, Component.text(n, side == null ? NamedTextColor.WHITE : side == 0 ? NamedTextColor.RED : NamedTextColor.BLUE), List.of(Ui.plain(side == null ? "Not picked" : side == 0 ? "Red team" : "Blue team", NamedTextColor.GRAY), Component.empty(), Ui.plain("Left click: red team", NamedTextColor.RED), Ui.plain("Right click: blue team", NamedTextColor.BLUE), Ui.plain("Shift click: not picked", NamedTextColor.GRAY)), Bukkit.getPlayer(id) != null),
                c -> { if (c.isShiftClick()) party.sides.remove(id); else party.sides.put(id, c.isRightClick() ? 1 : 0); p.playSound(p, Sound.UI_BUTTON_CLICK, 0.5f, 1.3f); teamMenu(p); });
        }
        m.put(46, Ui.icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> partyMenu(p));
        m.put(48, Ui.icon(Material.HOPPER, Component.text("Random teams", NamedTextColor.YELLOW, TextDecoration.BOLD), "Shuffle everyone into two even teams"), c -> { List<UUID> ids = new ArrayList<>(party.members); Collections.shuffle(ids); for (int i = 0; i < ids.size(); i++) party.sides.put(ids.get(i), i % 2); teamMenu(p); });
        m.put(49, Ui.icon(Material.BARRIER, Component.text("Clear", NamedTextColor.GRAY, TextDecoration.BOLD), "Nobody picked"), c -> { party.sides.clear(); teamMenu(p); });
        m.put(50, Ui.icon(Material.LIME_CONCRETE, Component.text("Start", NamedTextColor.GREEN, TextDecoration.BOLD), "Pick a kit and fight"), c -> kitMenu(p, "Party Split", k -> fight(p, k, true)));
        p.openInventory(m.inv);
    }
    private void inviteMenu(Player p) {
        Ui.Menu m = new Ui.Menu("Invite to Party", 6); int slot = 0; Party party = partyOf(p);
        for (Player o : Bukkit.getOnlinePlayers()) { if (slot >= 45) break; if (o.equals(p) || o.hasMetadata("NPC") || party != null && party.members.contains(o.getUniqueId())) continue; String n = o.getName(); m.put(slot++, head(n, Component.text(n, NamedTextColor.WHITE), List.of(Ui.plain("Click to invite", NamedTextColor.GREEN)), true), c -> { invite(p, n); partyMenu(p); }); }
        m.put(49, Ui.icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> partyMenu(p)); p.openInventory(m.inv);
    }
    private void kitMenu(Player p, String title, java.util.function.Consumer<String> pick) {
        Ui.Menu m = new Ui.Menu(title, 6); int slot = 0;
        for (Kits.Mode k : Kits.MODES.values()) { if (slot >= 45) break; m.put(slot++, Ui.icon(k.icon(), Component.text(k.name(), NamedTextColor.GOLD), "Click to fight"), c -> { p.closeInventory(); pick.accept(k.name()); }); }
        for (String id : plugin.customKits.ids(p)) { if (slot >= 45) break; m.put(slot++, Ui.icon(Material.CHEST, Component.text(id, NamedTextColor.AQUA), "Your custom kit", "Click to fight"), c -> { p.closeInventory(); pick.accept(id); }); }
        m.put(49, Ui.icon(Material.ARROW, Component.text("Back", NamedTextColor.GRAY)), c -> partyMenu(p)); p.openInventory(m.inv);
    }
}
