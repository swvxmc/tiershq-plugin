package za.tiernation.pvp;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;

/** Solo practice: 30 second drills with a score. */
public final class Training implements Session {
    public enum Mode {
        AIM("Aim", Material.TARGET, "Hit the slime, it jumps somewhere new"),
        CRITS("Crits", Material.DIAMOND_SWORD, "Only charged critical hits count"),
        TRACK("Tracking", Material.SPYGLASS, "Land charged hits on a strafing target"),
        MACE("Mace smash", Material.MACE, "Launch with wind charges. Score = blocks fallen"),
        TOTEM("Totem refill", Material.TOTEM_OF_UNDYING, "Get the totem into your off hand fast"),
        STUN("Stun slam bot", Material.NETHERITE_AXE, "Ryxn-style sky platform: axe the shield, then a falling mace. Easy 5 s, Medium 2.5 s, Hard 0.5 s stun"),
        SHIELD("Shield break", Material.SHIELD, "Shield up: axe. Shield down: sword"),
        LUNGE("Lunge", Material.NETHERITE_SPEAR, "Spear a target that keeps moving far away"),
        HOTBAR("Hotbar", Material.CLOCK, "Switch to the item it names"),
        POT("Quick heal", Material.SPLASH_POTION, "Splash back to full health fast"),
        RACE("Lunge swap race", Material.NETHERITE_SPEAR, "Lunge-swap to the finish line as fast as you can. Score = lunges a second"),
        LUNGE_MACE("Lunge mace bot", Material.MACE, "The bot is a few lunges away: lunge to it and mace it. Hard: it has a shield"),
        DTAP("Spear D-tap", Material.TOTEM_OF_UNDYING, "Spear the bot to pop its totem, then hit again fast to finish it"),
        BACKSTAB("Mace backstab", Material.SHIELD, "Hit the bot to launch up, get behind it and mace its back. Don't land or get blocked");
        final String title, about; final Material icon;
        Mode(String title, Material icon, String about) { this.title = title; this.icon = icon; this.about = about; }
    }
    static final String[] LEVELS = {"Easy", "Medium", "Hard"};
    private static final int DRILL_TICKS = 30 * 20;
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final Player player; final Mode mode; final int level;
    private final ThreadLocalRandom random = ThreadLocalRandom.current();
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    private LivingEntity target; private boolean ready, over; private int clock = -60, score, misses;
    private int lunges, swapped, lastLunge = -1000, lastSwap = -1000, swingAt = -1000, streak, bestStreak, popAt = -1000; private double swingSpeed; private boolean airborne, finished;
    private int strafe = 1, strafeFor; private int totemWait, want = -1, flip = 40, broke = -100; private boolean guard; private long popped; private double totemTotal;

