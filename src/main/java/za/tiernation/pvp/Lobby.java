package za.tiernation.pvp;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;

/** What lives in the spawn: the two hosts, the walk-in portals, and the floating title and leaderboards. */
final class Lobby {
    private static final TextColor BLUE = TextColor.color(0x3FA7FF);
    private final TierNationPvP plugin; private final World world; private final List<Entity> things = new ArrayList<>();
    private Mannequin play, train, bots, boards; private TextDisplay left, right; private int ticks;
    private final Set<UUID> inPortal = new HashSet<>(); private final Map<UUID, Long> used = new HashMap<>();

    Lobby(TierNationPvP plugin) {
        this.plugin = plugin; world = plugin.arenas.world;
        for (int x = -10; x <= 10; x++) for (int z = -10; z <= 10; z++) { world.getChunkAt(x, z); world.addPluginChunkTicket(x, z, plugin); }
        // Saved copies can only exist after a crash. Clear them so nothing is doubled.
        for (Entity e : world.getEntities()) if (!(e instanceof Player) && ArenaWorld.slotAt(e.getLocation().getBlockX(), e.getLocation().getBlockZ()) == 0) e.remove();
        if (SpawnData.present()) { custom(); return; }
        play = host(-12, "Play", "Ranked and casual", NamedTextColor.RED, Material.NETHERITE_SPEAR, "NETHERITE");
        train = host(12, "Training", "Drills with scores", NamedTextColor.GREEN, Material.DIAMOND_SWORD, "DIAMOND");
        bots = host(-6, -17, "Bot Fights", "Four levels, four gamemodes", NamedTextColor.DARK_GREEN, Material.NETHERITE_AXE, "IRON");
        boards = host(7, -17, "Leaderboards", "Top players in every gamemode", NamedTextColor.GOLD, Material.GOLDEN_HELMET, "GOLDEN");
        text(0.5, 4.6, -11, 1.7f, Component.text("Tiers", NamedTextColor.WHITE, TextDecoration.BOLD).append(Component.text("HQ", TextColor.color(0xFF3B3B), TextDecoration.BOLD)).append(Component.text("\n" + Kits.MODES.size() + " gamemodes, ranked and casual", NamedTextColor.WHITE).decoration(TextDecoration.BOLD, false)).append(Component.text("\nWalk into a portal, or use /play and /train", NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false)));
        String[] pitColor = {"#55C7FF", "#FF5555", "#FFAA33", "#B07CFF"}; double[][] at = {{3.5, 3.5}, {3.5, -3.5}, {-3.5, -3.5}, {-3.5, 3.5}};
        for (int k = 0; k < 4; k++) text(0.5 + at[k][0], 2.2, ArenaShape.PIT_Z + 0.5 + at[k][1], 1.1f, Component.empty().append(Kits.sprite(Ffa.KITS.get(k))).append(Component.text(" " + Ffa.KITS.get(k), TextColor.fromHexString(pitColor[k]), TextDecoration.BOLD)));
        text(0.5, 4.2, ArenaShape.PIT_Z + 0.5, 1.6f, Component.text("FFA", NamedTextColor.GOLD, TextDecoration.BOLD).append(Component.text("\nJump in a colour to fight", NamedTextColor.WHITE).decoration(TextDecoration.BOLD, false)));
        left = text(-9.5, 3.4, -13, 1.1f, Component.empty()); right = text(10.5, 3.4, -13, 1.1f, Component.empty()); boards();
    }
    /** The hand-built spawn: hosts round the plaza facing spawn, a title over the centrepiece, a label over each portal. */
    private void custom() {
        int[][] h = SpawnData.HOSTS;
        play = host(h[0][0], h[0][1], h[0][2], "Play", "Ranked and casual", NamedTextColor.RED, Material.NETHERITE_SPEAR, "NETHERITE");
        train = host(h[1][0], h[1][1], h[1][2], "Training", "Drills with scores", NamedTextColor.GREEN, Material.DIAMOND_SWORD, "DIAMOND");
        bots = host(h[2][0], h[2][1], h[2][2], "Bot Fights", "Four levels, four gamemodes", NamedTextColor.DARK_GREEN, Material.NETHERITE_AXE, "IRON");
        boards = host(h[3][0], h[3][1], h[3][2], "Leaderboards", "Top players in every gamemode", NamedTextColor.GOLD, Material.GOLDEN_HELMET, "GOLDEN");
        text(SpawnData.TITLE_X, SpawnData.TITLE_Y, SpawnData.TITLE_Z, 2.4f, Component.text("Tiers", NamedTextColor.WHITE, TextDecoration.BOLD).append(Component.text("HQ", TextColor.color(0xFF3B3B), TextDecoration.BOLD)).append(Component.text("\n" + Kits.MODES.size() + " gamemodes, ranked and casual", NamedTextColor.WHITE).decoration(TextDecoration.BOLD, false)).append(Component.text("\n" + SpawnData.CREDIT, NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false)));
        for (int i = 0; i < SpawnData.PORTALS.length; i++) { double px = SpawnData.PORTALS[i][0], pz = SpawnData.PORTALS[i][1], dx = SpawnData.PLAZA_X - px, dz = SpawnData.PLAZA_Z - pz, n = Math.hypot(dx, dz); // in front of the portal, towards the middle of the portal plaza
            text(px + dx / n * 3.5, 5.2, pz + dz / n * 3.5, 1.6f, Component.text(SpawnData.PORTAL_NAMES[i], TextColor.fromHexString(SpawnData.PORTAL_COLOURS[i]), TextDecoration.BOLD).append(Component.text("\nWalk in", NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false))); }
        double[][] b = SpawnData.BOARDS; left = text(b[0][0], b[0][1], b[0][2], 1.1f, Component.empty()); right = text(b[1][0], b[1][1], b[1][2], 1.1f, Component.empty()); boards();
    }
    private Mannequin host(int x, int y, int z, String name, String about, TextColor color, Material held, String armor) {
        Mannequin m = host(x, z, name, about, color, held, armor);
        double dx = SpawnData.SPAWN_X - (x + 0.5), dz = SpawnData.SPAWN_Z - (z + 0.5); float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        Location l = m.getLocation(); l.setY(ArenaWorld.FLOOR + y); l.setYaw(yaw); m.teleport(l); m.setBodyYaw(yaw); return m;
    }
    private Mannequin host(int x, String name, String about, TextColor color, Material held, String armor) { return host(x, ArenaShape.PORTAL_Z - 4, name, about, color, held, armor); }
    private Mannequin host(int x, int z, String name, String about, TextColor color, Material held, String armor) {
        Mannequin m = world.spawn(new Location(world, x + 0.5, ArenaWorld.FLOOR + 3, z + 0.5, 180, 0), Mannequin.class, n -> {
            n.setPersistent(false); n.setImmovable(true); n.setInvulnerable(true); n.customName(Component.text(name, color, TextDecoration.BOLD)); n.setCustomNameVisible(true); n.setDescription(Component.text(about, NamedTextColor.GRAY));
            String[] part = {"BOOTS", "LEGGINGS", "CHESTPLATE", "HELMET"}; n.getEquipment().setArmorContents(Arrays.stream(part).map(p -> new ItemStack(Material.valueOf(armor + "_" + p))).toArray(ItemStack[]::new)); n.getEquipment().setItemInMainHand(new ItemStack(held));
        });
        m.setBodyYaw(180); things.add(m); return m;
    }
    private TextDisplay text(double x, double y, double z, float size, Component text) {
        TextDisplay t = world.spawn(new Location(world, x, ArenaWorld.FLOOR + y, z), TextDisplay.class, d -> {
            d.setPersistent(false); d.setBillboard(Display.Billboard.VERTICAL); d.setShadowed(true); d.setBackgroundColor(Color.fromARGB(90, 0, 0, 0)); d.setLineWidth(400); d.text(text);
            var tr = d.getTransformation(); tr.getScale().set(size, size, size); d.setTransformation(tr);
        });
        things.add(t); return t;
    }
    /** Two boards that take turns through the gamemodes people have played ranked. */
    private void boards() {
        List<String> played = Kits.MODES.keySet().stream().filter(k -> !plugin.profiles.top(k, 1).isEmpty()).toList(); int page = ticks / 50;
        TextDisplay[] both = {left, right};
        for (int i = 0; i < 2; i++) {
            if (played.size() <= i) { both[i].text(Component.text("Leaderboard", BLUE, TextDecoration.BOLD).append(Component.text("\nWin a ranked match to be\nthe first name up here", NamedTextColor.GRAY).decoration(TextDecoration.BOLD, false))); continue; }
            String kit = played.get((page * 2 + i) % played.size()); if (i == 1 && played.size() % 2 == 1) kit = played.get((page * 2 + 1) % played.size());
            Component c = Component.empty().append(Kits.sprite(kit)).append(Component.text(" Top " + kit, NamedTextColor.GOLD, TextDecoration.BOLD)); int n = 0;
            for (var p : plugin.profiles.top(kit, 5)) c = c.append(Component.text("\n" + ++n + ". ", NamedTextColor.GRAY)).append(Component.text(p.name, NamedTextColor.WHITE)).append(Component.text("  " + p.ratings.get(kit).elo, BLUE));
            both[i].text(c);
        }
    }
    /** Every 4 ticks. */
    void tick() {
        if (++ticks % 50 == 0) boards();
        for (Player p : world.getPlayers()) {
            if (plugin.session(p) != null || p.getGameMode() == GameMode.SPECTATOR) continue;
            plugin.refillToys(p); keepIn(p);
            if (SpawnData.present()) { customPortals(p); continue; }
            Location l = p.getLocation(); double side = Math.abs(Math.abs(l.getX() - 0.5) - ArenaShape.PORTAL_X), z = l.getZ();
            boolean in = side < 2.4 && z > ArenaShape.PORTAL_Z - 1.2 && z < ArenaShape.PORTAL_Z + 2.4 && l.getY() < ArenaWorld.FLOOR + 6;
            if (!in) inPortal.remove(p.getUniqueId()); else if (inPortal.add(p.getUniqueId())) { p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1, 1); if (l.getX() < 0) Ui.play(plugin, p); else Ui.train(plugin, p); }
            if (l.getY() < ArenaWorld.FLOOR - 40) p.teleport(plugin.arenas.lobby());
            double px = l.getX() - 0.5, pz = l.getZ() - 0.5 - ArenaShape.PIT_Z;
            if (Math.hypot(px, pz) < ArenaShape.PIT_R + 0.6 && l.getY() < ArenaWorld.FLOOR - 1.5) { // fell into the FFA pit
                p.setFallDistance(0); plugin.ffa(p, Ffa.KITS.get(ArenaShape.pitKit(px, pz)));
                if (plugin.session(p) == null) p.teleport(plugin.arenas.lobby());
            }
        }
        if (ticks % 5 == 0 && SpawnData.present()) for (Player p : world.getPlayers()) if (plugin.session(p) == null) for (int i = 0; i < SpawnData.PORTALS.length; i++) p.spawnParticle(Particle.END_ROD, SpawnData.PORTALS[i][0], ArenaWorld.FLOOR + 4, SpawnData.PORTALS[i][1], 2, 1.2, 2, 1.2, 0.01);
        if (ticks % 2 == 0 && SpawnData.present()) { int[] d = SpawnData.FFA_DROP; double cx = (d[0] + d[2] + 1) / 2.0, cz = (d[1] + d[3] + 1) / 2.0; // the FFA drop glows like a portal
            for (Player p : world.getPlayers()) if (plugin.session(p) == null && p.getLocation().distanceSquared(new Location(world, cx, ArenaWorld.FLOOR, cz)) < 48 * 48) { p.spawnParticle(Particle.PORTAL, cx, ArenaWorld.FLOOR - 2, cz, 30, (d[2] - d[0]) / 2.5, 1.5, (d[3] - d[1]) / 2.5, 0.4); p.spawnParticle(Particle.REVERSE_PORTAL, cx, ArenaWorld.FLOOR - 4, cz, 10, (d[2] - d[0]) / 2.5, 0.5, (d[3] - d[1]) / 2.5, 0.05); } }
        if (ticks % 5 == 0 && !SpawnData.present()) for (Player p : world.getPlayers()) if (plugin.session(p) == null) { p.spawnParticle(Particle.CRIMSON_SPORE, -ArenaShape.PORTAL_X + 0.5, ArenaWorld.FLOOR + 3.5, ArenaShape.PORTAL_Z - 0.5, 8, 1.2, 1.8, 0.2, 0); p.spawnParticle(Particle.HAPPY_VILLAGER, ArenaShape.PORTAL_X + 0.5, ArenaWorld.FLOOR + 3.5, ArenaShape.PORTAL_Z - 0.5, 5, 1.2, 1.8, 0.2, 0); }
    }
    /** Walking into one of the build's portals opens its menu, once per visit. Falling off the island brings you back. */
    private void customPortals(Player p) {
        Location l = p.getLocation(); int hit = -1;
        for (int i = 0; i < SpawnData.PORTALS.length; i++) if (Math.hypot(l.getX() - SpawnData.PORTALS[i][0], l.getZ() - SpawnData.PORTALS[i][1]) < 3.2 && l.getY() < ArenaWorld.FLOOR + 6) hit = i;
        if (hit < 0) inPortal.remove(p.getUniqueId());
        else if (inPortal.add(p.getUniqueId())) {
            p.playSound(p, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1, 1);
            switch (hit) { case 0 -> Ui.queue(plugin, p, true); case 1 -> Ui.queue(plugin, p, false); case 2 -> Ui.train(plugin, p); case 3 -> Ui.ffa(plugin, p); default -> Ui.bot(plugin, p, 3); }
        }
        int[] d = SpawnData.FFA_DROP; // jumped into the FFA drop: back up to spawn with the FFA picker open, like walking into a portal
        if (l.getX() > d[0] - 0.3 && l.getX() < d[2] + 1.3 && l.getZ() > d[1] - 0.3 && l.getZ() < d[3] + 1.3 && l.getY() < ArenaWorld.FLOOR - 3) {
            p.setFallDistance(0); p.teleport(plugin.arenas.lobby()); p.playSound(p, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 1, 1.2f); Ui.ffa(plugin, p);
        }
        if (l.getY() < ArenaWorld.FLOOR - 40) { p.setFallDistance(0); p.teleport(plugin.arenas.lobby()); }
    }
    /** Spawn's edge: anyone flying out (elytra, rockets, wind charges) is pushed back in, and brought back if they still get far out. */
    static final int EDGE = 185, LOST = 222, CEILING = 185;
    private void keepIn(Player p) {
        Location l = p.getLocation(); double dx = l.getX() - 0.5, dz = l.getZ() - 0.5, d = Math.hypot(dx, dz);
        if (d > 450) return; // somewhere else on purpose (the kit room, a check box)
        if (d > LOST || l.getY() > ArenaWorld.FLOOR + CEILING + 30) { p.setGliding(false); p.setFallDistance(0); p.teleport(plugin.arenas.lobby()); p.sendActionBar(Component.text("You can't leave spawn", NamedTextColor.RED)); return; }
        org.bukkit.util.Vector v = p.getVelocity(); boolean push = false;
        if (d > EDGE) { double out = (v.getX() * dx + v.getZ() * dz) / d; if (out > -0.6) { v = v.subtract(new org.bukkit.util.Vector(dx / d, 0, dz / d).multiply(out + 0.9)); push = true; } }
        if (l.getY() > ArenaWorld.FLOOR + CEILING && v.getY() > -0.4) { v.setY(-0.5); push = true; }
        if (push) { p.setVelocity(v); p.sendActionBar(Component.text("You can't leave spawn", NamedTextColor.RED)); }
    }
    /** Someone clicked an entity in the lobby. True when it was one of the hosts. */
    boolean use(Player p, Entity e) {
        if (!e.equals(play) && !e.equals(train) && !e.equals(bots) && !e.equals(boards)) return false;
        long now = System.currentTimeMillis(); if (now - used.getOrDefault(p.getUniqueId(), 0L) < 400) return true;
        used.put(p.getUniqueId(), now); Bukkit.getScheduler().runTask(plugin, () -> { if (!p.isOnline() || plugin.session(p) != null) return; if (e.equals(play)) Ui.play(plugin, p); else if (e.equals(train)) Ui.train(plugin, p); else if (e.equals(bots)) Ui.bot(plugin, p, 3); else Ui.top(plugin, p); });
        return true;
    }
    void remove() { things.forEach(Entity::remove); things.clear(); }
}
