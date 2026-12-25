package za.tiernation.pvp;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Stun slam practice, after Ryxn's Stunslam Practice map: a quartz platform floating in the sky with a shield bot in the
 * middle that always faces you and keeps its shield up. Axe the shield to stun it, then land a falling mace hit before the
 * stun runs out. Three pads launch you: a low drop, a high drop, and lunge train (a random spot in the air, facing the bot).
 * Difficulty is the stun length: Easy 5 s, Medium 2.5 s, Hard 0.5 s. No fall damage. F starts over.
 */
public final class StunBot implements Session {
    static final int[] STUN = {100, 50, 10}; // ticks the shield stays down after an axe hit
    static final String[] STUN_TEXT = {"5 s", "2.5 s", "0.5 s"};
    /** Platform height above the arena floor: high enough that everything around it is open sky. */
    static final int UP = 100;
    private static List<String[]> layout;
    private final ThreadLocalRandom random = ThreadLocalRandom.current();
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final Player player; final int level;
    private Mannequin bot; private boolean ready, over, guard = true, flying; private int clock, streak, best, slams, broke = -1000, padWait;

    StunBot(TierNationPvP plugin, ArenaWorld.Arena arena, Player player, int level) {
        this.plugin = plugin; this.arena = arena; this.player = player; this.level = level;
        arena.load().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> { if (over) return; if (error != null) { player.sendMessage(Ui.bad("The arena did not load. Try again.")); close(); return; } arena.reset(); build(); ready = true; restart(false); }));
    }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public String kit() { return "Mace"; }
    @Override public boolean active(Player p) { return ready && !over; }
    @Override public boolean building() { return false; }
    @Override public List<String[]> info(Player p) { return List.of(new String[]{"stun slam", Training.LEVELS[level] + " (" + STUN_TEXT[level] + ")"}, new String[]{"streak", "" + streak}, new String[]{"best", "" + best}, new String[]{"reset", "F"}); }

    /* ---------- the platform ---------- */
    private Location centre() { return arena.at(0.5, UP + 1, 0.5, 0); }
    private Location at(double dx, double dy, double dz, float yaw, float pitch) { Location l = arena.at(0.5 + dx, UP + 1 + dy, 0.5 + dz, yaw); l.setPitch(pitch); return l; }
    /** Ryxn's platform, block for block, plus the three launch pads on the east side. */
    private void build() {
        for (String[] b : layout()) place(Integer.parseInt(b[0]), 0, Integer.parseInt(b[1]), Bukkit.createBlockData("minecraft:" + b[2]));
        BlockData plate = Material.HEAVY_WEIGHTED_PRESSURE_PLATE.createBlockData(), light = Material.WAXED_COPPER_BULB.createBlockData("[lit=true]");
        for (int z = -2; z <= 2; z += 2) place(7, 1, z, plate);
        place(8, 1, -4, light); place(8, 1, 4, light);
    }
    private void place(int dx, int dy, int dz, BlockData data) {
        Block b = arena.world().getBlockAt(arena.x + dx, ArenaWorld.FLOOR + UP + dy, arena.z + dz);
        arena.remember(b, b.getBlockData(), false); b.setBlockData(data, false);
    }
    static synchronized List<String[]> layout() {
        if (layout != null) return layout; List<String[]> out = new ArrayList<>();
        try (var in = StunBot.class.getResourceAsStream("/stunslam-platform.txt"); var r = new BufferedReader(new InputStreamReader(Objects.requireNonNull(in), StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) if (!line.isBlank()) out.add(line.trim().split(" ", 3));
        } catch (Exception e) { for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) if (dx * dx + dz * dz <= 144) out.add(new String[]{"" + dx, "" + dz, "smooth_quartz"}); }
        return layout = out;
    }
    /** On the platform, or in the open sky around it. Pearls can go anywhere in here. */
    boolean inside(Location l) { Location c = centre(); return l.getWorld() == c.getWorld() && l.getY() > c.getY() - 30 && l.getY() < c.getY() + 80 && Math.hypot(l.getX() - c.getX(), l.getZ() - c.getZ()) < 75; }

    /* ---------- a run ---------- */
    private Location start() { return at(-6, 0, 0, -90, 0); }
    void restart(boolean byKey) {
        if (!ready || over) return; streak = 0; broke = -1000; flying = false;
        TierNationPvP.fresh(player, GameMode.SURVIVAL); giveKit(); player.teleport(start());
        if (bot != null) bot.remove();
        bot = arena.world().spawn(centre(), Mannequin.class, m -> {
            m.setPersistent(false); m.setDescription(null); m.setImmovable(true); m.setGravity(false);
            m.customName(Component.text("Stunslam", NamedTextColor.WHITE, TextDecoration.BOLD)); m.setCustomNameVisible(true);
            ItemStack[] armor = plugin.kits.armor("Mace"); for (int i = 0; i < 4; i++) armor[i] = armor[i] == null ? null : KitEditor.trimmed(armor[i].clone(), new String[]{"dune:quartz", "silence:quartz", "snout:quartz", "dune:quartz"}[i]);
            m.getEquipment().setArmorContents(armor); m.getEquipment().setItemInMainHand(new ItemStack(Material.MACE)); m.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
            Avatars.mark(m);
        });
        shield(true);
        if (byKey) { player.playSound(player, Sound.UI_BUTTON_CLICK, 0.8f, 1); Ui.title(player, Component.empty(), Component.text("Reset", NamedTextColor.YELLOW), 0, 15, 5); }
        else player.sendMessage(Ui.line("Axe the shield, then hit with a falling mace within " + STUN_TEXT[level] + ". Pads on the east side: low drop, high drop, lunge train.", NamedTextColor.GRAY));
    }
    /** Ryxn's kit: wind burst maces, a sharp axe, a lunge spear, pearls and wind charges. */
    private void giveKit() {
        PlayerInventory inv = player.getInventory(); inv.clear();
        ItemStack mace = ench(Material.MACE, Enchantment.DENSITY, 5, Enchantment.WIND_BURST, 1), axe = ench(Material.NETHERITE_AXE, Enchantment.SHARPNESS, 5, null, 0),
            spear = ench(Material.NETHERITE_SPEAR, Enchantment.LUNGE, 3, Enchantment.SHARPNESS, 5), heavy = ench(Material.MACE, Enchantment.DENSITY, 5, Enchantment.WIND_BURST, 3);
        inv.setItem(0, axe); inv.setItem(1, mace); inv.setItem(2, spear); inv.setItem(3, new ItemStack(Material.WIND_CHARGE, 64)); inv.setItem(4, new ItemStack(Material.ENDER_PEARL, 16));
        inv.setItem(5, heavy); inv.setItem(7, new ItemStack(Material.GOLDEN_APPLE, 64)); inv.setItem(8, new ItemStack(Material.COOKED_BEEF, 64));
        inv.setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
        ItemStack[] armor = plugin.kits.armor("Mace"); if (armor != null) inv.setArmorContents(armor);
    }
    private static ItemStack ench(Material m, Enchantment a, int al, Enchantment b, int bl) { ItemStack i = new ItemStack(m); if (a != null) i.addUnsafeEnchantment(a, al); if (b != null) i.addUnsafeEnchantment(b, bl); i.addUnsafeEnchantment(Enchantment.UNBREAKING, 3); return i; }
    private void shield(boolean up) { guard = up; if (bot == null) return; if (up) bot.startUsingItem(EquipmentSlot.OFF_HAND); else bot.clearActiveItem(); }

    @Override public void tick() {
        if (!ready || over || bot == null) return; clock++;
        Location c = centre();
        if (!bot.isValid()) { restart(false); return; }
        if (bot.getLocation().distanceSquared(c) > 0.01) bot.teleport(c);
        // It always turns to face you, like Ryxn's bot.
        Vector to = player.getEyeLocation().toVector().subtract(bot.getEyeLocation().toVector()); double flat = Math.hypot(to.getX(), to.getZ());
        float yaw = (float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())); bot.setRotation(yaw, (float) -Math.toDegrees(Math.atan2(to.getY(), Math.max(0.1, flat)))); bot.setBodyYaw(yaw);
        if (!guard && clock - broke >= STUN[level]) shield(true);
        if (guard && !bot.isHandRaised()) bot.startUsingItem(EquipmentSlot.OFF_HAND);
        // Fell off: back on the platform. Losing the run only if you were mid attempt.
        if (!inside(player.getLocation())) { player.setFallDistance(0); player.setVelocity(new Vector()); player.teleport(start()); if (flying) miss("Fell off"); flying = false; }
        // Launch pads: standing on one sends you up.
        if (padWait > 0) padWait--;
        Block under = player.getLocation().getBlock();
        if (padWait == 0 && under.getType() == Material.HEAVY_WEIGHTED_PRESSURE_PLATE) launch(under.getZ() - arena.z);
        // A landing on the platform without a stun slam ends the attempt.
        if (flying && player.isOnGround() && player.getLocation().getY() < c.getY() + 0.6 && player.getFallDistance() == 0 && padWait < 30) { flying = false; if (clock - broke > STUN[level]) miss("Landed without a stun slam"); }
        if (!player.isOnGround() && player.getLocation().getY() > c.getY() + 3) flying = true;
        if (clock % 10 == 0) {
            Component bar = Component.text("Streak: ", NamedTextColor.GRAY).append(Component.text(streak, NamedTextColor.GREEN)).append(Component.text("  |  Stun: ", NamedTextColor.GRAY)).append(Component.text(STUN_TEXT[level], NamedTextColor.WHITE))
                .append(Component.text("  |  Reset (F)", NamedTextColor.GRAY));
            if (!guard) bar = Component.text("STUNNED ", NamedTextColor.GOLD, TextDecoration.BOLD).append(Component.text(String.format("%.1fs", Math.max(0, STUN[level] - (clock - broke)) / 20.0), NamedTextColor.YELLOW)).append(Component.text("  |  ", NamedTextColor.GRAY)).append(bar);
            player.sendActionBar(bar);
        }
    }
    /** Pad at z -2: low drop, z 0: high drop, z 2: lunge train. */
    private void launch(int z) {
        padWait = 40; player.setFallDistance(0); player.setVelocity(new Vector());
        if (z < -1) player.teleport(at(3.5, 15, 0, 90, 58));
        else if (z < 1) player.teleport(at(3.5, 57, 0, 90, 70));
        else {
            Location spot = at(random.nextInt(-34, 28), random.nextInt(27, 49), random.nextInt(-58, 20), 0, 0);
            Vector look = centre().toVector().add(new Vector(0, 1, 0)).subtract(spot.toVector()); spot.setDirection(look); player.teleport(spot);
            player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 10, 0, false, false));
        }
        flying = true; player.playSound(player, Sound.ENTITY_BREEZE_WIND_BURST, 1, 1.2f);
    }
    private void miss(String why) {
        if (streak > 0) { save(); Ui.title(player, Component.empty(), Component.text(why + " · streak " + streak + " over", NamedTextColor.RED), 0, 25, 8); }
        else player.sendActionBar(Component.text(why, NamedTextColor.RED));
        streak = 0;
    }

    @Override public boolean owns(Entity e) { return bot != null && e.equals(bot); }
    @Override public boolean attacked(Player p, Entity e) { return !active(p) || !owns(e); }
    @Override public void hit(Player p, EntityDamageByEntityEvent e) {
        Material with = p.getInventory().getItemInMainHand().getType(); boolean axe = with.name().endsWith("_AXE"); double fall = p.getFallDistance();
        e.setDamage(0); bot.setHealth(bot.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue());
        if (guard) {
            e.setCancelled(true);
            if (axe) {
                // Stunned: the shield goes down for the stun time. Everyone nearby hears it, like Ryxn's sound pack.
                shield(false); broke = clock; Location l = bot.getLocation();
                l.getWorld().playSound(l, Sound.ITEM_SHIELD_BREAK, 1.5f, 1); l.getWorld().playSound(l, Sound.ITEM_SHIELD_BLOCK, 4f, 0.5f);
                l.getWorld().spawnParticle(Particle.ITEM, bot.getEyeLocation(), 14, 0.3, 0.3, 0.3, 0.08, new ItemStack(Material.SHIELD));
            } else { bot.getWorld().playSound(bot.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); p.sendActionBar(Component.text("Blocked: axe the shield first", NamedTextColor.RED)); }
            return;
        }
        if (with != Material.MACE) return;
        int gap = clock - broke;
        if (gap > STUN[level]) { p.sendActionBar(Component.text("The stun ran out", NamedTextColor.YELLOW)); return; }
        if (fall <= 1.5) { p.sendActionBar(Component.text("Fall onto it with the mace", NamedTextColor.YELLOW)); return; }
        streak++; slams++; best = Math.max(best, streak); flying = false; shield(true); broke = -1000;
        bot.getWorld().spawnParticle(Particle.CRIT, bot.getEyeLocation(), 30, 0.4, 0.4, 0.4, 0.3); bot.getWorld().playSound(bot.getLocation(), Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1, 1);
        p.playSound(p, Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.2f + Math.min(streak, 10) * 0.08f);
        Ui.title(p, Component.empty(), Component.text("STUN SLAM", NamedTextColor.GREEN, TextDecoration.BOLD).append(Component.text("  " + gap * 50 + " ms · " + Math.round(fall) + " blocks", NamedTextColor.GRAY)), 0, 18, 6);
    }
    /** Pearls and wind charges come back so you can keep going. */
    @Override public void launched(Projectile pr) {
        Material m = pr instanceof WindCharge ? Material.WIND_CHARGE : pr instanceof EnderPearl ? Material.ENDER_PEARL : null; if (m == null) return;
        Bukkit.getScheduler().runTask(plugin, () -> { if (over) return; var inv = player.getInventory(); for (int i = 0; i < 36; i++) { ItemStack s = inv.getItem(i); if (s != null && s.getType() == m) { s.setAmount(Math.min(s.getMaxStackSize(), s.getAmount() + 1)); return; } } });
    }
    /** No fall damage here, and nothing else hurts you either. */
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) { return false; }
    @Override public void died(Player p) { restart(false); }
    private void save() { if (best > 0) plugin.profiles.drill(player.getUniqueId(), player.getName(), Training.Mode.STUN.name() + ":" + level, best); }
    @Override public void left(Player p) { save(); if (best > 0) p.sendMessage(Ui.line("Stun slam (" + Training.LEVELS[level] + ", " + STUN_TEXT[level] + " stun): best streak " + best + ", " + slams + " stun slams", NamedTextColor.GOLD)); close(); }
    @Override public void abort() { over = true; if (bot != null) bot.remove(); arena.reset(); }
    private void close() { if (over) return; over = true; if (bot != null) bot.remove(); plugin.toLobby(player); plugin.ended(this); arena.release(); }
}