    Training(TierNationPvP plugin, ArenaWorld.Arena arena, Player player, Mode mode, int level) {
        this.plugin = plugin; this.arena = arena; this.player = player; this.mode = mode; this.level = level;
        arena.load().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (over) return;
            if (error != null) { player.sendMessage(Ui.bad("The training room did not load. Try again.")); close(); return; }
            arena.reset(); setup(); player.showBossBar(bar); ready = true;
        }));
    }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public String kit() { return mode == Mode.MACE || mode == Mode.STUN || mode == Mode.BACKSTAB ? "Mace" : mode == Mode.LUNGE || mode == Mode.RACE || mode == Mode.LUNGE_MACE || mode == Mode.DTAP ? "Spear Mace" : "Sword"; }
    @Override public boolean active(Player p) { return ready && !over && clock >= 0; }
    @Override public boolean building() { return false; }
    @Override public List<String[]> info(Player p) { return List.of(new String[]{"drill", mode.title}, new String[]{"level", LEVELS[level]}, new String[]{"score", "" + score}, new String[]{"missed", "" + misses}, new String[]{"time", Math.max(0, (DRILL_TICKS - Math.max(0, clock)) / 20) + "s"}); }

    private void setup() {
        TierNationPvP.fresh(player, GameMode.SURVIVAL);
        player.teleport(mode == Mode.RACE ? arena.at(-18.5, 1, 0.5, -90) : arena.at(0.5, 1, -7.5, 0));
        var inv = player.getInventory();
        switch (mode) {
            case MACE -> { inv.setItem(0, Kits.item(Material.MACE, 1)); inv.setItem(1, Kits.item(Material.WIND_CHARGE, 64)); }
            case STUN -> { inv.setItem(0, Kits.item(Material.NETHERITE_AXE, 1)); inv.setItem(1, Kits.item(Material.MACE, 1)); inv.setItem(2, Kits.item(Material.WIND_CHARGE, 64)); }
            case SHIELD -> { inv.setItem(0, Kits.item(Material.DIAMOND_SWORD, 1)); inv.setItem(1, Kits.item(Material.DIAMOND_AXE, 1)); }
            case LUNGE -> { inv.setItem(0, Kits.item(Material.NETHERITE_SWORD, 1)); inv.setItem(1, Kits.item("netherite_spear:S5,J3,U3")); }
            case HOTBAR -> { Material[] m = {Material.NETHERITE_SWORD, Material.NETHERITE_AXE, Material.ENDER_PEARL, Material.GOLDEN_APPLE, Material.MACE, Material.WIND_CHARGE, Material.SHIELD, Material.TOTEM_OF_UNDYING, Material.COBWEB}; for (int i = 0; i < 9; i++) inv.setItem(i, Kits.item(m[i], 1)); }
            case TOTEM, POT -> {}
            case RACE -> { inv.setItem(0, Kits.item(Material.NETHERITE_SWORD, 1)); inv.setItem(1, lungeSpear()); }
            case LUNGE_MACE -> { inv.setItem(0, lungeSpear()); inv.setItem(1, Kits.item("mace:Y5,U3")); if (level == 2) inv.setItem(2, Kits.item("netherite_axe:S5,U3")); effects(); }
            case DTAP -> { inv.setItem(0, lungeSpear()); inv.setItem(1, Kits.item("netherite_sword:S5,U3")); effects(); }
            case BACKSTAB -> { inv.setItem(0, Kits.item("mace:Y5,U3")); inv.setItem(1, lungeSpear()); effects(); }
            default -> inv.setItem(0, Kits.item(Material.DIAMOND_SWORD, 1));
        }
        inv.setHeldItemSlot(0); spawn();
    }
    private ItemStack lungeSpear() { ItemStack s = Kits.item("netherite_spear:S5,J3,U3"); s.setData(io.papermc.paper.datacomponent.DataComponentTypes.MINIMUM_ATTACK_CHARGE, 0f); return s; }
    private void effects() { player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SPEED, DRILL_TICKS + 200, 1, false, false, true)); player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.STRENGTH, DRILL_TICKS + 200, 1, false, false, true)); }
    private void spawn() {
        if (target != null) target.remove();
        target = null;
        if (mode == Mode.TOTEM || mode == Mode.HOTBAR || mode == Mode.POT || mode == Mode.RACE) return;
        if (mode == Mode.AIM) {
            target = arena.world().spawn(arena.at(0.5, 2, 0, 0), Slime.class, s -> { s.setSize(3 - level); s.setAI(false); s.setGravity(false); s.setGlowing(true); s.setPersistent(false); });
            jump(); return;
        }
        target = arena.world().spawn(arena.at(0.5, 1, 4.5, 180), Mannequin.class, m -> {
            m.setImmovable(mode != Mode.TRACK); m.setPersistent(false); m.setDescription(null); m.customName(Component.text("Target", NamedTextColor.RED)); m.setCustomNameVisible(true);
            if (mode == Mode.STUN || mode == Mode.SHIELD || mode == Mode.BACKSTAB || mode == Mode.LUNGE_MACE && level == 2) m.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
            if (mode == Mode.DTAP) m.getEquipment().setItemInMainHand(new ItemStack(Material.TOTEM_OF_UNDYING));
            if (mode == Mode.BACKSTAB || mode == Mode.LUNGE_MACE || mode == Mode.DTAP) m.customName(Component.text(mode == Mode.BACKSTAB ? "Backstab Bot" : mode == Mode.DTAP ? "D-Tap Bot" : "Lunge Mace Bot", NamedTextColor.LIGHT_PURPLE));
        });
        if (mode == Mode.STUN || mode == Mode.BACKSTAB || mode == Mode.LUNGE_MACE && level == 2) guard(true);
        if (mode == Mode.LUNGE_MACE) lunges(new int[]{2, 3, 4}[level]); // so many lunges away
    }
    /** Puts the aim target at a new spot within reach. */
    private void jump() {
        double yaw = Math.toRadians(random.nextDouble(-55, 56) * (0.6 + level * 0.3)), dist = 2.3;
        target.teleport(player.getLocation().clone().add(-Math.sin(yaw + Math.toRadians(player.getYaw())) * dist, random.nextDouble(0.2, 1.7), Math.cos(yaw + Math.toRadians(player.getYaw())) * dist));
    }

    @Override public void tick() {
        if (!ready || over) return;
        clock++;
        if (!arena.inside(player.getLocation())) player.teleport(arena.at(0.5, 1, -7.5, 0));
        if (clock < 0) { if (clock % 20 == 0) Ui.title(player, Component.text(-clock / 20, NamedTextColor.YELLOW), Component.text(mode.about, NamedTextColor.GRAY), 0, 22, 4); return; }
        if (clock == 0) { Ui.title(player, Component.text("GO!", NamedTextColor.GREEN), Component.empty(), 0, 12, 6); if (mode == Mode.TOTEM) totemWait = 20; }
        if (mode == Mode.TRACK) strafeTarget();
        switch (mode) { case TOTEM -> totem(); case HOTBAR -> hotbar(); case POT -> potion(); case STUN, SHIELD -> shield(); case RACE -> race(); case BACKSTAB -> backstab(); case LUNGE_MACE -> { if (level == 2) shield(); else face(); } case DTAP -> dtap(); default -> {} }
        lungeCheck();
        bar.progress(Math.max(0, 1 - clock / (float) DRILL_TICKS));
        if (clock % 4 == 0) bar.name(Component.text(mode.title + " (" + LEVELS[level] + ")   Score " + score));
        if (clock >= DRILL_TICKS) finishDrill();
    }

    /* ---------- drills ---------- */
    /** Called on every swing: a lunge shows up as a burst of speed right after a swing with the spear. */
    void swing() { if (!active(player)) return; if (player.getInventory().getItemInMainHand().getType() == Material.NETHERITE_SPEAR) { swingAt = clock; swingSpeed = horizontal(); } }
    void slot() { if (active(player)) lastSwap = clock; }
    private double horizontal() { Vector v = player.getVelocity(); return Math.hypot(v.getX(), v.getZ()); }
    private void lungeCheck() {
        if (clock - swingAt > 4 || clock - lastLunge < 4) return;
        if (horizontal() > swingSpeed + 0.3 && horizontal() > 0.55) { lunges++; boolean swap = lastSwap > lastLunge; if (swap) swapped++; lastLunge = clock; swingAt = -1000;
            if (mode == Mode.RACE) player.sendActionBar(Component.text("Lunges: " + lunges + " | Swapped: " + swapped, swap ? NamedTextColor.GREEN : NamedTextColor.YELLOW)); }
    }
    /** Run down the room: start line at x -16, finish at x +18. */
    private void race() {
        double x = player.getLocation().getX() - arena.x;
        if (clock % 10 == 0) for (int z = -4; z <= 4; z++) { player.spawnParticle(Particle.HAPPY_VILLAGER, arena.at(18.5, 1.2, z + 0.5, 0), 1, 0, 0, 0, 0); player.spawnParticle(Particle.END_ROD, arena.at(-16.5, 1.2, z + 0.5, 0), 1, 0, 0, 0, 0); }
        if (!finished && x >= 18) { finished = true; double secs = Math.max(0.5, clock / 20.0); score = (int) Math.round(lunges / secs * 100);
            player.sendMessage(Ui.line(String.format(Locale.ROOT, "Lunge speed: %.2f/s (%.2fs, %d/%d swapped)", lunges / secs, secs, swapped, lunges), NamedTextColor.AQUA));
            Ui.title(player, Component.text(String.format(Locale.ROOT, "%.2f/s", lunges / secs), NamedTextColor.AQUA), Component.text(swapped + "/" + lunges + " swapped", NamedTextColor.WHITE), 0, 40, 10); clock = DRILL_TICKS; }
    }
    /** The bot stands so many lunges away from you, on open ground. */
    private void lunges(int n) {
        Location you = player.getLocation(); double a = random.nextDouble(Math.PI * 2), d = Math.min(20, 5.5 * n);
        for (int tries = 0; tries < 30; tries++) { double x = you.getX() - arena.x + Math.cos(a) * d, z = you.getZ() - arena.z + Math.sin(a) * d; if (Math.hypot(x, z) < 20) { target.teleport(arena.at(x, 1, z, 0)); return; } a = random.nextDouble(Math.PI * 2); }
        target.teleport(arena.at(0.5, 1, 0.5, 0));
    }
    private void face() { if (target == null || !target.isValid()) return; Vector to = player.getLocation().toVector().subtract(target.getLocation().toVector()); float yaw = (float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())); target.setRotation(yaw, 0); if (target instanceof Mannequin m) m.setBodyYaw(yaw); }
    /** The bot always faces you with its shield up; land and the streak is over. */
    private void backstab() { face(); if (target != null && !target.isHandRaised()) target.startUsingItem(EquipmentSlot.OFF_HAND); if (airborne && player.isOnGround() && clock - lastLunge > 6 && clock - broke > 6) { airborne = false; if (streak > 0) { player.sendActionBar(Component.text("Landed. Streak " + streak, NamedTextColor.RED)); } streak = 0; } }
    /** The totem: popped by the first hit, back after a moment if you don't follow up. */
    private void dtap() { face(); int window = new int[]{16, 10, 6}[level]; if (popAt > 0 && clock - popAt > window) { popAt = -1000; streak = 0; miss("Too slow: the totem is back"); if (target instanceof Mannequin m) m.getEquipment().setItemInMainHand(new ItemStack(Material.TOTEM_OF_UNDYING)); } }
    private void strafeTarget() {
        if (target == null || !target.isValid()) return;
        if (--strafeFor <= 0) { strafe = -strafe; strafeFor = random.nextInt(18 - level * 4, 40 - level * 8); }
        Vector to = player.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0); double d = to.length();
        if (d < 0.05) return;
        to.multiply(1 / d); double s = 0.13 + level * 0.06;
        Vector v = new Vector(-to.getZ(), 0, to.getX()).multiply(strafe * s).add(to.multiply(d > 3 ? 0.15 : d < 2.2 ? -0.12 : 0));
        target.setVelocity(v.setY(target.getVelocity().getY()));
    }
    private void totem() {
        var inv = player.getInventory();
        if (popped == 0) {
            if (--totemWait > 0) return;
            inv.clear(); int slot = level == 0 ? random.nextInt(9) : random.nextInt(36);
            Material[] junk = {Material.GOLDEN_APPLE, Material.ENDER_PEARL, Material.OBSIDIAN, Material.END_CRYSTAL, Material.GOLD_INGOT, Material.EXPERIENCE_BOTTLE};
            for (int i = 0; i < level * 12; i++) inv.setItem(random.nextInt(36), new ItemStack(junk[random.nextInt(junk.length)]));
            inv.setItem(slot, new ItemStack(Material.TOTEM_OF_UNDYING)); inv.setItemInOffHand(null);
            popped = System.nanoTime(); player.playSound(player, Sound.ITEM_TOTEM_USE, 0.4f, 1.2f); return;
        }
        if (inv.getItemInOffHand().getType() != Material.TOTEM_OF_UNDYING) return;
        double seconds = (System.nanoTime() - popped) / 1e9; popped = 0; totemTotal += seconds; score++; totemWait = random.nextInt(8, 30);
        player.sendActionBar(Component.text(String.format(Locale.ROOT, "%.2fs", seconds), seconds < 0.6 ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        player.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.6f);
    }
    private void guard(boolean up) { guard = up; if (target == null) return; if (up) target.startUsingItem(EquipmentSlot.OFF_HAND); else target.clearActiveItem(); }
    /** The target turns to face you, and its shield goes up and down. */
    private void shield() {
        if (target == null || !target.isValid()) return; Vector to = player.getLocation().toVector().subtract(target.getLocation().toVector()); float yaw = (float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ()));
        target.setRotation(yaw, 0); if (target instanceof Mannequin m) m.setBodyYaw(yaw);
        if (guard && !target.isHandRaised()) target.startUsingItem(EquipmentSlot.OFF_HAND);
        if (mode == Mode.STUN ? !guard && clock - broke > 40 : --flip <= 0) { guard(!guard); flip = random.nextInt(24 - level * 6, 56 - level * 12); }
    }
    private void took(long since, double good) { double s = (System.nanoTime() - since) / 1e9; totemTotal += s; score++; player.sendActionBar(Component.text(String.format(Locale.ROOT, "%.2fs", s), s < good ? NamedTextColor.GREEN : NamedTextColor.YELLOW)); player.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.6f); }
    private void hotbar() {
        var inv = player.getInventory();
        if (want >= 0 && inv.getHeldItemSlot() == want) { took(popped, 0.45); if (level == 2 && score % 4 == 0) { List<ItemStack> l = new ArrayList<>(); for (int i = 0; i < 9; i++) l.add(inv.getItem(i)); Collections.shuffle(l); for (int i = 0; i < 9; i++) inv.setItem(i, l.get(i)); } want = -1; }
        if (want >= 0) return;
        do want = random.nextInt(level == 0 ? 5 : 9); while (want == inv.getHeldItemSlot()); popped = System.nanoTime();
        ItemStack i = inv.getItem(want); Ui.title(player, Component.translatable(i.getType().translationKey(), NamedTextColor.YELLOW), Component.empty(), 0, 60, 4);
    }
    private void potion() {
        var inv = player.getInventory();
        if (popped != 0) { if (player.getHealth() >= 18) { took(popped, 0.9); popped = 0; totemWait = 20; } return; }
        if (--totemWait > 0) return;
        inv.clear(); Material[] junk = {Material.ENDER_PEARL, Material.GOLDEN_APPLE, Material.EXPERIENCE_BOTTLE}; int from = level == 0 ? 0 : 9;
        if (level == 0) inv.setItem(0, Kits.item(Material.NETHERITE_SWORD, 1)); if (level == 2) for (int i = 0; i < 14; i++) inv.setItem(random.nextInt(36), new ItemStack(junk[random.nextInt(3)]));
        for (int i = 0; i < 6; ) { int at = random.nextInt(level == 0 ? 1 : from, level == 0 ? 9 : 36); if (inv.getItem(at) == null || inv.getItem(at).getType() != Material.SPLASH_POTION) { inv.setItem(at, Kits.item("heal2")); i++; } }
        player.setHealth(4); player.setAbsorptionAmount(0); popped = System.nanoTime(); player.playSound(player, Sound.ENTITY_PLAYER_HURT, 0.7f, 1);
    }
    /** Somewhere else in the room, too far to simply walk. */
    private void away() { Location you = player.getLocation(), to; int tries = 0; do { double a = random.nextDouble(Math.PI * 2), d = random.nextDouble(4, 15); to = arena.at(0.5 + Math.cos(a) * d, 1, 0.5 + Math.sin(a) * d, 0); } while (to.distance(you) < 8 + level * 2 && ++tries < 40); target.teleport(to); }
    /** The player swung at one of our targets. Runs before vanilla damage; returns true to cancel it. */
    @Override public boolean attacked(Player p, Entity e) {
        if (!e.equals(target) || !active(player)) return true;
        if (mode != Mode.AIM) return false;
        point(1); jump(); return true;
    }
    /** Vanilla worked out a hit on our target. */
    @Override public void hit(Player p, EntityDamageByEntityEvent e) {
        if (!e.getEntity().equals(target) || !e.getDamager().equals(player) || !active(player)) { e.setCancelled(true); return; }
        float charge = player.getAttackCooldown(); double fall = player.getFallDistance();
        e.setDamage(0); target.setHealth(20); target.setNoDamageTicks(0);
        switch (mode) {
            case STUN, SHIELD -> armed(e, player.getInventory().getItemInMainHand().getType(), charge, fall);
            case LUNGE_MACE -> {
                Material with = player.getInventory().getItemInMainHand().getType();
                if (level == 2 && guard) { if (with.name().endsWith("_AXE")) { guard(false); broke = clock; target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); player.sendActionBar(Component.text("Shield down. Mace now!", NamedTextColor.YELLOW)); } else { e.setCancelled(true); target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); miss("Shielded: axe it first"); } return; }
                if (with != Material.MACE) { miss("Finish with the mace"); return; }
                if (clock - lastLunge > 50) { miss("Lunge in first"); return; }
                point(1); streak++; bestStreak = Math.max(bestStreak, streak); player.sendActionBar(Component.text("Streak " + streak, NamedTextColor.GREEN));
                Bukkit.getScheduler().runTask(plugin, () -> { if (!over && target != null) { lunges(new int[]{2, 3, 4}[level]); if (level == 2) guard(true); } });
            }
            case DTAP -> {
                if (player.getInventory().getItemInMainHand().getType() != Material.NETHERITE_SPEAR && popAt < 0) { miss("Pop the totem with the spear"); return; }
                if (popAt < 0) { popAt = clock; target.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, target.getLocation().add(0, 1, 0), 40, 0.4, 0.6, 0.4, 0.4); target.getWorld().playSound(target.getLocation(), Sound.ITEM_TOTEM_USE, 0.8f, 1.2f); if (target instanceof Mannequin m) m.getEquipment().setItemInMainHand(null); player.sendActionBar(Component.text("Totem popped! Hit again!", NamedTextColor.YELLOW)); return; }
                int gap = clock - popAt; popAt = -1000; point(1); streak++; bestStreak = Math.max(bestStreak, streak); Match.burst(target.getLocation());
                player.sendActionBar(Component.text("D-TAP  " + gap * 50 + " ms · streak " + streak, NamedTextColor.GREEN));
                Bukkit.getScheduler().runTask(plugin, () -> { if (!over && target != null) { away(); if (target instanceof Mannequin m) m.getEquipment().setItemInMainHand(new ItemStack(Material.TOTEM_OF_UNDYING)); } });
            }
            case BACKSTAB -> {
                e.setCancelled(true);
                if (!airborne) { airborne = true; streak = 0; broke = clock; player.setVelocity(player.getVelocity().setY(1.25)); player.playSound(player, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.8f, 1.2f); return; }
                Vector facing = target.getLocation().getDirection().setY(0), toYou = player.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
                boolean behind = facing.lengthSquared() > 0 && toYou.lengthSquared() > 0 && facing.normalize().dot(toYou.normalize()) < -0.2;
                if (!behind) { target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); miss("Blocked: get behind it"); airborne = false; streak = 0; return; }
                if (player.getInventory().getItemInMainHand().getType() != Material.MACE) { miss("Backstab with the mace"); return; }
                point(1); streak++; bestStreak = Math.max(bestStreak, streak); broke = clock; player.setVelocity(player.getVelocity().setY(1.25)); player.setFallDistance(0);
                target.getWorld().playSound(target.getLocation(), Sound.ITEM_MACE_SMASH_GROUND, 1, 1); player.sendActionBar(Component.text("BACKSTAB · streak " + streak, NamedTextColor.GREEN));
            }
            case LUNGE -> { if (player.getInventory().getItemInMainHand().getType() == Material.NETHERITE_SPEAR) { point(1); Bukkit.getScheduler().runTask(plugin, () -> { if (!over && target != null) away(); }); } else miss("Use the spear"); }
            case CRITS -> { if (e.isCritical() && charge > 0.84) point(1); else miss(e.isCritical() ? "Too early, let the sword charge" : "Not a crit: hit while falling, without sprinting"); }
            case TRACK -> { if (charge > 0.84) point(1); else miss("Too early"); }
            case MACE -> { if (fall > 1.5 && player.getInventory().getItemInMainHand().getType() == Material.MACE) { point((int) Math.round(fall)); player.sendActionBar(Component.text(String.format(Locale.ROOT, "%.1f blocks", fall), NamedTextColor.GREEN)); } else miss("Fall further before you hit"); }
            default -> {}
        }
    }
    private void point(int n) { score += n; player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.6f); }
    private void miss(String why) { misses++; player.sendActionBar(Component.text(why, NamedTextColor.RED)); }
    private void armed(EntityDamageByEntityEvent e, Material with, float charge, double fall) {
        boolean axe = with.name().endsWith("_AXE"); if (guard) e.setCancelled(true); // a blocked hit does no knockback and leaves them open to the next one
        if (guard && axe) { guard(false); broke = clock; flip = 30; target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); if (mode == Mode.SHIELD) point(1); else player.sendActionBar(Component.text("Shield down. Mace now!", NamedTextColor.YELLOW)); return; }
        if (guard) { target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); miss(mode == Mode.STUN ? "Blocked. Axe first, then mace" : "Shield is up: use the axe"); return; }
        if (mode == Mode.SHIELD) { if (axe) miss("Shield is down: use the sword"); else if (charge > 0.84) point(1); else miss("Too early"); return; }
        if (with != Material.MACE) return; int gap = clock - broke;
        if (fall <= 1.5) miss("Fall further before you hit"); else if (gap > new int[]{20, 10, 5}[level]) miss("Too slow: " + gap * 50 + " ms after the axe");
        else { point(1); broke = clock - 25; player.sendActionBar(Component.text(String.format(Locale.ROOT, "STUN SLAM  %d ms, %.1f blocks", gap * 50, fall), NamedTextColor.GREEN)); }
    }
    @Override public boolean owns(Entity e) { return e.equals(target); }
    /** Wind charges are free to use here. */
    @Override public void launched(Projectile p) { int slot = mode == Mode.MACE ? 1 : mode == Mode.STUN ? 2 : -1; if (slot > 0) Bukkit.getScheduler().runTask(plugin, () -> { if (!over) player.getInventory().setItem(slot, Kits.item(Material.WIND_CHARGE, 64)); }); }

    private void finishDrill() {
        int best = plugin.profiles.drill(player.getUniqueId(), player.getName(), mode.name() + ":" + level, score);
        var b = plugin.profiles.of(player.getUniqueId(), player.getName()).drills.get(mode.name() + ":" + level);
        if (bestStreak > 0) player.sendMessage(Ui.line("Best streak: " + bestStreak, NamedTextColor.AQUA));
        player.sendMessage(Ui.line(mode.title + " (" + LEVELS[level] + ")", NamedTextColor.GOLD).append(Component.text("  Score " + score + (totemTotal > 0 && score > 0 ? String.format(Locale.ROOT, ", average %.2fs", totemTotal / score) : misses > 0 ? ", " + misses + " missed" : ""), NamedTextColor.WHITE))
            .append(Component.text("  Today " + (int) b.day + ", all-time " + (int) b.all, NamedTextColor.GRAY)));
        if (best > 0) Ui.title(player, Component.text(best == 2 ? "NEW BEST" : "BEST TODAY", NamedTextColor.GOLD), Component.text(score, NamedTextColor.WHITE), 2, 35, 8);
        close();
    }
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) { return false; }
    @Override public void died(Player p) { player.setHealth(20); }
    @Override public void left(Player p) { close(); }
    @Override public void abort() { over = true; if (target != null) target.remove(); player.hideBossBar(bar); }
    private void close() { if (over) return; over = true; if (target != null) target.remove(); player.hideBossBar(bar); plugin.toLobby(player); plugin.ended(this); arena.release(); }
}
