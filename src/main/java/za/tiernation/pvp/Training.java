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
        MACE("Smash attacks", Material.MACE, "Launch with wind charges and smash the bot. Score = blocks fallen"),
        TOTEM("Totem swapping", Material.TOTEM_OF_UNDYING, "Your totem just popped: get a new one into your off hand as fast as you can"),
        STUN("Stun slam bot", Material.NETHERITE_AXE, "Ryxn-style sky platform: axe the shield, then a falling mace. Easy 5 s, Medium 2.5 s, Hard 0.5 s stun"),
        SHIELD("Shield disabling", Material.SHIELD, "Shield up: hit it with your axe to disable it. Shield down: sword"),
        LUNGE("Lunge", Material.NETHERITE_SPEAR, "Spear a target that keeps moving far away"),
        HOTBAR("Hotbar", Material.CLOCK, "Switch to the item it names"),
        POT("Quick heal", Material.SPLASH_POTION, "Splash back to full health fast"),
        RACE("Lunge swap race", Material.NETHERITE_SPEAR, "Lunge-swap to the finish line as fast as you can. Score = lunges a second"),
        LUNGE_MACE("Lunge mace bot", Material.MACE, "Punch the bot to fly up, lunge to it, stun its shield with the axe and mace it (stun slam). It always holds its shield"),
        DTAP("Spear D-tap", Material.TOTEM_OF_UNDYING, "Spear the bot to pop its totem, then hit again fast to finish it"),
        BACKSTAB("Mace backstab", Material.SHIELD, "Hit the bot to launch up, get behind it and mace its back. Don't land or get blocked"),
        // Sword technique: a sparring bot that chases you and swings back.
        HITREACH("Hit reach bot", Material.DIAMOND_SWORD, "Hit the bot from as far away as you can. Your average reach over 20 hits is your score"),
        WTAP("W-tapping", Material.IRON_SWORD, "Let go of W and press it again between hits, so every hit is a full sprint hit"),
        STAP("S-tapping", Material.IRON_BOOTS, "Tap S right after each hit to reset your sprint and keep your spacing, then hit again sprinting"),
        STRAFE("Strafing", Material.FEATHER, "Hold A or D while you fight. The bot only lands hits when you stand still in front of it"),
        BLOCKHIT("Block-hitting", Material.GOLDEN_SWORD, "Hold right-click to block with your sword as the bot swings, then let go and hit straight back"),
        COMBO("Combos", Material.BLAZE_ROD, "Keep hitting the bot without letting it hit you back. Score = your longest combo"),
        HITSELECT("Hit selecting", Material.TARGET, "Don't spam: let the bot swing first, then hit back at once with a full charge"),
        JUMPRESET("Jump reset bot", Material.SLIME_BALL, "Jump right as the bot's hit lands to cancel the knockback. Accuracy over 20 hits is your score"),
        AXECRIT("Axe crits", Material.DIAMOND_AXE, "Only critical axe hits count: fully charged, while falling, not sprinting"),
        AXESWAP("Axe swapping", Material.IRON_AXE, "Disable the shield with your axe, then swap to your sword and hit before it comes back up"),
        CRYSTALPOP("Crystal popping", Material.END_CRYSTAL, "Place and blow crystals on the obsidian next to the bot to pop its totems. Score = pops"),
        CRYSTALTIME("Crystal timing", Material.OBSIDIAN, "D-tap timing: blow each crystal right as the bot's half-second hit protection runs out"),
        ANCHOR("Anchor speed", Material.RESPAWN_ANCHOR, "Place an anchor to begin: place, charge with glowstone and blow anchors next to the bot as fast as you can. Hard: every anchor must be safe (glowstone between you and it)"),
        HITCRYSTAL("Hit crystal bot", Material.END_CRYSTAL, "Sword the bot up, then crystal it while it's still in the air. Score = hit crystal combos"),
        RODCOMBO("Rod combos", Material.FISHING_ROD, "Hook the bot with your rod, then hit it with your sword straight away to keep it locked"),
        WEBTRAP("Cobweb trapping", Material.COBWEB, "Place a cobweb right on the chasing bot to trap it, then hit it while it's stuck"),
        BLOCKTRAP("Block trapping", Material.COBBLESTONE, "Box the bot in with blocks on every side before it walks out"),
        OBBYTRAP("Obby trap bot", Material.OBSIDIAN, "Trap the bot in obsidian (all sides and the top), then pour lava in. The faster, the more it scores. 10 rounds"),
        STUNWEB("Stun web bot", Material.COBWEB, "Axe its shield to stun it, then web it before the shield comes back. The faster, the more it scores"),
        CART("Insta cart bot", Material.TNT_MINECART, "Rail, TNT minecart, flame arrow: blow it up next to the bot as fast as you can. 10 rounds"),
        TOTEMMGMT("Totem management", Material.TOTEM_OF_UNDYING, "Every big hit pops your totem: get a new one into your off hand before the next hit"),
        SMPCRIT("SMP crits", Material.NETHERITE_SWORD, "Land critical hits on a bot that fights back"),
        KBCONTROL("Knockback control", Material.IRON_BOOTS, "Take the bot's hits without flying back: jump reset and hold W into it"),
        WINDMOVE("Wind charge movement", Material.WIND_CHARGE, "Use wind charges to fly through the rings in the air"),
        FALLTIME("Fall timing", Material.FEATHER, "You drop from high up: smash the bot at the very last moment before you land"),
        HEIGHTCTRL("Height control", Material.LADDER, "Wind charge up to the height it asks for, then smash from inside that range"),
        ELYTRA("Elytra movement", Material.ELYTRA, "Fly through the rings with your elytra and rockets"),
        DIVEBOMB("Elytra divebomb", Material.PHANTOM_MEMBRANE, "Glide toward the bot, swap your elytra for the chestplate (right-click it) to drop, and smash it with the mace. The further you fall, the more it scores. 10 dives"),
        BOOST("Elytra boost", Material.FIREWORK_STAR, "Sprint, jump and wind charge under you, then glide. The further you get, the more it scores. 10 launches"),
        PEARLBOT("Pearl catch bot", Material.ENDER_PEARL, "Stay on your pillar: pearl catch across to the bot's pillar and mace it before you land. 10 tries"),
        // Aim trainers: a pink room, 30 second runs, click a target to begin.
        STATICCLICK("Static clicking", Material.TARGET, "Click a target for a 30s run. Targets stand still. Closer to the centre scores more"),
        DYNAMICCLICK("Dynamic clicking", Material.ARROW, "Click a target for a 30s run. Targets drift around. Closer to the centre scores more"),
        REACTIVE("Reactive tracking", Material.SPYGLASS, "Click a target for a 30s run. It keeps changing direction: keep your crosshair on it"),
        SMOOTH("Smooth tracking", Material.COMPASS, "Click a target for a 30s run. It moves smoothly: keep your crosshair on it"),
        STRAFES("Close fast strafes", Material.LEATHER_BOOTS, "Click the bot for a 30s run. It strafes fast up close: keep your crosshair on it"),
        BOUNCE("Bounce 180", Material.SLIME_BLOCK, "Click the bot for a 30s run. It bursts up and down and over you: keep your crosshair on it");
        final String title, about; final Material icon;
        Mode(String title, Material icon, String about) { this.title = title; this.icon = icon; this.about = about; }
        static final List<String> CATEGORIES = List.of("Sword", "Axe", "Mace", "Spear Mace", "Crystal", "UHC", "SMP", "Aim");
        /** Drills scored over a number of tries instead of 30 seconds (0 = timed or endless). */
        int tries() { return this == HITREACH || this == JUMPRESET ? 20 : this == DIVEBOMB || this == BOOST || this == PEARLBOT || this == OBBYTRAP || this == CART ? 10 : 0; }
        boolean aim() { return this == STATICCLICK || this == DYNAMICCLICK || this == REACTIVE || this == SMOOTH || this == STRAFES || this == BOUNCE; }
        /** The gamemode this drill trains for, for the training menu. */
        String category() { return switch (this) { case AIM -> "Sword"; case CRITS -> "Sword"; case TRACK -> "Sword"; case MACE -> "Mace"; case TOTEM -> "Crystal"; case STUN -> "Mace"; case SHIELD -> "Axe"; case LUNGE -> "Spear Mace"; case HOTBAR -> "Utility"; case POT -> "Utility"; case RACE -> "Spear Mace"; case LUNGE_MACE -> "Spear Mace"; case DTAP -> "Spear Mace"; case BACKSTAB -> "Mace"; case HITREACH, WTAP, STAP, STRAFE, BLOCKHIT, COMBO, HITSELECT, JUMPRESET -> "Sword"; case AXECRIT, AXESWAP -> "Axe"; case CRYSTALPOP, CRYSTALTIME, ANCHOR, HITCRYSTAL -> "Crystal"; case RODCOMBO, WEBTRAP, BLOCKTRAP, OBBYTRAP, STUNWEB, CART -> "UHC"; case TOTEMMGMT, SMPCRIT, KBCONTROL -> "SMP"; case WINDMOVE, FALLTIME, HEIGHTCTRL, ELYTRA, DIVEBOMB, BOOST, PEARLBOT -> "Mace"; case STATICCLICK, DYNAMICCLICK, REACTIVE, SMOOTH, STRAFES, BOUNCE -> "Aim"; }; }
        boolean streak() { return this == LUNGE_MACE || this == DTAP || this == BACKSTAB; }
    }
    static final String[] LEVELS = {"Easy", "Medium", "Hard"};
    private static final int DRILL_TICKS = 30 * 20;
    private final TierNationPvP plugin; private final ArenaWorld.Arena arena; private final Player player; final Mode mode; final int level;
    private final ThreadLocalRandom random = ThreadLocalRandom.current();
    private final BossBar bar = BossBar.bossBar(Component.empty(), 1, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
    private LivingEntity target; private boolean ready, over; private int clock = -60, score, misses, idle;
    private int kill = -1000, lunges, swapped, lastLunge = -1000, lastSwap = -1000, swingAt = -1000, streak, bestStreak, popAt = -1000; private double swingSpeed; private boolean airborne, finished, waiting, inAir; private final List<Location> islands = new ArrayList<>();
    /* sparring bot (sword technique drills) */
    private int nextSwing = 40, warned = -1, botHit = -1000, blockAt = -1000, combo, bestCombo; private long botHitNs, jumpNs; private boolean wOff = true, sTap = true, jumpWait; private org.bukkit.Input in;
    boolean fighter() { return switch (mode) { case WTAP, STAP, STRAFE, BLOCKHIT, COMBO, HITSELECT, JUMPRESET, RODCOMBO, WEBTRAP, TOTEMMGMT, SMPCRIT, KBCONTROL -> true; default -> false; }; }
    private boolean strafing() { return in != null && (in.isLeft() || in.isRight()) && !(in.isLeft() && in.isRight()); }
    /** Movement keys, straight from the client (W-tap, S-tap, strafing). */
    void input(org.bukkit.Input i) { if (in != null) { if (in.isForward() && !i.isForward()) wOff = true; if (!in.isBackward() && i.isBackward()) sTap = true; } in = i; }
    /** Jump resetting: how long after the bot's hit landed you jumped. */
    void jumped() {
        jumpNs = System.nanoTime(); if (mode != Mode.JUMPRESET || !active(player) || !jumpWait) return; jumpWait = false;
        long ms = (jumpNs - botHitNs) / 1_000_000; int limit = new int[]{250, 180, 120}[level];
        if (ms <= 100) jr(1, "Perfect (" + ms + " ms)", NamedTextColor.GREEN);
        else if (ms <= limit) jr(0.75, "Good (" + ms + " ms)", NamedTextColor.YELLOW);
        else jr(0, "Late (" + ms + " ms)", NamedTextColor.RED);
    }
    private static ItemStack blockSword() {
        ItemStack s = Kits.item(Material.DIAMOND_SWORD, 1);
        s.setData(io.papermc.paper.datacomponent.DataComponentTypes.BLOCKS_ATTACKS, io.papermc.paper.datacomponent.item.BlocksAttacks.blocksAttacks().blockDelaySeconds(0f)
            .addDamageReduction(io.papermc.paper.datacomponent.item.blocksattacks.DamageReduction.damageReduction().base(0f).factor(0.5f).horizontalBlockingAngle(90f).build()).build());
        s.editMeta(m -> m.lore(List.of(Component.text("Hold right-click to block (half damage)", NamedTextColor.GRAY).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)))); return s;
    }
    /** The sparring bot walks up to you, faces you and swings on a rhythm (faster on harder levels), with a click just before each swing. */
    private void spar() {
        if (target == null || !target.isValid()) return; face(); if (target.getHealth() < 20) target.setHealth(20); if (player.getHealth() < 20 && clock - botHit > 2) player.setHealth(20);
        Vector to = player.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0); double d = to.length();
        if (d > 2.3 && target.isOnGround() && !webbed()) { Vector v = to.normalize().multiply(new double[]{0.17, 0.21, 0.25}[level]); target.setVelocity(new Vector(v.getX(), target.getVelocity().getY(), v.getZ())); }
        int warn = new int[]{8, 6, 4}[level];
        if (warned != nextSwing && clock >= nextSwing - warn && (mode == Mode.BLOCKHIT || mode == Mode.JUMPRESET || mode == Mode.HITSELECT)) { warned = nextSwing; player.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 1.8f); target.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, 1.6, 0), 6, 0.2, 0.2, 0.2, 0.05); }
        if (clock >= nextSwing) { nextSwing = clock + new int[]{30, 22, 16}[level] + random.nextInt(6); if (d < 3.3) botSwing(); }
        if (jumpWait && clock - botHit > 8) { jumpWait = false; jr(0, "Late (didn't jump)", NamedTextColor.RED); }
        if (kbAt >= 0 && clock - kbAt == 10) { kbAt = -1; double moved = Math.hypot(player.getLocation().getX() - kbFrom.getX(), player.getLocation().getZ() - kbFrom.getZ()), ok = new double[]{2.6, 2.2, 1.8}[level];
            if (moved < ok) { point(1); say(Component.text(String.format(Locale.ROOT, "Held your ground: %.1f blocks", moved), NamedTextColor.GREEN)); } else miss(String.format(Locale.ROOT, "Knocked back %.1f blocks: jump reset and hold W", moved)); }
    }
    private void botSwing() {
        target.swingMainHand();
        if (mode == Mode.STRAFE && strafing() && horizontal() > 0.08) { say(Component.text("Dodged by strafing", NamedTextColor.AQUA)); target.getWorld().playSound(target.getLocation(), Sound.ENTITY_PLAYER_ATTACK_NODAMAGE, 0.8f, 1f); return; }
        if (mode == Mode.BLOCKHIT) { if (player.isBlocking()) { blockAt = clock; say(Component.text("Blocked! Let go and hit back now", NamedTextColor.AQUA)); } else miss("Block as it swings: hold right-click"); }
        if (mode == Mode.STRAFE) miss("Hit: keep strafing (A/D)");
        if (mode == Mode.COMBO && combo > 0) { say(Component.text("Combo broken at " + combo, NamedTextColor.RED)); combo = 0; }
        botHit = clock; botHitNs = System.nanoTime();
        if (mode == Mode.JUMPRESET) { if (botHitNs - jumpNs < 60_000_000L) jr(0.75, "Good (just before)", NamedTextColor.YELLOW); else if (botHitNs - jumpNs < 250_000_000L || !player.isOnGround()) jr(0, "Early", NamedTextColor.GOLD); else jumpWait = true; }
        if (mode == Mode.TOTEMMGMT) { ItemStack off = player.getInventory().getItemInOffHand();
            if (off.getType() == Material.TOTEM_OF_UNDYING) { off.setAmount(off.getAmount() - 1); player.getInventory().setItemInOffHand(off.getAmount() > 0 ? off : null); player.playEffect(EntityEffect.TOTEM_RESURRECT); point(1); say(Component.text("Totem popped! Re-totem now", NamedTextColor.YELLOW)); }
            else miss("No totem in your off hand: that hit would have killed you"); }
        if (mode == Mode.KBCONTROL) { kbFrom = player.getLocation(); kbAt = clock; }
        player.damage(1.0, target); // a real hit: real knockback
        if (mode == Mode.KBCONTROL) { Vector push = player.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0); if (push.lengthSquared() > 0) player.setVelocity(player.getVelocity().add(push.normalize().multiply(0.3))); } // a sprint hit's extra knockback
    }
    /** Your hit on the sparring bot. */
    private void sparHit(EntityDamageByEntityEvent e, float charge) {
        e.setDamage(0.01); boolean full = charge >= 0.9f;
        switch (mode) {
            case WTAP -> { if (!full) miss("Wait for a full charge"); else if (!wOff) miss("Let go of W between hits"); else if (!player.isSprinting()) miss("Sprint into the hit"); else { point(1); say(Component.text("W-tap! Sprint hit", NamedTextColor.GREEN)); } wOff = false; }
            case STAP -> { if (!full) miss("Wait for a full charge"); else if (!sTap) miss("Tap S after each hit"); else if (!player.isSprinting()) miss("Sprint into the hit"); else { point(1); say(Component.text("S-tap! Sprint hit", NamedTextColor.GREEN)); } sTap = false; }
            case STRAFE -> { if (!full) miss("Wait for a full charge"); else if (!strafing()) miss("Hold A or D while you hit"); else { point(1); say(Component.text("Strafe hit", NamedTextColor.GREEN)); } }
            case BLOCKHIT -> { if (clock - blockAt > 15) miss("Block its swing first"); else if (!full) miss("Let go fully: wait for the charge"); else { point(1); blockAt = -1000; say(Component.text("Block-hit!", NamedTextColor.GREEN)); } }
            case COMBO -> { if (charge < 0.85f) { miss("Too early: that hit was weak"); return; } combo++; bestCombo = Math.max(bestCombo, combo); score = bestCombo; player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1f + Math.min(combo, 12) * 0.08f); say(Component.text("Combo " + combo + "  (best " + bestCombo + ")", NamedTextColor.GREEN)); }
            case SMPCRIT -> { if (e.isCritical() && charge > 0.84) { point(1); say(Component.text("Crit!", NamedTextColor.GREEN)); } else miss(e.isCritical() ? "Too early, let it charge" : "Not a crit: hit while falling, without sprinting"); }
            case RODCOMBO -> { if (clock - rodAt > 15) miss("Rod it first"); else if (!full) miss("Wait for a full charge"); else { point(1); rodAt = -1000; say(Component.text("Rod combo!", NamedTextColor.GREEN)); } }
            case WEBTRAP -> { if (webbed() && full) { point(1); say(Component.text("Hit while it's webbed", NamedTextColor.GREEN)); } }
            case HITSELECT -> { if (!full) miss("Don't spam: full charge only"); else if (clock - botHit > 10) miss("Too early: let it swing first"); else { point(1); botHit = -1000; say(Component.text("Hit selected!", NamedTextColor.GREEN)); } }
            default -> {}
        }
    }
    /* axe swapping and crystal drills */
    private long swapNs; private int lastBoom = -1000, hopAt;
    boolean crystal() { return mode == Mode.CRYSTALPOP || mode == Mode.CRYSTALTIME || mode == Mode.HITCRYSTAL; }
    private int lastSword = -1000, unsafe;
    /** Anchor speed: a charged anchor was just set off by you (Events calls this before it blows). */
    void anchorBlown(org.bukkit.block.Block b) {
        if (mode != Mode.ANCHOR || !active(player) || target == null) return; if (waiting) begin();
        if (b.getLocation().add(0.5, 0, 0.5).distance(target.getLocation()) > 5) { miss("Too far from the bot"); return; }
        if (level == 2) { Vector to = player.getLocation().toVector().subtract(b.getLocation().add(0.5, 0, 0.5).toVector()).setY(0); boolean safe = false;
            if (to.lengthSquared() > 0) { to.normalize(); for (int y = 0; y <= 1 && !safe; y++) { var g = b.getRelative((int) Math.round(to.getX()), y, (int) Math.round(to.getZ())); safe = g.getType() == Material.GLOWSTONE; if (!safe && Math.abs(to.getX()) > 0.38 && Math.abs(to.getZ()) > 0.38) safe = b.getRelative((int) Math.signum(to.getX()), y, 0).getType() == Material.GLOWSTONE || b.getRelative(0, y, (int) Math.signum(to.getZ())).getType() == Material.GLOWSTONE; } }
            if (!safe) { unsafe++; miss("Unsafe anchor: block the blast with glowstone first (" + unsafe + " unsafe)"); return; } }
        point(1); say(Component.text("Anchor! " + score + (unsafe > 0 ? "  (" + unsafe + " unsafe)" : ""), NamedTextColor.GREEN));
    }
    private int swapWindow() { return new int[]{20, 14, 10}[level]; }
    /** The bot's totem popped from one of your crystals. */
    void totemPopped() {
        if (mode != Mode.CRYSTALPOP || !active(player)) return; point(1); say(Component.text("Pop! " + score, NamedTextColor.GREEN));
        Bukkit.getScheduler().runTask(plugin, () -> { if (target != null && target.isValid()) { target.getEquipment().setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING)); target.setHealth(20); } });
    }
    /** Crystal drills: only crystal explosions count. */
    private void crystalHit(EntityDamageByEntityEvent e) {
        if (mode == Mode.HITCRYSTAL && e.getDamager().equals(player) && active(player)) { // the sword hit that sets it up
            e.setDamage(0.01); if (!player.getInventory().getItemInMainHand().getType().name().endsWith("_SWORD")) { e.setCancelled(true); miss("Sword it up first"); return; }
            lastSword = clock; Bukkit.getScheduler().runTask(plugin, () -> { if (target != null && !over) { Vector away = target.getLocation().toVector().subtract(player.getLocation().toVector()).setY(0); if (away.lengthSquared() > 0) away.normalize().multiply(0.25); target.setVelocity(away.setY(0.48)); } });
            say(Component.text("Up! Crystal it now", NamedTextColor.YELLOW)); return; }
        if (!(e.getDamager() instanceof EnderCrystal) || !active(player)) { e.setCancelled(true); return; }
        if (mode == Mode.HITCRYSTAL) { e.setDamage(0.01);
            if (clock - lastSword <= new int[]{30, 20, 14}[level] && !target.isOnGround()) { point(1); lastSword = -1000; say(Component.text("Hit crystal! " + score, NamedTextColor.GREEN)); }
            else miss(target.isOnGround() ? "Crystal it while it's in the air" : "Too slow after the sword hit"); return; }
        if (mode == Mode.CRYSTALPOP) return; // vanilla damage: the totem pops (scored when it does)
        e.setDamage(0.01); int gap = clock - lastBoom;
        if (lastBoom < 0) { say(Component.text("Now time the next one: 500 ms after this", NamedTextColor.YELLOW)); lastBoom = clock; return; }
        if (gap < 10) { miss("Too early (" + gap * 50 + " ms): it was still protected"); return; }
        if (gap <= new int[]{16, 13, 11}[level]) { point(1); say(Component.text("Perfect d-tap timing (" + gap * 50 + " ms)", NamedTextColor.GREEN)); }
        else miss("Too slow (" + gap * 50 + " ms)");
        lastBoom = clock;
    }
    /** Crystal popping on medium/hard: the bot hops to a new spot on the obsidian. */
    private void hop() { if (level == 0 || target == null || clock < hopAt) return; hopAt = clock + (level == 1 ? 60 : 30); double a = random.nextDouble(Math.PI * 2), r = random.nextDouble(0, 3.2); target.teleport(arena.at(0.5 + Math.cos(a) * r, 1, 4.5 + Math.sin(a) * r, 180)); }
    /* UHC, SMP and mace movement drills */
    private int rodAt = -1000, kbAt = -1, nextStep, bandLow, bandHigh, dropAt = -1; private Location kbFrom, ring; private TextDisplay ringMark;
    @Override public boolean building() { return mode == Mode.WEBTRAP || mode == Mode.BLOCKTRAP || mode == Mode.ANCHOR || mode == Mode.HITCRYSTAL || mode == Mode.OBBYTRAP || mode == Mode.STUNWEB || mode == Mode.CART; }
    /** Your rod hooked the bot: it hops like it got stunned. */
    void rodded() { if (mode != Mode.RODCOMBO || !active(player) || target == null) return; rodAt = clock; Vector away = target.getLocation().toVector().subtract(player.getLocation().toVector()).setY(0); if (away.lengthSquared() > 0) away.normalize().multiply(0.25); target.setVelocity(away.setY(0.36)); say(Component.text("Rodded! Sword it now", NamedTextColor.YELLOW)); }
    private boolean webbed() { return target != null && (target.getLocation().getBlock().getType() == Material.COBWEB || target.getLocation().add(0, 1, 0).getBlock().getType() == Material.COBWEB); }
    private boolean solid(Location l) { return l.getBlock().getType().isSolid(); }
    /** A block you placed (web and block trapping). */
    void placed(org.bukkit.block.Block b) {
        if (!active(player) || target == null) return;
        if (mode == Mode.ANCHOR && waiting && b.getType() == Material.RESPAWN_ANCHOR) begin();
        if ((mode == Mode.OBBYTRAP || mode == Mode.CART) && waiting) { begin(); roundAt = clock; }
        if (mode == Mode.OBBYTRAP && b.getType() == Material.OBSIDIAN && !trapped && shutIn()) { trapped = true; say(Component.text("Trapped! Pour the lava in", NamedTextColor.YELLOW)); player.playSound(player, Sound.BLOCK_STONE_PLACE, 1, 0.6f); }
        if (mode == Mode.STUNWEB && b.getType() == Material.COBWEB) {
            if (guard) miss("Stun it first: axe the shield"); else if (!webbed()) miss("Put the web right where the bot is");
            else { int t = clock - broke; if (t > new int[]{40, 28, 18}[level]) miss("Too slow: the shield's back up"); else { int pts = Math.max(5, 92 - t); score += pts; streak++; point(0); say(Component.text("Stun web! +" + pts + " (stun " + t + " ticks, " + String.format(Locale.ROOT, "%.1f", t / 20.0) + "s)", NamedTextColor.GREEN)); } }
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (b.getType() == Material.COBWEB) b.setType(Material.AIR, false); if (!over) guard(true); }, 30); return; }
        if (mode == Mode.WEBTRAP && b.getType() == Material.COBWEB) {
            if (webbed()) { point(1); say(Component.text("Webbed! Hit it while it's stuck", NamedTextColor.GREEN)); } else miss("Missed: put it right where the bot is");
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (b.getType() == Material.COBWEB) b.setType(Material.AIR, false); }, 60);
        }
        if (mode == Mode.BLOCKTRAP) { Location f = target.getLocation(); boolean head = level == 2; int closed = 0;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (solid(f.clone().add(d[0], 0, d[1])) && (!head || solid(f.clone().add(d[0], 1, d[1])))) closed++;
            if (closed == 4) { point(1); say(Component.text("Trapped!", NamedTextColor.GREEN)); player.playSound(player, Sound.BLOCK_STONE_PLACE, 1, 0.7f);
                Bukkit.getScheduler().runTaskLater(plugin, () -> { for (int x = -2; x <= 2; x++) for (int y = 0; y <= 2; y++) for (int z = -2; z <= 2; z++) { var bl = f.clone().add(x, y, z).getBlock(); if (bl.getType() == Material.COBBLESTONE) bl.setType(Material.AIR, false); } if (target != null) target.teleport(arena.at(random.nextDouble(-8, 8) + 0.5, 1, random.nextDouble(-2, 10) + 0.5, 180)); }, 10); } }
    }
    /** Block trapping: every so often the bot steps out through any open side. */
    private void wander() {
        if (target == null || clock < nextStep) return; nextStep = clock + new int[]{40, 28, 18}[level]; Location f = target.getLocation(); List<int[]> open = new ArrayList<>();
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (!solid(f.clone().add(d[0], 0, d[1])) && !solid(f.clone().add(d[0], 1, d[1])) && solid(f.clone().add(d[0], -1, d[1]))) open.add(d);
        if (!open.isEmpty()) { int[] d = open.get(random.nextInt(open.size())); target.teleport(f.clone().add(d[0], 0, d[1])); }
    }
    /** A ring in the air to fly through (wind charges or elytra). */
    private void newRing() { double a = random.nextDouble(Math.PI * 2), r = random.nextDouble(4, mode == Mode.ELYTRA ? 17 : 13), h = mode == Mode.ELYTRA ? random.nextDouble(8, 30) : random.nextDouble(4, 7 + level * 3); ring = arena.at(0.5 + Math.cos(a) * r, h, 0.5 + Math.sin(a) * r, 0); }
    private void rings() {
        if (ring == null) newRing();
        if (clock % 3 == 0) for (int i = 0; i < 20; i++) { double t = Math.PI * 2 * i / 20; new com.destroystokyo.paper.ParticleBuilder(Particle.DUST).location(ring.clone().add(Math.cos(t) * 1.6, Math.sin(t) * 1.6, 0)).receivers(player).force(true).data(new Particle.DustOptions(org.bukkit.Color.fromRGB(80, 200, 255), 2f)).spawn(); } // forced: seen from any distance
        if (ringMark == null || !ringMark.isValid()) { ringMark = arena.world().spawn(ring, TextDisplay.class, d -> { d.setPersistent(false); d.text(Component.text("◎", NamedTextColor.AQUA)); d.setBillboard(org.bukkit.entity.Display.Billboard.CENTER); d.setSeeThrough(true); d.setGlowing(true); d.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15)); d.setViewRange(4f); var tf = d.getTransformation(); tf.getScale().set(4f, 4f, 4f); d.setTransformation(tf); }); props.add(ringMark); }
        else if (ringMark.getLocation().distanceSquared(ring.clone().add(0, -0.6, 0)) > 0.01) ringMark.teleport(ring.clone().add(0, -0.6, 0));
        if (clock % 10 == 0 && age - lastSay > 30) player.sendActionBar(Component.text("Next ring: " + Math.round(player.getLocation().distance(ring)) + " blocks " + (ring.getY() > player.getLocation().getY() + 2 ? "↑" : ring.getY() < player.getLocation().getY() - 2 ? "↓" : ""), NamedTextColor.AQUA).append(Component.text("  |  Score " + score, NamedTextColor.GRAY)));
        if (player.getEyeLocation().distance(ring) < 2.2 || player.getLocation().distance(ring) < 2.2) { point(1); say(Component.text("Ring " + score, NamedTextColor.GREEN)); newRing(); }
        if (mode == Mode.ELYTRA && player.isOnGround() && clock > 20) skyStart();
    }
    private void skyStart() { Location up = arena.at(0.5, 32, -18.5, 0); player.teleport(up); player.setFallDistance(0); }
    /** Fall timing: up into the sky above the bot. */
    private void drop() { if (target == null) return; double a = random.nextDouble(Math.PI * 2); Location t = target.getLocation(); Location up = t.clone().add(Math.cos(a) * 1.2, new int[]{14, 18, 24}[level], Math.sin(a) * 1.2); up.setDirection(t.toVector().subtract(up.toVector())); player.teleport(up); player.setVelocity(new Vector()); player.setFallDistance(0); dropAt = clock; }
    private void newBand() { bandLow = random.nextInt(5, 15); bandHigh = bandLow + new int[]{4, 3, 2}[level]; say(Component.text("Smash from " + bandLow + "–" + bandHigh + " blocks up", NamedTextColor.AQUA)); }
    private int strafe = 1, strafeFor; private int totemWait, want = -1, flip = 40, broke = -100; private boolean guard; private long popped; private double totemTotal;

    Training(TierNationPvP plugin, ArenaWorld.Arena arena, Player player, Mode mode, int level) {
        this.plugin = plugin; this.arena = arena; this.player = player; this.mode = mode; this.level = level;
        arena.load().whenComplete((ok, error) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (over) return;
            if (error != null) { player.sendMessage(Ui.bad("The training room did not load. Try again.")); close(); return; }
            arena.reset(); scene(); setup(); player.showBossBar(bar); ready = true;
        }));
    }
    @Override public ArenaWorld.Arena arena() { return arena; }
    @Override public String kit() { return mode == Mode.MACE || mode == Mode.STUN || mode == Mode.BACKSTAB ? "Mace" : mode == Mode.LUNGE || mode == Mode.RACE || mode == Mode.LUNGE_MACE || mode == Mode.DTAP ? "Spear Mace" : "Sword"; }
    /* ---------- Minemen-style drill UI: streak sign, buttons, how-to and daily board ---------- */
    private TextDisplay streakSign, boardSign; private final List<Entity> props = new ArrayList<>(); private Interaction tutorial, difficulty, exit; private int signHold;
    private String key() { return mode.name() + ":" + level; }
    private void props() {
        Location s = start(); Vector fwd = s.getDirection().setY(0).normalize(), side = new Vector(-fwd.getZ(), 0, fwd.getX());
        boolean aim = mode.aim(); // in the aim room nothing may float in front of you
        Location base = s.clone().add(fwd.clone().multiply(aim ? 1.5 : 4)).add(0, aim ? 1.2 : 2.4, 0);
        tutorial = button(base.clone().add(side.clone().multiply(-3)), Material.BOOK, "Tutorial"); difficulty = button(base.clone().add(side.clone().multiply(aim ? -5 : 0)), Material.COMPARATOR, "Difficulty"); exit = button(base.clone().add(side.clone().multiply(3)), Material.BARRIER, "Exit");
        props.add(sign(base.clone().add(side.clone().multiply(6)).add(0, aim ? 0.8 : -0.4, 0), Component.text("How do I play?", NamedTextColor.GOLD).append(Component.text("\n" + mode.about, NamedTextColor.WHITE)), 0.9f));
        boardSign = sign(base.clone().add(side.clone().multiply(aim ? -7.5 : -6)).add(0, aim ? 0.8 : -0.4, 0), board(), 0.9f); props.add(boardSign);
        streakSign = null; if (target != null && hitToStart()) { streakSign = sign(target.getLocation().add(0, 2.9, 0), Component.empty(), 1.6f); props.add(streakSign); showStreak(null); }
    }
    private Interaction button(Location at, Material icon, String name) {
        ItemDisplay d = at.getWorld().spawn(at.clone().add(0, 0.5, 0), ItemDisplay.class, x -> { x.setItemStack(new ItemStack(icon)); x.setPersistent(false); x.setBillboard(Display.Billboard.VERTICAL); var t = x.getTransformation(); t.getScale().set(0.8f, 0.8f, 0.8f); x.setTransformation(t); }); props.add(d);
        props.add(sign(at.clone().add(0, 1.25, 0), Component.text(name, NamedTextColor.WHITE), 0.8f));
        Interaction i = at.getWorld().spawn(at, Interaction.class, x -> { x.setPersistent(false); x.setInteractionWidth(1.1f); x.setInteractionHeight(1.1f); x.setResponsive(true); }); props.add(i); return i;
    }
    private TextDisplay sign(Location at, Component text, float size) { return at.getWorld().spawn(at, TextDisplay.class, d -> { d.setPersistent(false); d.setBillboard(Display.Billboard.CENTER); d.text(text); d.setShadowed(true); d.setBackgroundColor(Color.fromARGB(80, 0, 0, 0)); var t = d.getTransformation(); t.getScale().set(size, size, size); d.setTransformation(t); }); }
    /** Today's top five streaks in this drill and level. */
    private Component board() {
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")).toString(); List<Map.Entry<String, Double>> rows = new ArrayList<>();
        for (var p : plugin.profiles.all().values()) { var b = p.drills.get(key()); if (b != null && today.equals(b.on) && b.day > 0) rows.add(Map.entry(p.name, b.day)); }
        rows.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        Component c = Component.text("Daily " + mode.title + " (" + levelName() + ")", NamedTextColor.GOLD); int n = 0;
        for (var r : rows) { if (n == 5) break; c = c.append(Component.text("\n" + ++n + ". " + r.getKey() + " - " + fmt(r.getValue()), NamedTextColor.WHITE)); }
        if (n == 0) c = c.append(Component.text("\nNobody yet today", NamedTextColor.GRAY));
        return c;
    }
    private String fmt(double v) { return mode == Mode.RACE ? String.format(Locale.ROOT, "%.2f/s", v / 100) : mode == Mode.HITREACH ? String.format(Locale.ROOT, "%.2f", v / 100) : mode == Mode.JUMPRESET ? String.format(Locale.ROOT, "%.2f%%", v / 100) : mode.aim() ? String.format(Locale.ROOT, "%.2f", v / 100) : "" + (int) v; }
    private String levelName() { return LEVELS[Math.min(level, LEVELS.length - 1)]; }
    private void showStreak(String ended) { if (streakSign == null) return; streakSign.text(Component.text("Streak: ", NamedTextColor.WHITE).append(Component.text(streak, NamedTextColor.AQUA)).append(ended == null ? Component.empty() : Component.text(" (" + ended + ")", NamedTextColor.GRAY))); signHold = ended == null ? 0 : 50; }
    /** A streak ends: keep the best, tell them, and start again from zero. */
    private void endStreak(String why) {
        if (streak > 0) { int best = plugin.profiles.drill(player.getUniqueId(), player.getName(), key(), streak); say(Component.text("Streak " + streak + " ended: " + why, NamedTextColor.RED));
            if (best > 0) { player.sendMessage(Component.text("★ Goal reached! " + (best == 2 ? "New personal best: " : "New daily best: ") + streak, NamedTextColor.YELLOW)); player.playSound(player, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.4f); }
            showStreak(why); if (boardSign != null) boardSign.text(board()); }
        streak = 0; popAt = -1000; airborne = false;
    }
    /** A click on one of the floating buttons. */
    boolean button(Player p, Entity e) {
        if (e.equals(exit)) { close(); return true; }
        if (e.equals(tutorial)) { p.sendMessage(Ui.line(mode.title + ": " + mode.about, NamedTextColor.GOLD)); p.sendMessage(Component.text(" " + (hitToStart() ? "Your streak shows above the bot." : "30 second runs: your score and time show above your hotbar.") + " " + (usesF() ? "/leave to stop." : "F (swap hands) resets.") + " This level: " + levelInfo(mode, level), NamedTextColor.GRAY)); return true; }
        if (e.equals(difficulty)) { Ui.Menu m = new Ui.Menu(mode.title + " Difficulty", 3); for (int lv = 0; lv < 3; lv++) { int l = lv; m.put(11 + lv * 2, Ui.icon(new Material[]{Material.LIME_DYE, Material.YELLOW_DYE, Material.RED_DYE}[lv], Component.text(LEVELS[lv], lv == level ? NamedTextColor.GREEN : NamedTextColor.GOLD), levelInfo(mode, lv)), c -> { p.closeInventory(); close(); plugin.train(p, mode, l); }); } p.openInventory(m.inv); return true; }
        return false;
    }
    void resetKey() { if (!ready || over || usesF()) return; if (hitToStart()) { endStreak("Reset"); player.teleport(start()); if (mode == Mode.LUNGE_MACE && target != null) inFront(); if (mode == Mode.LUNGE_MACE || mode == Mode.RACE) { waiting = true; clock = 0; lunges = 0; swapped = 0; finished = false; } return; } say(Component.text("Reset", NamedTextColor.YELLOW)); restart(); }
    private void cleanup() { for (Entity e : props) e.remove(); props.clear(); }

    /** The four Minemen-style drills don't count down: the first hit (or the start line) begins them. */
    private boolean hitToStart() { return mode == Mode.RACE || mode == Mode.LUNGE_MACE || mode == Mode.DTAP || mode == Mode.BACKSTAB; }
    /** Like Minemen: drills with a bot don't count down, they start on your first hit. */
    private boolean waitStart() { return hitToStart() || mode.aim() || target != null && mode != Mode.AIM && !crystal() && mode != Mode.BLOCKTRAP && mode != Mode.FALLTIME && mode != Mode.DIVEBOMB && mode != Mode.PEARLBOT; }
    @Override public boolean active(Player p) { return ready && !over && clock >= 0; }
    @Override public List<String[]> info(Player p) { if (hitToStart()) { var b = plugin.profiles.of(player.getUniqueId(), player.getName()).drills.get(key()); String today = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")).toString(); return List.of(new String[]{"drill", mode.title}, new String[]{"difficulty", levelName()}, new String[]{mode == Mode.RACE ? "lunges" : "streak", "" + (mode == Mode.RACE ? lunges : streak)}, new String[]{"daily best", b == null || !today.equals(b.on) ? "0" : fmt(b.day)}, new String[]{"best overall", b == null ? "0" : fmt(b.all)}); } var tb = plugin.profiles.of(player.getUniqueId(), player.getName()).drills.get(key()); String day = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")).toString();
        return List.of(new String[]{"drill", mode.title}, new String[]{"difficulty", LEVELS[level]}, new String[]{"score", "" + score}, new String[]{"missed", "" + misses}, new String[]{"time", waiting ? "-" : Math.max(0, (DRILL_TICKS - Math.max(0, clock)) / 20) + "s"}, new String[]{"daily best", tb == null || !day.equals(tb.on) ? "0" : fmt(tb.day)}, new String[]{"best overall", tb == null ? "0" : fmt(tb.all)}); }

    private void setup() {
        TierNationPvP.fresh(player, GameMode.SURVIVAL);
        player.teleport(start());
        var inv = player.getInventory();
        switch (mode) {
            case MACE -> { inv.setItem(0, Kits.item(Material.MACE, 1)); inv.setItem(1, Kits.item(Material.WIND_CHARGE, 64)); }
            case STUN -> { inv.setItem(0, Kits.item(Material.NETHERITE_AXE, 1)); inv.setItem(1, Kits.item(Material.MACE, 1)); inv.setItem(2, Kits.item(Material.WIND_CHARGE, 64)); }
            case SHIELD -> { inv.setItem(0, Kits.item(Material.DIAMOND_SWORD, 1)); inv.setItem(1, Kits.item(Material.DIAMOND_AXE, 1)); }
            case LUNGE -> { inv.setItem(0, Kits.item(Material.NETHERITE_SWORD, 1)); inv.setItem(1, Kits.item("netherite_spear:S5,J3,U3")); }
            case HOTBAR -> { Material[] m = {Material.NETHERITE_SWORD, Material.NETHERITE_AXE, Material.ENDER_PEARL, Material.GOLDEN_APPLE, Material.MACE, Material.WIND_CHARGE, Material.SHIELD, Material.TOTEM_OF_UNDYING, Material.COBWEB}; for (int i = 0; i < 9; i++) inv.setItem(i, Kits.item(m[i], 1)); }
            case TOTEM, POT -> {}
            case RACE -> { inv.setItem(0, Kits.item(Material.NETHERITE_SWORD, 1)); inv.setItem(1, lungeSpear()); }
            case LUNGE_MACE -> { inv.setItem(0, lungeSpear()); inv.setItem(1, Kits.item("mace:N5,Z2,U3")); inv.setItem(2, stunAxe()); effects(); }
            case DTAP -> { inv.setItem(0, lungeSpear()); inv.setItem(1, Kits.item("mace:N5,U3")); effects(); }
            case BACKSTAB -> { inv.setItem(0, Kits.item("mace:N5,U3")); inv.setItem(1, lungeSpear()); effects(); }
            case BLOCKHIT -> inv.setItem(0, blockSword());
            case AXECRIT -> inv.setItem(0, Kits.item(Material.DIAMOND_AXE, 1));
            case AXESWAP -> { inv.setItem(0, Kits.item(Material.DIAMOND_SWORD, 1)); inv.setItem(1, Kits.item(Material.DIAMOND_AXE, 1)); }
            case RODCOMBO -> { inv.setItem(0, Kits.item(Material.DIAMOND_SWORD, 1)); inv.setItem(1, Kits.item(Material.FISHING_ROD, 1)); }
            case WEBTRAP -> { inv.setItem(0, Kits.item(Material.DIAMOND_SWORD, 1)); inv.setItem(1, Kits.item(Material.COBWEB, 64)); }
            case OBBYTRAP -> { inv.setItem(0, Kits.item(Material.OBSIDIAN, 64)); inv.setItem(1, Kits.item(Material.OBSIDIAN, 64)); inv.setItem(2, new ItemStack(Material.LAVA_BUCKET)); }
            case STUNWEB -> { inv.setItem(0, Kits.item("netherite_axe:S5,U3")); inv.setItem(1, Kits.item(Material.COBWEB, 64)); inv.setItem(2, Kits.item("diamond_sword:S5,U3")); }
            case CART -> { inv.setItem(0, Kits.item(Material.RAIL, 64)); for (int i = 1; i <= 4; i++) inv.setItem(i, new ItemStack(Material.TNT_MINECART)); inv.setItem(5, Kits.item("bow:L1,I1,U3")); inv.setItem(9, new ItemStack(Material.ARROW)); }
            case BLOCKTRAP -> { inv.setItem(0, Kits.item(Material.COBBLESTONE, 64)); inv.setItem(1, Kits.item(Material.COBBLESTONE, 64)); }
            case TOTEMMGMT -> { inv.setItem(0, Kits.item(Material.NETHERITE_SWORD, 1)); inv.setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING)); for (int i = 0; i < 14; i++) inv.setItem(9 + random.nextInt(27), new ItemStack(Material.TOTEM_OF_UNDYING)); inv.setItem(1, Kits.item(Material.GOLDEN_APPLE, 64)); inv.setItem(2, Kits.item(Material.ENDER_PEARL, 16)); }
            case SMPCRIT, KBCONTROL -> inv.setItem(0, Kits.item(Material.NETHERITE_SWORD, 1));
            case WINDMOVE -> inv.setItem(0, Kits.item(Material.WIND_CHARGE, 64));
            case FALLTIME -> inv.setItem(0, Kits.item("mace:N5,U3"));
            case HEIGHTCTRL -> { inv.setItem(0, Kits.item("mace:N5,U3")); inv.setItem(1, Kits.item(Material.WIND_CHARGE, 64)); }
            case STATICCLICK, DYNAMICCLICK, REACTIVE, SMOOTH, STRAFES, BOUNCE -> {}
            case DIVEBOMB -> { inv.setChestplate(Kits.item("elytra:U3")); inv.setItem(0, Kits.item("mace:N5,Z2,U3")); inv.setItem(1, Kits.item(Material.FIREWORK_ROCKET, 64)); inv.setItem(2, Kits.item("netherite_chestplate:P4,U3")); }
            case BOOST -> { inv.setChestplate(Kits.item("elytra:U3")); inv.setItem(0, Kits.item(Material.WIND_CHARGE, 64)); }
            case PEARLBOT -> { inv.setItem(0, Kits.item("mace:N5,Z2,U3")); inv.setItem(1, Kits.item(Material.ENDER_PEARL, 16)); inv.setItem(2, Kits.item(Material.WIND_CHARGE, 64)); player.setCooldown(Material.ENDER_PEARL, 0); effects(); }
            case ELYTRA -> { inv.setChestplate(Kits.item("elytra:U3")); inv.setItem(0, Kits.item(Material.FIREWORK_ROCKET, 64)); inv.setItem(1, Kits.item(Material.FIREWORK_ROCKET, 64)); }
            case CRYSTALPOP, CRYSTALTIME -> { inv.setItem(0, Kits.item(Material.END_CRYSTAL, 64)); inv.setItem(1, Kits.item(Material.END_CRYSTAL, 64)); }
            case ANCHOR -> { inv.setItem(0, Kits.item(Material.RESPAWN_ANCHOR, 64)); inv.setItem(1, Kits.item(Material.GLOWSTONE, 64)); inv.setItem(2, Kits.item(Material.TOTEM_OF_UNDYING, 1)); inv.setItem(3, Kits.item(Material.RESPAWN_ANCHOR, 64)); inv.setItem(4, Kits.item(Material.GLOWSTONE, 64)); }
            case HITCRYSTAL -> { inv.setItem(0, Kits.item("netherite_sword:S5,U3")); inv.setItem(1, Kits.item(Material.OBSIDIAN, 64)); inv.setItem(2, Kits.item(Material.END_CRYSTAL, 64)); }
            default -> inv.setItem(0, Kits.item(Material.DIAMOND_SWORD, 1));
        }
        inv.setHeldItemSlot(0); spawn(); if (waitStart()) { waiting = true; clock = 0; } else clock = -60; props();
        Ui.title(player, Component.text(mode.title, NamedTextColor.LIGHT_PURPLE), Component.text(levelName() + (waiting ? "  ·  hit the bot to begin" : ""), NamedTextColor.GRAY), 4, 36, 8);
    }
    /** The lunge mace lava field reaches well past the dojo walls. */
    private static final int FIELD = 46;
    private boolean inside() { Location q = player.getLocation(); if (mode == Mode.RACE) return Math.abs(q.getX() - arena.x) < RACE_LEN + 1 && Math.abs(q.getZ() - arena.z) < 8 && q.getY() > ArenaWorld.FLOOR - 2 && q.getY() < ArenaWorld.FLOOR + 30; if (mode == Mode.BOOST) return Math.hypot(q.getX() - arena.x, q.getZ() - arena.z) < FIELD + 2 && q.getY() > ArenaWorld.FLOOR - 3;
        if (mode == Mode.DIVEBOMB || mode == Mode.PEARLBOT) return Math.hypot(q.getX() - arena.x, q.getZ() - arena.z) < 26 && q.getY() > ArenaWorld.FLOOR - 3 && q.getY() < ArenaWorld.FLOOR + 90;
        if (mode != Mode.LUNGE_MACE) return arena.inside(player.getLocation()); Location l = player.getLocation(); return Math.hypot(l.getX() - arena.x, l.getZ() - arena.z) < FIELD + 2 && l.getY() > ArenaWorld.FLOOR + LAVA_Y - 6; }
    private Location start() { return mode == Mode.RACE ? arena.at(RACE_START - 3.5, 1, 0.5, -90) : mode == Mode.LUNGE_MACE ? arena.at(0.5, ISLAND_Y + 1, -7.5, 0) : mode == Mode.BOOST ? arena.at(0.5, 1, -40.5, 0) : mode == Mode.PEARLBOT ? arena.at(0.5, PILLAR + 1, -14.5, 0) : mode == Mode.DIVEBOMB ? diveStart() : mode.aim() ? arena.at(0.5, 1, -9.5, 0) : arena.at(0.5, 1, -7.5, 0); }
    private static final int PILLAR = 8; // pearl catch bot: pillar tops, 8 above the colosseum floor
    /** Divebomb: up in the sky at the edge of the bowl, looking down at the middle. */
    private Location diveStart() { double back = level == 2 ? 20 : 15; Location l = arena.at(0.5, 38, -back, 0); l.setPitch(25); return l; }
    private void begin() { if (!waiting) return; waiting = false; clock = 0; roundAt = 0; if (mode == Mode.HEIGHTCTRL) newBand(); plugin.getLogger().info(player.getName() + " started " + mode.title); Ui.title(player, Component.text("GO!", NamedTextColor.GREEN), Component.empty(), 0, 12, 6); player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 1, 2); }
    /** Fell in the lava: back to the start island, streak over. */
    private void lava() { player.setFireTicks(0); if (player.getLocation().getBlock().getType() == Material.LAVA || player.getLocation().getY() < arena.at(0, LAVA_Y + 0.6, 0, 0).getY()) { player.teleport(start()); player.setFireTicks(0); endStreak("Lava"); again(); } }
    private ItemStack lungeSpear() { return Kits.item("netherite_spear:S5,J3,U3"); } // normal lunge cooldown, no spam-lunging
    /** Lunge mace (medium/hard): an axe that only stuns a shield for half a second, so each hit sets up a stun slam. */
    private static ItemStack stunAxe() {
        ItemStack a = Kits.item("netherite_axe:S5,U3");
        a.setData(io.papermc.paper.datacomponent.DataComponentTypes.WEAPON, io.papermc.paper.datacomponent.item.Weapon.weapon().itemDamagePerAttack(1).disableBlockingForSeconds(0.5f).build());
        a.editMeta(m -> { m.displayName(Component.text("Stun Axe", NamedTextColor.AQUA).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false)); m.lore(List.of(Component.text("Stuns a shield for 0.5s", NamedTextColor.GRAY).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false))); });
        return a;
    }
    private void effects() { player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SPEED, DRILL_TICKS + 200, 1, false, false, true)); player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.STRENGTH, DRILL_TICKS + 200, 1, false, false, true)); }
    private void spawn() {
        if (target != null) target.remove();
        target = null;
        if (mode == Mode.TOTEM || mode == Mode.HOTBAR || mode == Mode.POT || mode == Mode.RACE || mode == Mode.WINDMOVE || mode == Mode.ELYTRA || mode == Mode.BOOST) return;
        if (mode.aim() && mode != Mode.STRAFES && mode != Mode.BOUNCE) { spawnDot(); return; } // a floating target, not a bot
        if (mode == Mode.AIM) {
            target = arena.world().spawn(arena.at(0.5, 2, 0, 0), Slime.class, s -> { s.setSize(3 - level); s.setAI(false); s.setGravity(false); s.setGlowing(true); s.setPersistent(false); });
            jump(); return;
        }
        target = arena.world().spawn(arena.at(0.5, 1, 4.5, 180), Mannequin.class, m -> {
            m.setImmovable(mode != Mode.TRACK && mode != Mode.HITREACH && mode != Mode.HITCRYSTAL && mode != Mode.STUNWEB && !fighter()); if (mode == Mode.HITREACH) { m.getEquipment().setHelmet(new ItemStack(Material.DIAMOND_HELMET)); m.getEquipment().setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE)); m.getEquipment().setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS)); m.getEquipment().setBoots(new ItemStack(Material.DIAMOND_BOOTS)); m.getEquipment().setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD)); } if (fighter()) { m.getEquipment().setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD)); m.getEquipment().setChestplate(new ItemStack(Material.IRON_CHESTPLATE)); } m.setPersistent(false); m.setDescription(null); m.customName(Component.text(mode == Mode.STRAFES ? "Strafe Bot" : mode == Mode.BOUNCE ? "Bounce Bot" : mode == Mode.DIVEBOMB ? "Divebomb Bot" : mode == Mode.PEARLBOT ? "Pearl Catch Bot" : mode == Mode.HITREACH ? "Hit Reach Bot" : mode == Mode.JUMPRESET ? "Jump Reset Bot" : fighter() ? "Sparring Bot" : "Target", NamedTextColor.RED)); m.setCustomNameVisible(true);
            if (mode == Mode.STUN || mode == Mode.SHIELD || mode == Mode.AXESWAP || mode == Mode.BACKSTAB || mode == Mode.LUNGE_MACE) m.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
            if (mode == Mode.CRYSTALPOP) m.getEquipment().setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
            if (mode == Mode.ANCHOR || mode == Mode.OBBYTRAP || mode == Mode.CART) m.setInvulnerable(true); // blasts and lava: it must not die
            if (mode == Mode.STUNWEB) m.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD));
            if (mode == Mode.OBBYTRAP || mode == Mode.STUNWEB || mode == Mode.CART) m.customName(Component.text(mode == Mode.OBBYTRAP ? "Obby Trap Bot" : mode == Mode.STUNWEB ? "Stun Web Bot" : "Insta Cart Bot", NamedTextColor.LIGHT_PURPLE));
            if (mode == Mode.ANCHOR || mode == Mode.HITCRYSTAL) { m.getEquipment().setArmorContents(new ItemStack[]{new ItemStack(Material.NETHERITE_BOOTS), new ItemStack(Material.NETHERITE_LEGGINGS), new ItemStack(Material.NETHERITE_CHESTPLATE), new ItemStack(Material.NETHERITE_HELMET)}); m.customName(Component.text(mode == Mode.ANCHOR ? "Anchor Bot" : "Hit Crystal Bot", NamedTextColor.LIGHT_PURPLE)); }
            if (mode == Mode.DTAP) { m.getEquipment().setItemInMainHand(new ItemStack(Material.MACE)); m.getEquipment().setItemInOffHand(new ItemStack(Material.SHIELD)); }
            if (mode == Mode.LUNGE_MACE || mode == Mode.STRAFES || mode == Mode.BOUNCE) m.setGravity(false);
            if (mode == Mode.BACKSTAB || mode == Mode.LUNGE_MACE || mode == Mode.DTAP) m.customName(Component.text(mode == Mode.BACKSTAB ? "Backstab Bot" : mode == Mode.DTAP ? "D-Tap Bot" : "Lunge Mace Bot", NamedTextColor.LIGHT_PURPLE));
            Avatars.mark(m); // shows as a player so its swings animate
        });
        if (mode == Mode.STUN || mode == Mode.AXESWAP || mode == Mode.BACKSTAB || mode == Mode.STUNWEB || mode == Mode.LUNGE_MACE) guard(true);
        if (mode == Mode.LUNGE_MACE) inFront(); // waits right in front of you until you punch it
    }
    /** Puts the aim target at a new spot within reach. */
    private void jump() {
        double yaw = Math.toRadians(random.nextDouble(-55, 56) * (0.6 + level * 0.3)), dist = 2.3;
        target.teleport(player.getLocation().clone().add(-Math.sin(yaw + Math.toRadians(player.getYaw())) * dist, random.nextDouble(0.2, 1.7), Math.cos(yaw + Math.toRadians(player.getYaw())) * dist));
    }

    @Override public void tick() {
        if (!ready || over) return; age++; status();
        if (streakSign != null && target != null && target.isValid()) streakSign.teleport(target.getLocation().add(0, 2.9, 0));
        if (waiting) { // nothing counts until the first hit
            ++idle;
            if (mode == Mode.RACE) { if (clock % 10 == 0 || true) raceLines(); if (player.getLocation().getX() - arena.x > RACE_START) begin(); }
            if (mode == Mode.LUNGE_MACE) lava(); if (mode == Mode.BACKSTAB || mode == Mode.DTAP || mode == Mode.LUNGE_MACE) face();
            if ((mode == Mode.STRAFES || mode == Mode.BOUNCE) && target != null) { target.teleport(arena.at(0.5, 1, start().getZ() - arena.z + 2.8, 180)); face(); }
            if (!inside()) player.teleport(start());
            return;
        }
        clock++;
        if (!inside()) player.teleport(start());
        if (mode == Mode.LUNGE_MACE) lava();
        if (clock < 0) { if (clock % 20 == 0) Ui.title(player, Component.text(-clock / 20, NamedTextColor.YELLOW), Component.text(mode.about, NamedTextColor.GRAY), 0, 22, 4); return; }
        if (clock == 0) { Ui.title(player, Component.text("GO!", NamedTextColor.GREEN), Component.empty(), 0, 12, 6); if (mode == Mode.TOTEM) totemWait = 20; }
        if (mode == Mode.TRACK) strafeTarget();
        if (fighter()) spar();
        if (mode == Mode.HITREACH) reachBot();
        if (mode.aim()) aimTick();
        if (mode == Mode.DIVEBOMB) { if (clock == 0) newDive(); divebomb(); }
        if (mode == Mode.BOOST) boost();
        if (mode == Mode.PEARLBOT) { if (clock == 0) newPillar(); pearlBot(); }
        if (mode == Mode.BLOCKTRAP) { face(); wander(); }
        if (mode == Mode.OBBYTRAP && !trapped) { face(); wander(); }
        if (mode == Mode.STUNWEB) { face(); if (guard && target != null && !target.isHandRaised()) target.startUsingItem(EquipmentSlot.OFF_HAND); if (!guard && clock - broke > new int[]{40, 28, 18}[level] + 12 && !webbed()) guard(true); stunWebMove(); }
        if (mode == Mode.CART) face();
        if (mode == Mode.WINDMOVE || mode == Mode.ELYTRA) { if (clock == 0 && mode == Mode.ELYTRA) skyStart(); rings(); }
        if (mode == Mode.FALLTIME) { face(); if (clock == 0 || dropAt >= 0 && clock - dropAt > 8 && player.isOnGround()) { if (clock > 0) miss("Landed: smash right before you touch down"); drop(); } }
        if (mode == Mode.HEIGHTCTRL) { face(); if (clock == 0) newBand(); }
        if (mode == Mode.AXESWAP) { face(); if (guard && target != null && !target.isHandRaised()) target.startUsingItem(EquipmentSlot.OFF_HAND); if (!guard && clock - broke > swapWindow() + 4) guard(true); }
        if (crystal() && target != null && target.isValid()) { face(); if (mode == Mode.CRYSTALPOP) hop(); else if (target.getHealth() < 20) target.setHealth(20);
            if (mode == Mode.HITCRYSTAL && target.isOnGround() && clock - lastSword > 30 && target.getLocation().distance(arena.at(0.5, 1, 4.5, 180)) > 3) target.teleport(arena.at(0.5, 1, 4.5, 180)); }
        if (mode == Mode.ANCHOR && target != null) face();
        switch (mode) { case TOTEM -> totem(); case HOTBAR -> hotbar(); case POT -> potion(); case STUN, SHIELD -> shield(); case RACE -> race(); case BACKSTAB -> backstab(); case LUNGE_MACE -> { face(); if (guard && target != null && !target.isHandRaised()) target.startUsingItem(EquipmentSlot.OFF_HAND); if (!guard && clock - broke >= 10) guard(true); /* always shielding: the stun axe only opens it for half a second */ if (airborne && player.isOnGround() && clock - kill > 8) { endStreak("Landed"); again(); } } case DTAP -> dtap(); default -> {} }
        lungeCheck();
        if (streakSign != null && target != null && target.isValid()) { streakSign.teleport(target.getLocation().add(0, 2.9, 0)); if (signHold > 0 && --signHold == 0) showStreak(null); }
        if (hitToStart()) { if (clock % 4 == 0) bar.name(Component.text(mode.title + " (" + levelName() + ")   " + (mode == Mode.RACE ? "Lunges " + lunges : "Streak " + streak))); bar.progress(1); return; } // endless: streaks, not a timer
        if (goal()) { bar.progress(Math.max(0, 1 - tries / (float) goalN())); if (clock % 4 == 0) bar.name(Component.text(mode.title + " (" + LEVELS[level] + ")   " + tries + "/" + goalN() + "   " + (tries == 0 ? "-" : fmt(score)))); return; }
        bar.progress(Math.max(0, 1 - clock / (float) DRILL_TICKS));
        if (clock % 4 == 0) bar.name(Component.text(mode.title + " (" + LEVELS[level] + ")   Score " + score));
        if (clock >= DRILL_TICKS) finishDrill();
    }

    /* ---------- drill rooms ---------- */
    private void put(int x, int y, int z, String block) { var b = arena.world().getBlockAt(arena.x + x, ArenaWorld.FLOOR + y, arena.z + z); arena.remember(b, b.getBlockData(), false); b.setBlockData(ArenaWorld.data(block), false); }
    private void label(double x, double y, double z, Component text, float size) { arena.world().spawn(arena.at(x, y, z, 0), TextDisplay.class, d -> { d.setPersistent(false); d.setBillboard(Display.Billboard.CENTER); d.text(text); d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0)); d.setShadowed(true); var t = d.getTransformation(); t.getScale().set(size, size, size); d.setTransformation(t); }); }
    /** Each Minemen-style drill gets its own room, built over the dojo floor (and put back when it's done). */
    private void scene() {
        switch (mode) {
            case RACE -> { // a long race track (past the dojo walls) with kerbs, walls, lanterns, a start line and a chequered finish arch
                World w = arena.world();
                for (int x = -RACE_LEN - 2; x <= RACE_LEN + 2; x++) for (int z = -7; z <= 7; z++) { int az = Math.abs(z); double d = Math.hypot(x, z);
                    for (int y = 1; y <= (d > 20 && d < 30 ? ArenaShape.MAX_Y : 10); y++) if (!w.getBlockAt(arena.x + x, ArenaWorld.FLOOR + y, arena.z + z).getType().isAir()) put(x, y, z, "AIR"); // no dojo walls across the track
                    put(x, -1, z, "STONE");
                    if (Math.abs(x) > RACE_LEN) { put(x, 0, z, "STONE_BRICKS"); for (int y = 1; y <= 3; y++) put(x, y, z, "STONE_BRICKS"); continue; } // end walls
                    if (az <= 5) put(x, 0, z, x == RACE_START ? "WHITE_CONCRETE" : x >= RACE_FINISH && x <= RACE_FINISH + 1 ? ((x + z) & 1) == 0 ? "BLACK_CONCRETE" : "WHITE_CONCRETE" : ArenaShape.hash(x * 31 + z * 7, 901) > 0.7 ? "COBBLESTONE" : ArenaShape.hash(x * 13 + z, 902) > 0.5 ? "ANDESITE" : "STONE");
                    else if (az == 6) put(x, 0, z, ((x >> 1) & 1) == 0 ? "RED_CONCRETE" : "WHITE_CONCRETE");
                    else { put(x, 0, z, "STONE_BRICKS"); put(x, 1, z, "STONE_BRICKS"); put(x, 2, z, x % 5 == 0 ? "LANTERN" : "STONE_BRICK_WALL[up=true]"); } }
                for (int y = 1; y <= 8; y++) for (int z = -6; z <= 6; z++) { boolean post = Math.abs(z) == 6; if (post || y >= 7) put(RACE_FINISH, y, z, post && y < 7 ? "STONE_BRICKS" : ((y + z) & 1) == 0 ? "BLACK_WOOL" : "WHITE_WOOL"); }
                label(RACE_FINISH + 0.5, 9.6, 0.5, Component.text("FINISH", NamedTextColor.WHITE, net.kyori.adventure.text.format.TextDecoration.BOLD), 3.4f);
                label(RACE_START + 0.5, 3, 0.5, Component.text("START", NamedTextColor.YELLOW, net.kyori.adventure.text.format.TextDecoration.BOLD), 2.2f);
                for (int x = RACE_START + 20; x < RACE_FINISH; x += 20) label(x + 0.5, 2.2, 6.5, Component.text((x - RACE_START) + "m", NamedTextColor.GRAY), 1.4f);
            }
            case LUNGE_MACE -> { // a big lava lake with floating islands, well past the dojo walls
                World w = arena.world();
                for (int x = -FIELD - 1; x <= FIELD + 1; x++) for (int z = -FIELD - 1; z <= FIELD + 1; z++) { double d = Math.hypot(x, z); if (d > FIELD + 1.5) continue;
                    if (d > FIELD) { for (int y = LAVA_Y - 1; y <= LAVA_Y + 1; y++) put(x, y, z, "POLISHED_BLACKSTONE_BRICKS"); continue; } // the rim keeps the lava in
                    put(x, LAVA_Y - 1, z, "BLACKSTONE"); put(x, LAVA_Y, z, "LAVA"); // lava sits well below the islands
                    for (int y = LAVA_Y + 1; y <= (d > 21 && d < 29 ? ArenaShape.MAX_Y : 9); y++) if (!w.getBlockAt(arena.x + x, ArenaWorld.FLOOR + y, arena.z + z).getType().isAir()) put(x, y, z, "AIR"); } // no floor, walls or invisible ceiling left
                island(0, -8, 3.2); // only your start island: the bot hovers over the open lava
            }
            case CRYSTALPOP, CRYSTALTIME, ANCHOR, HITCRYSTAL -> { for (int x = -6; x <= 6; x++) for (int z = -2; z <= 11; z++) if (Math.hypot(x, z - 4.5) <= 6.2) put(x, 0, z, "OBSIDIAN"); } // crystals need obsidian
            case DTAP -> { // a sand bowl with sandstone contour lines
                for (int x = -22; x <= 22; x++) for (int z = -22; z <= 22; z++) { double d = Math.hypot(x, z) + ArenaShape.noise(x, z, 6, 904) * 3; if (Math.hypot(x, z) < 22) put(x, 0, z, ((int) d) % 6 == 0 ? "SMOOTH_SANDSTONE" : "SAND"); }
            }
            case BACKSTAB -> { // a dusty ring with giant mushrooms round it
                for (int x = -22; x <= 22; x++) for (int z = -22; z <= 22; z++) { double d = Math.hypot(x, z); if (d < 22) put(x, 0, z, d > 19 ? "MUD_BRICKS" : ArenaShape.hash(x * 7 + z * 3, 905) > 0.6 ? "COARSE_DIRT" : "PACKED_MUD"); }
                for (int k = 0; k < 6; k++) { double a = k * Math.PI / 3 + 0.4; int mx = (int) Math.round(Math.cos(a) * 20), mz = (int) Math.round(Math.sin(a) * 20), h = 6 + k % 3;
                    for (int y = 1; y <= h; y++) put(mx, y, mz, "MUSHROOM_STEM");
                    for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) { double q = Math.hypot(x, z); if (q <= 3.2) put(mx + x, h + 1, mz + z, "RED_MUSHROOM_BLOCK"); if (q <= 3.6 && q > 2.6) put(mx + x, h, mz + z, "RED_MUSHROOM_BLOCK"); } }
            }
            case STATICCLICK, DYNAMICCLICK, REACTIVE, SMOOTH, STRAFES, BOUNCE -> aimRoom();
            case OBBYTRAP, STUNWEB -> bowl(new String[]{"GRASS_BLOCK", "GRASS_BLOCK", "PODZOL", "GRASS_BLOCK"}, new String[]{"DIRT", "STONE", "COARSE_DIRT"}, new String[]{"CHERRY_LEAVES", "PINK_TERRACOTTA", "GRASS_BLOCK", "MOSS_BLOCK"}, 951);
            case CART -> bowl(new String[]{"SAND", "SAND", "SANDSTONE", "SAND"}, new String[]{"SANDSTONE", "SMOOTH_SANDSTONE"}, new String[]{"ORANGE_TERRACOTTA", "TERRACOTTA", "BROWN_TERRACOTTA", "CUT_SANDSTONE"}, 952);
            case DIVEBOMB -> terraces();
            case BOOST -> field();
            case PEARLBOT -> colosseum();
            case HITREACH -> bowl(new String[]{"STONE", "ANDESITE", "STONE", "COBBLESTONE", "TUFF"}, new String[]{"STONE", "ANDESITE", "DEEPSLATE"}, new String[]{"BLUE_TERRACOTTA", "LIGHT_BLUE_TERRACOTTA", "PURPLE_TERRACOTTA", "MAGENTA_TERRACOTTA", "RED_TERRACOTTA", "LIME_TERRACOTTA", "MOSS_BLOCK"}, 911);
            case JUMPRESET -> bowl(new String[]{"SNOW_BLOCK", "SNOW_BLOCK", "WHITE_CONCRETE_POWDER", "SNOW_BLOCK"}, new String[]{"SNOW_BLOCK", "PACKED_ICE", "CALCITE"}, new String[]{"SNOW_BLOCK", "BLUE_ICE", "PACKED_ICE"}, 912);
            case WTAP, STAP, STRAFE, BLOCKHIT, COMBO, HITSELECT, SMPCRIT, KBCONTROL -> bowl(new String[]{"GRASS_BLOCK", "GRASS_BLOCK", "GRASS_BLOCK", "MOSS_BLOCK", "COARSE_DIRT"}, new String[]{"STONE", "ANDESITE", "GRAVEL"}, new String[]{"GRASS_BLOCK", "MOSS_BLOCK", "STONE", "SNOW_BLOCK"}, 913);
            case AXECRIT, AXESWAP, SHIELD -> bowl(new String[]{"RED_SAND", "RED_SAND", "TERRACOTTA", "COARSE_DIRT"}, new String[]{"TERRACOTTA", "ORANGE_TERRACOTTA", "RED_TERRACOTTA"}, new String[]{"ORANGE_TERRACOTTA", "YELLOW_TERRACOTTA", "WHITE_TERRACOTTA", "BROWN_TERRACOTTA", "RED_TERRACOTTA"}, 914);
            default -> {}
        }
    }
    /**
     * A bowl-shaped drill map (Minemen style): a flat fighting floor in the middle, then the ground rises into hills all round,
     * striped and patched with colour so you can always read the terrain. floor/wall: blocks to mix; colour: patch colours on the slopes.
     */
    private void bowl(String[] floor, String[] wall, String[] colour, int seed) {
        int r = 23, flat = 15;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            double d = Math.hypot(x, z); if (d > r + 0.5) continue; int n = x * 73 + z * 31;
            if (d <= flat) { put(x, 0, z, pick(floor, ArenaShape.hash(n, seed))); continue; }
            double rise = (d - flat) * 1.05 + ArenaShape.noise(x, z, 5, seed + 1) * 2.5; int h = (int) Math.max(1, Math.min(9, rise));
            String patch = colour[(int) (Math.abs(ArenaShape.noise(x, z, 4, seed + 2)) * 997) % colour.length];
            for (int y = 0; y <= h; y++) put(x, y, z, y == h ? patch : pick(wall, ArenaShape.hash(n + y * 7, seed + 3)));
        }
    }
    /** Divebomb: a stone bowl in terraces, each step outlined, so you can judge your height on the way down. */
    private void terraces() {
        for (int x = -23; x <= 23; x++) for (int z = -23; z <= 23; z++) { double d = Math.hypot(x, z) + ArenaShape.noise(x, z, 7, 921) * 2.5; if (Math.hypot(x, z) > 23.5) continue;
            int step = Math.max(0, (int) ((d - 7) / 3)), h = Math.min(8, step); boolean edge = d > 7 && ((d - 7) % 3) < 0.8;
            for (int y = 0; y <= h; y++) put(x, y, z, y < h ? "STONE" : edge ? "POLISHED_ANDESITE" : ArenaShape.hash(x * 7 + z * 13, 922) > 0.85 ? "ANDESITE" : "SMOOTH_STONE"); }
    }
    /** Elytra boost: a long open field (past the dojo walls), start line at one end. */
    private void field() {
        World w = arena.world();
        for (int x = -FIELD - 1; x <= FIELD + 1; x++) for (int z = -FIELD - 1; z <= FIELD + 1; z++) { double d = Math.hypot(x, z); if (d > FIELD + 1.5) continue;
            put(x, 0, z, d > FIELD ? "MOSSY_STONE_BRICKS" : ArenaShape.hash(x * 11 + z * 5, 931) > 0.82 ? "MOSS_BLOCK" : "GRASS_BLOCK");
            for (int y = 1; y <= (d > 21 && d < 29 ? ArenaShape.MAX_Y : 9); y++) if (!w.getBlockAt(arena.x + x, ArenaWorld.FLOOR + y, arena.z + z).getType().isAir()) put(x, y, z, "AIR");
            if (d > FIELD - 3 && d <= FIELD && ArenaShape.hash(x * 3 + z * 17, 932) > 0.93) for (int y = 1; y <= 4 + (int) (ArenaShape.hash(x + z, 933) * 6); y++) put(x, y, z, "BAMBOO"); }
        for (int x = -3; x <= 3; x++) put(x, 0, -40, "WHITE_CONCRETE"); // the start line
        for (int k = 1; k <= 8; k++) { int z = -40 + k * 10; if (z > FIELD - 2) break; label(0.5, 1.4, z + 0.5, Component.text(k * 10 + " blocks", NamedTextColor.WHITE), 1.6f); put(-6, 0, z, "YELLOW_CONCRETE"); put(6, 0, z, "YELLOW_CONCRETE"); }
    }
    /** Pearl catch bot: a teal colosseum; your pillar at one end, the bot's pillar moves each try. */
    private void colosseum() {
        for (int x = -23; x <= 23; x++) for (int z = -23; z <= 23; z++) { double d = Math.hypot(x, z); if (d > 23.5) continue;
            if (d > 21) { for (int y = 0; y <= 9; y++) put(x, y, z, y == 9 ? "DARK_PRISMARINE_SLAB" : (y % 4 == 3 && ((x + z) & 3) == 0) ? "SEA_LANTERN" : y < 2 ? "DARK_PRISMARINE" : "PRISMARINE_BRICKS"); continue; }
            put(x, 0, z, ((Math.abs(x) + Math.abs(z)) % 6 == 0) ? "DARK_PRISMARINE" : ArenaShape.hash(x * 5 + z * 9, 941) > 0.7 ? "PRISMARINE" : "PRISMARINE_BRICKS"); }
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 1; y <= PILLAR; y++) put(x, y, -14 + z, y == PILLAR ? (x == 0 && z == 0 ? "SEA_LANTERN" : "DARK_PRISMARINE") : "PRISMARINE_BRICKS");
    }
    private static String pick(String[] from, double r) { return from[Math.min(from.length - 1, (int) (r * from.length))]; }
    private static final int ISLAND_Y = 5, LAVA_Y = -7;
    /** Lunge swap track: ends at x = ±RACE_LEN, start line and finish arch (82 blocks of track between them). */
    private static final int RACE_LEN = 46, RACE_START = -40, RACE_FINISH = 42; // floating island tops, lava 12 blocks below them
    private void island(int cx, int cz, double r) {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) { double q = Math.hypot(x, z); if (q > r) continue; String top = ArenaShape.hash((cx + x) * 17 + cz + z, 906) > 0.8 ? "OXIDIZED_CUT_COPPER" : ArenaShape.hash((cx + x) * 5 + cz * 3 + z, 907) > 0.5 ? "DEEPSLATE_TILES" : "COBBLED_DEEPSLATE";
            put(cx + x, ISLAND_Y, cz + z, top); if (q < r - 0.9) put(cx + x, ISLAND_Y - 1, cz + z, "TUFF"); } // floating: no pillars down to the lava
    }

    /* ---------- drills ---------- */
    /** Called on every swing: a lunge shows up as a burst of speed right after a swing with the spear. */
    void swing() { if (!active(player)) return; if (mode.aim()) { aimClick(); return; }
        if (waiting && mode == Mode.LUNGE_MACE && target != null && target.isValid()) { // a punch at the waiting bot starts it, even if the hit itself didn't land
            Location eye = player.getEyeLocation(); Vector to = target.getLocation().add(0, 1, 0).toVector().subtract(eye.toVector());
            if (to.length() < 4.5 && to.clone().normalize().dot(eye.getDirection()) > 0.8) { begin(); launch(); return; } } if (player.getInventory().getItemInMainHand().getType() == Material.NETHERITE_SPEAR) { swingAt = clock; swingSpeed = horizontal(); } }
    void slot() { if (active(player)) lastSwap = clock; }
    private double horizontal() { Vector v = player.getVelocity(); return Math.hypot(v.getX(), v.getZ()); }
    private void lungeCheck() {
        if (clock - swingAt > 4 || clock - lastLunge < 4) return;
        if (horizontal() > swingSpeed + 0.3 && horizontal() > 0.55) { lunges++; boolean swap = lastSwap > lastLunge; if (swap) swapped++; lastLunge = clock; swingAt = -1000;
            if (mode == Mode.RACE) say(Component.text("Lunges: " + lunges + " | Swapped: " + swapped, swap ? NamedTextColor.GREEN : NamedTextColor.YELLOW)); }
    }
    /** Run down the track: start line at RACE_START, finish at RACE_FINISH. */
    private void race() {
        double x = player.getLocation().getX() - arena.x;
        if (clock % 10 == 0) raceLines();
        if (!finished && x >= RACE_FINISH) { finished = true; double secs = Math.max(0.5, clock / 20.0); score = (int) Math.round(lunges / secs * 100);
            player.sendMessage(Ui.line(String.format(Locale.ROOT, "Lunge speed: %.2f/s (%.2fs, %d/%d swapped)", lunges / secs, secs, swapped, lunges), NamedTextColor.AQUA));
            Ui.title(player, Component.text(String.format(Locale.ROOT, "%.2f/s", lunges / secs), NamedTextColor.AQUA), Component.text(swapped + "/" + lunges + " swapped", NamedTextColor.WHITE), 0, 40, 10);
            int best = plugin.profiles.drill(player.getUniqueId(), player.getName(), key(), score); if (best > 0) { player.sendMessage(Component.text("★ Goal reached! " + (best == 2 ? "New personal best!" : "New daily best!"), NamedTextColor.YELLOW)); player.playSound(player, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.4f); }
            if (boardSign != null) boardSign.text(board());
            Bukkit.getScheduler().runTaskLater(plugin, () -> { if (over) return; player.teleport(start()); if (mode == Mode.LUNGE_MACE) inFront(); lunges = 0; swapped = 0; finished = false; waiting = true; clock = 0; }, 30); } // run it again
    }
    private void raceLines() { if (idle % 10 != 0 && waiting) return; for (int z = -5; z <= 5; z++) { player.spawnParticle(Particle.END_ROD, arena.at(RACE_START + 0.5, 1.3, z + 0.5, 0), 1, 0, 0, 0, 0); } }
    /** Lunge mace, before the drill: the bot floats right in front of you, waiting for a punch. */
    private void inFront() { if (target == null || !target.isValid()) return; Location s = start(); target.teleport(s.clone().add(s.getDirection().setY(0).normalize().multiply(2.8)).add(0, 0.2, 0)); face(); }
    /** The first punch: the bot jumps ahead of where you look and you're thrown up, higher the further it went (10 to 20 blocks). */
    private void launch() {
        Vector look = player.getLocation().getDirection().setY(0); if (look.lengthSquared() < 1e-4) look = new Vector(0, 0, 1); front = look.normalize(); lunges(level + 1); front = null;
        Location you = player.getLocation(), t = target.getLocation(); double d = Math.hypot(t.getX() - you.getX(), t.getZ() - you.getZ());
        double h = Math.max(10, Math.min(20, 10 + d * 0.35)) + Math.max(0, t.getY() - you.getY()); double vy = 0.56 + 0.075 * h;
        player.setVelocity(new Vector(0, vy, 0)); player.setFallDistance(0); airborne = true; kill = clock;
        player.playSound(player, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.9f, 0.9f); say(Component.text("Up you go! Lunge to it and mace it", NamedTextColor.YELLOW));
    }
    /** Lunge mace: landed or fell in, so back to the start island with the bot in front, punch to go again. */
    private void again() { player.teleport(start()); player.setVelocity(new Vector()); inFront(); waiting = true; }
    private Vector front; // set while picking the bot's first island: prefer ones ahead of you
    /** The bot stands on the floating island closest to so many lunges away from you. */
    private void lunges(int n) {
        if (!islands.isEmpty()) { Location you = player.getLocation(); double want = 4.5 * n; Location best = null; double gap = 1e9;
            Vector look = front != null ? front : mode == Mode.LUNGE_MACE ? player.getLocation().getDirection().setY(0) : null; if (look != null && look.lengthSquared() > 1e-4) look.normalize(); else look = null;
            boolean ahead = false; if (look != null) for (Location l : islands) { Vector to = l.toVector().subtract(you.toVector()).setY(0); if (l.distance(you) > 5 && to.lengthSquared() > 0 && to.normalize().dot(look) > 0.82) { ahead = true; break; } }
            for (Location l : islands) { double g = Math.abs(l.distance(you) - want) + ThreadLocalRandom.current().nextDouble(2);
                if (look != null) { Vector to = l.toVector().subtract(you.toVector()).setY(0); double dot = to.lengthSquared() > 0 ? to.normalize().dot(look) : -1; if (ahead && dot < 0.82) continue; g += (1 - dot) * 12; } /* only where you're looking */ if (g < gap && l.distance(you) > 5) { gap = g; best = l; } }
            if (best != null) { target.teleport(best.clone().add(0, mode == Mode.LUNGE_MACE ? 3.0 : 1, 0)); return; } } /* the lunge mace bot hovers above its island */
        if (mode == Mode.LUNGE_MACE) { // hover over the lava, so many lunges ahead of where you look (turned back inwards near the rim)
            Location you = player.getLocation(); Vector look = front != null ? front.clone() : you.getDirection().setY(0); if (look.lengthSquared() < 1e-4) look = new Vector(0, 0, 1); look.normalize(); double want = 4.5 * n;
            for (int tries = 0; tries < 24; tries++) { double turn = Math.toRadians((tries == 0 ? 0 : random.nextDouble(-30, 30)) + (tries > 12 ? 180 : 0)), c = Math.cos(turn), sn = Math.sin(turn);
                Vector dir = new Vector(look.getX() * c - look.getZ() * sn, 0, look.getX() * sn + look.getZ() * c); double x = you.getX() - arena.x + dir.getX() * want, z = you.getZ() - arena.z + dir.getZ() * want;
                if (Math.hypot(x, z) < FIELD - 5 && Math.hypot(x, z + 8) > 4.5) { target.teleport(arena.at(x, ISLAND_Y + 3.0, z, 0)); face(); return; } }
            target.teleport(arena.at(0.5, ISLAND_Y + 3.0, 6.5, 0)); return; }
        Location you = player.getLocation(); double a = random.nextDouble(Math.PI * 2), d = Math.min(20, 5.5 * n);
        for (int tries = 0; tries < 30; tries++) { double x = you.getX() - arena.x + Math.cos(a) * d, z = you.getZ() - arena.z + Math.sin(a) * d; if (Math.hypot(x, z) < 20) { target.teleport(arena.at(x, 1, z, 0)); return; } a = random.nextDouble(Math.PI * 2); }
        target.teleport(arena.at(0.5, 1, 0.5, 0));
    }
    private void face() { if (target == null || !target.isValid()) return; Vector to = player.getLocation().toVector().subtract(target.getLocation().toVector()); float yaw = (float) Math.toDegrees(Math.atan2(-to.getX(), to.getZ())); target.setRotation(yaw, 0); if (target instanceof Mannequin m) m.setBodyYaw(yaw); }
    /** The bot always faces you with its shield up; land and the streak is over. */
    private void backstab() { if (!airborne) face(); /* once you're up it stops turning, so you can get behind it */ if (target != null && !target.isHandRaised()) target.startUsingItem(EquipmentSlot.OFF_HAND); if (airborne && player.isOnGround() && clock - broke > 6) endStreak("Landed"); }
    /** The totem: popped by the first hit, back after a moment if you don't follow up. */
    /** D-tap: up into the sky above the bot, a little off to one side, looking down at it. */
    private void sky() {
        if (target == null) return; double a = random.nextDouble(Math.PI * 2); Location t = target.getLocation();
        Location up = t.clone().add(Math.cos(a) * 2.5, 22, Math.sin(a) * 2.5); /* high enough to switch to the spear and line it up */ Vector look = t.toVector().subtract(up.toVector());
        up.setDirection(look); player.teleport(up); player.setVelocity(new Vector()); player.setFallDistance(0); inAir = true;
        player.getInventory().setHeldItemSlot(0); player.playSound(player, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.8f, 1f);
    }
    private void dtap() { face(); int window = new int[]{40, 20, 10}[level];
        if (inAir && player.isOnGround()) { inAir = false; endStreak("Landed"); totemBack(); say(Component.text("Landed. Punch the bot to go up again", NamedTextColor.YELLOW)); }
        else if (popAt > 0 && clock - popAt > window) { endStreak("Too slow"); totemBack(); } }
    private void totemBack() { if (target != null) target.getWorld().playSound(target.getLocation(), Sound.ITEM_ARMOR_EQUIP_GOLD, 0.6f, 1.2f); }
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
        say(Component.text(String.format(Locale.ROOT, "%.2fs", seconds), seconds < 0.6 ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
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
    private void took(long since, double good) { double s = (System.nanoTime() - since) / 1e9; totemTotal += s; score++; say(Component.text(String.format(Locale.ROOT, "%.2fs", s), s < good ? NamedTextColor.GREEN : NamedTextColor.YELLOW)); player.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.6f); }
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
        if (crystal() && e instanceof EnderCrystal) return false; // blow your own crystals
        if (mode == Mode.LUNGE_MACE && waiting && e.equals(target) && ready && !over) { begin(); launch(); return true; } // the punch starts it straight away
        if (e instanceof Interaction && button(p, e)) return true;
        if (e.equals(target) && waiting && ready && !over) return false; // the first hit starts the drill
        if (!e.equals(target) || !active(player)) return true;
        if (mode != Mode.AIM) return false;
        point(1); jump(); return true;
    }
    /** Vanilla worked out a hit on our target. */
    @Override public void hit(Player p, EntityDamageByEntityEvent e) {
        if (waiting && e.getEntity().equals(target) && e.getDamager().equals(player)) { begin(); if (mode == Mode.LUNGE_MACE) { e.setDamage(0); e.setCancelled(true); Bukkit.getScheduler().runTask(plugin, () -> { if (!over && target != null) launch(); }); return; } }
        if (crystal() && e.getEntity().equals(target)) { crystalHit(e); return; }
        if (!e.getEntity().equals(target) || !e.getDamager().equals(player) || !active(player) || mode == Mode.LUNGE_MACE && clock < 5) { e.setCancelled(true); return; }
        float charge = player.getAttackCooldown(); double fall = player.getFallDistance();
        e.setDamage(0); target.setHealth(20); target.setNoDamageTicks(0);
        if (fighter()) { sparHit(e, charge); return; }
        switch (mode) {
            case STUN, SHIELD -> armed(e, player.getInventory().getItemInMainHand().getType(), charge, fall);
            case LUNGE_MACE -> {
                Material with = player.getInventory().getItemInMainHand().getType();
                if (guard) { if (with.name().endsWith("_AXE")) { guard(false); broke = clock; target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); say(Component.text("Shield down. Mace now!", NamedTextColor.YELLOW)); } else { e.setCancelled(true); target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); miss("Shielded: axe it first"); } return; }
                if (with != Material.MACE) { miss("Finish with the mace"); return; }
                if (player.isOnGround()) { miss("Get in the air: lunge up to it"); return; }
                player.setVelocity(player.getVelocity().setY(Math.max(player.getVelocity().getY(), 1.45))); player.setFallDistance(0); kill = clock; /* the smash bounces you up for the next one */
                point(1); streak++; bestStreak = Math.max(bestStreak, streak); showStreak(null); say(Component.text("Streak " + streak, NamedTextColor.GREEN));
                Bukkit.getScheduler().runTask(plugin, () -> { if (!over && target != null) { lunges(level + 1); guard(true); } });
            }
            case DTAP -> {
                e.setDamage(0);
                if (player.isOnGround() && popAt < 0) { e.setCancelled(true); sky(); return; } // a punch from the ground sends you up into the sky
                Material with = player.getInventory().getItemInMainHand().getType();
                if (popAt < 0) { if (with != Material.NETHERITE_SPEAR) { miss("Come down with the spear first"); return; }
                    popAt = clock; target.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, target.getLocation().add(0, 1, 0), 40, 0.4, 0.6, 0.4, 0.4); target.getWorld().playSound(target.getLocation(), Sound.ITEM_TOTEM_USE, 0.8f, 1.2f);
                    say(Component.text("Totem popped! Mace it before you land!", NamedTextColor.YELLOW)); return; }
                if (with != Material.MACE) { miss("Finish with the mace"); return; }
                if (player.isOnGround()) { miss("In the air!"); return; }
                int gap = clock - popAt; popAt = -1000; point(1); streak++; bestStreak = Math.max(bestStreak, streak); showStreak(null); Match.burst(target.getLocation());
                say(Component.text("D-TAP  " + gap * 50 + " ms · streak " + streak, NamedTextColor.GREEN));
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over) sky(); }, 6); // the bot stays put and sends you up again
            }
            case BACKSTAB -> {
                e.setCancelled(true);
                if (!airborne) { airborne = true; streak = 0; broke = clock; player.setVelocity(player.getVelocity().setY(1.25)); player.playSound(player, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 0.8f, 1.2f); return; }
                Vector facing = target.getLocation().getDirection().setY(0), toYou = player.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0);
                boolean behind = facing.lengthSquared() > 0 && toYou.lengthSquared() > 0 && facing.normalize().dot(toYou.normalize()) < -0.2;
                if (!behind) { target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); endStreak("Blocked"); return; }
                if (player.getInventory().getItemInMainHand().getType() != Material.MACE) { miss("Backstab with the mace"); return; }
                point(1); streak++; bestStreak = Math.max(bestStreak, streak); showStreak(null); broke = clock; player.setVelocity(player.getVelocity().setY(1.25)); player.setFallDistance(0);
                target.getWorld().playSound(target.getLocation(), Sound.ITEM_MACE_SMASH_GROUND, 1, 1); say(Component.text("BACKSTAB · streak " + streak, NamedTextColor.GREEN));
            }
            case LUNGE -> { if (player.getInventory().getItemInMainHand().getType() == Material.NETHERITE_SPEAR) { point(1); Bukkit.getScheduler().runTask(plugin, () -> { if (!over && target != null) away(); }); } else miss("Use the spear"); }
            case STUNWEB -> {
                boolean axe = player.getInventory().getItemInMainHand().getType().name().endsWith("_AXE");
                if (guard) { if (axe) { guard(false); broke = clock; target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); say(Component.text("Stunned! Web it now", NamedTextColor.YELLOW)); } else { e.setCancelled(true); target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); miss("Blocked: axe the shield first"); } }
            }
            case AXESWAP -> {
                boolean axe = player.getInventory().getItemInMainHand().getType().name().endsWith("_AXE");
                if (guard) { if (axe) { guard(false); broke = clock; swapNs = System.nanoTime(); target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); say(Component.text("Shield down! Swap to your sword", NamedTextColor.YELLOW)); }
                    else { e.setCancelled(true); target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); miss("Blocked: axe the shield first"); } }
                else if (axe) miss("Swap to your sword!");
                else if (clock - broke > swapWindow()) miss("Too slow: the shield's coming back");
                else { long ms = (System.nanoTime() - swapNs) / 1_000_000; point(1); broke = clock - swapWindow(); say(Component.text("Axe swap: sword hit " + ms + " ms after the axe", NamedTextColor.GREEN)); }
            }
            case FALLTIME -> { if (player.getInventory().getItemInMainHand().getType() != Material.MACE || fall < 1.5) { miss("Smash it with the mace on the way down"); return; }
                double up = player.getLocation().getY() - target.getLocation().getY();
                if (up <= 2.6) { point(1); say(Component.text(String.format(Locale.ROOT, "Perfect timing: hit at the last moment (%.1f blocks fallen)", fall), NamedTextColor.GREEN)); } else miss(String.format(Locale.ROOT, "Too early: you were still %.1f blocks up", up));
                dropAt = -1; Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over) drop(); }, 12); }
            case HEIGHTCTRL -> { if (player.getInventory().getItemInMainHand().getType() != Material.MACE || fall < 1.5) { miss("Smash it with the mace"); return; }
                if (fall >= bandLow && fall <= bandHigh) { point(1); say(Component.text(String.format(Locale.ROOT, "%.1f blocks: right in the range", fall), NamedTextColor.GREEN)); } else miss(String.format(Locale.ROOT, "%.1f blocks: aim for %d–%d", fall, bandLow, bandHigh));
                Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over) newBand(); }, 30); }
            case AXECRIT -> { if (!player.getInventory().getItemInMainHand().getType().name().endsWith("_AXE")) miss("Use the axe"); else if (e.isCritical() && charge > 0.84) point(1); else miss(e.isCritical() ? "Too early, let the axe charge" : "Not a crit: hit while falling, without sprinting"); }
            case DIVEBOMB -> {
                if (!flying || tries >= goalN()) return;
                if (player.isGliding()) { miss("Swap to your chestplate first: a mace can't smash while you glide"); return; }
                if (player.getInventory().getItemInMainHand().getType() != Material.MACE || player.isOnGround() || fall < 3) { miss("Smash it with the mace, diving"); return; }
                flying = false; tries++; int got = (int) Math.min(40, Math.round(fall)); score += got; Match.burst(target.getLocation());
                say(Component.text(String.format(Locale.ROOT, "Smash! +%d (%.1f blocks)", got, fall), NamedTextColor.GREEN).append(Component.text("  |  ✕ " + tries + "/" + goalN() + "  |  " + resetHint(), NamedTextColor.GRAY))); after();
            }
            case PEARLBOT -> {
                if (tries >= goalN()) return;
                if (player.getInventory().getItemInMainHand().getType() != Material.MACE || player.isOnGround()) { miss("Mace it while you're still in the air"); return; }
                tries++; int got = 10 + (int) Math.min(20, Math.round(fall)); score += got; Match.burst(target.getLocation()); flying = false;
                say(Component.text("Caught and smashed! +" + got, NamedTextColor.GREEN).append(Component.text("  |  ✕ " + tries + "/" + goalN() + "  |  " + resetHint(), NamedTextColor.GRAY))); after();
            }
            case HITREACH -> {
                if (tries >= goalN()) return; if (charge < 0.9f) { miss("Wait for a full charge"); return; }
                var b = target.getBoundingBox(); Location eye = player.getEyeLocation();
                double r = eye.toVector().distance(new Vector(Math.clamp(eye.getX(), b.getMinX(), b.getMaxX()), Math.clamp(eye.getY(), b.getMinY(), b.getMaxY()), Math.clamp(eye.getZ(), b.getMinZ(), b.getMaxZ())));
                tries++; reachSum += r; score = (int) Math.round(reachSum / tries * 100); player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1f + (float) Math.max(0, r - 2) * 0.6f);
                say(Component.text(String.format(Locale.ROOT, "Reach: %.2f", r), r >= 2.9 ? NamedTextColor.GREEN : r >= 2.5 ? NamedTextColor.YELLOW : NamedTextColor.RED).append(Component.text("  |  ✕ " + tries + "/" + goalN() + "  |  " + resetHint(), NamedTextColor.GRAY)));
                if (tries >= goalN()) Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over) finishDrill(); }, 10);
            }
            case CRITS -> { if (e.isCritical() && charge > 0.84) point(1); else miss(e.isCritical() ? "Too early, let the sword charge" : "Not a crit: hit while falling, without sprinting"); }
            case TRACK -> { if (charge > 0.84) point(1); else miss("Too early"); }
            case MACE -> { if (fall > 1.5 && player.getInventory().getItemInMainHand().getType() == Material.MACE) { point((int) Math.round(fall)); say(Component.text(String.format(Locale.ROOT, "%.1f blocks", fall), NamedTextColor.GREEN)); } else miss("Fall further before you hit"); }
            default -> {}
        }
    }
    /** Feedback on the action bar; the status line (score, time, reset) comes back once it has been read. */
    private int age, lastSay = -100;
    private void say(Component c) { player.sendActionBar(c); lastSay = age; }
    /** F (swap hands) resets, except in the totem drills where F is how you re-totem. */
    boolean usesF() { return mode == Mode.TOTEM || mode == Mode.TOTEMMGMT; }
    private String resetHint() { return usesF() ? "/leave to stop" : "Reset (F)"; }
    private void status() {
        if (age - lastSay < 30 || age % 5 != 0) return; Component c;
        if (waiting) c = Component.text(mode == Mode.RACE ? "Cross the start line to begin" : mode == Mode.ANCHOR ? "Place an anchor to begin" : mode == Mode.OBBYTRAP ? "Place obsidian to begin" : mode == Mode.CART ? "Place a rail to begin" : mode.aim() ? "Click the target to begin" : "Hit the bot to begin", NamedTextColor.YELLOW).append(Component.text("  |  " + resetHint(), NamedTextColor.GRAY));
        else if (clock < 0) return;
        else if (hitToStart()) c = Component.text(mode == Mode.RACE ? "Lunges: " + lunges + " | Swapped: " + swapped + " | " + String.format(Locale.ROOT, "%.2fs", clock / 20.0) : "Streak: " + streak, NamedTextColor.AQUA).append(Component.text("  |  " + resetHint(), NamedTextColor.GRAY));
        else if (goal() && (mode == Mode.DIVEBOMB || mode == Mode.BOOST || mode == Mode.PEARLBOT)) c = Component.text("Score: " + score, NamedTextColor.GREEN).append(Component.text("  |  ✕ " + tries + "/" + goalN() + "  |  " + resetHint(), NamedTextColor.GRAY));
        else if (goal()) c = Component.text(mode == Mode.HITREACH ? "Avg reach: " + (tries == 0 ? "-" : fmt(score)) : "Accuracy: " + (tries == 0 ? "-" : fmt(score)), NamedTextColor.GREEN).append(Component.text("  |  ✕ " + tries + "/" + goalN() + "  |  " + resetHint(), NamedTextColor.GRAY));
        else c = Component.text("Score: " + fmt(score), NamedTextColor.GREEN).append(Component.text("  ✕ " + misses, NamedTextColor.RED)).append(Component.text("  |  " + Math.max(0, (DRILL_TICKS - clock + 19) / 20) + "s  |  " + resetHint(), NamedTextColor.GRAY));
        player.sendActionBar(c);
    }
    /** Drills scored over 20 attempts (like Minemen) instead of a 30 second timer. */
    boolean goal() { return mode.tries() > 0; }
    private int goalN() { return mode.tries(); }
    private int tries; private double reachSum, jrSum;
    /** One jump reset attempt resolved: 1 = perfect, 0.75 = good, 0 = late/early/missed. */
    private void jr(double v, String label, NamedTextColor colour) {
        if (tries >= goalN()) return; tries++; jrSum += v; if (v > 0) point(v >= 1 ? 2 : 1); else misses++;
        say(Component.text("Jump Reset: ", NamedTextColor.GRAY).append(Component.text(label, colour)).append(Component.text("  |  ✕ " + tries + "/" + goalN() + "  |  " + resetHint(), NamedTextColor.GRAY)));
        if (tries >= goalN()) { score = (int) Math.round(jrSum / goalN() * 10000); Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over) finishDrill(); }, 10); }
    }
    /** Hit reach bot: steps in and out of your reach and strafes, so you have to space your hits. */
    private int inOut = 1, inOutFor;
    private void reachBot() {
        if (target == null || !target.isValid()) return; face(); if (target.getHealth() < 20) target.setHealth(20);
        Vector to = player.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0); double d = to.length(); if (d < 0.05 || !target.isOnGround()) return;
        if (--inOutFor <= 0) { inOut = -inOut; inOutFor = random.nextInt(14, 34 - level * 6); }
        double want = inOut > 0 ? 2.2 : 3.6 + level * 0.15, speed = new double[]{0.12, 0.17, 0.22}[level];
        Vector v = to.normalize().multiply(d > want ? speed : -speed * 0.8).add(new Vector(-to.getZ(), 0, to.getX()).multiply(strafe * speed * 0.6 * level));
        if (--strafeFor <= 0) { strafe = -strafe; strafeFor = random.nextInt(10, 30); }
        target.setVelocity(v.setY(target.getVelocity().getY()));
    }
    /* ---------- obby trap, stun web, insta cart ---------- */
    private int roundAt; private boolean trapped;
    private void roundDone(int pts, String what) {
        tries++; score += pts; point(0); player.playSound(player, Sound.UI_TOAST_IN, 0.7f, 1.4f);
        say(Component.text(what + " +" + pts, NamedTextColor.GREEN).append(Component.text("  |  ✕ " + tries + "/" + goalN() + "  |  " + resetHint(), NamedTextColor.GRAY)));
        if (tries >= goalN()) { Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over) finishDrill(); }, 15); return; }
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (over || target == null) return; clearAround(); target.teleport(arena.at(random.nextDouble(-7, 7) + 0.5, 1, random.nextDouble(-1, 9) + 0.5, 180)); refill(); trapped = false; roundAt = clock; }, 12);
    }
    /** Takes away the obsidian, lava, webs and rails placed in the last round. */
    private void clearAround() { for (int x = -12; x <= 12; x++) for (int y = 0; y <= 4; y++) for (int z = -10; z <= 14; z++) { var b = arena.world().getBlockAt(arena.x + x, ArenaWorld.FLOOR + y, arena.z + z);
        if (arena.wasPlaced(b) || b.getType() == Material.LAVA) { Material t = b.getType(); if (t == Material.OBSIDIAN || t == Material.LAVA || t == Material.COBWEB || t == Material.RAIL || t == Material.POWERED_RAIL || t == Material.ACTIVATOR_RAIL || t == Material.DETECTOR_RAIL) b.setType(Material.AIR, false); } }
        for (Entity e : arena.world().getNearbyEntities(arena.at(0.5, 2, 2.5, 0), 14, 6, 14)) if (e instanceof Minecart || e instanceof AbstractArrow) e.remove(); }
    private void refill() { var inv = player.getInventory();
        if (mode == Mode.OBBYTRAP) inv.setItem(2, new ItemStack(Material.LAVA_BUCKET));
        if (mode == Mode.CART) for (int i = 1; i <= 4; i++) inv.setItem(i, new ItemStack(Material.TNT_MINECART)); }
    /** Obby trap: is the bot shut in on all four sides (both blocks high) and on top? */
    private boolean shutIn() { if (target == null) return false; Location f = target.getLocation().getBlock().getLocation(); if (!solid(f.clone().add(0, 2, 0))) return false;
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) if (!solid(f.clone().add(d[0], 0, d[1])) || !solid(f.clone().add(d[0], 1, d[1]))) return false; return true; }
    /** Stun web bot: walks at you behind its shield; once stunned it scrambles sideways and back, so you have to web a moving target. */
    private void stunWebMove() {
        if (target == null || !target.isValid() || !target.isOnGround() || webbed()) return;
        Vector to = player.getLocation().toVector().subtract(target.getLocation().toVector()).setY(0); double d = to.length(); if (d < 0.05) return; to.normalize();
        if (--strafeFor <= 0) { strafe = -strafe; strafeFor = random.nextInt(6, 18 - level * 3); }
        Vector side = new Vector(-to.getZ(), 0, to.getX()).multiply(strafe);
        Vector v = guard ? to.clone().multiply(d > 2.6 ? 0.14 : 0).add(side.clone().multiply(0.05)) // shield up: walk in
                         : side.clone().multiply(new double[]{0.16, 0.22, 0.28}[level]).add(to.clone().multiply(d < 4 ? -0.12 : 0.04)); // stunned: scramble
        target.setVelocity(v.setY(target.getVelocity().getY()));
    }
    /** A bucket you emptied (obby trap: the lava). */
    void poured(org.bukkit.block.Block b) {
        if (mode != Mode.OBBYTRAP || !active(player) || target == null || waiting) return;
        if (!trapped) { miss("Trap it in obsidian first"); return; }
        if (b.getLocation().add(0.5, 0, 0.5).distance(target.getLocation()) > 2.6) { miss("Pour the lava into the trap"); return; }
        int t = clock - roundAt; roundDone(Math.max(5, 133 - t), "Trapped in " + t + "t");
    }
    /** Insta cart: a TNT minecart went off. */
    void cartBoom(Location at) {
        if (mode != Mode.CART || !active(player) || target == null || waiting || tries >= goalN()) return;
        if (at.distance(target.getLocation()) > 4.5) { miss("Too far from the bot"); return; }
        int t = clock - roundAt; roundDone(Math.max(5, 94 - t), "Insta cart in " + t + "t");
    }
    /* ---------- aim room ---------- */
    private BlockDisplay dot; private Vector dotAt, dotVel = new Vector(); private int turnIn; private double phase; private int onTarget, aimTicks;
    private static final double DOT = 0.55; // target cube size
    private boolean clicking() { return mode == Mode.STATICCLICK || mode == Mode.DYNAMICCLICK; }
    private boolean tracking() { return mode == Mode.REACTIVE || mode == Mode.SMOOTH || mode == Mode.STRAFES || mode == Mode.BOUNCE; }
    /** Where targets live: in front of you, inside the pink room. */
    private Vector aimSpot() { Location c = start(); double yaw = Math.toRadians(random.nextDouble(-38, 38) * (0.6 + level * 0.25)), pitch = Math.toRadians(random.nextDouble(-14, 22)), d = random.nextDouble(5, 8);
        return c.toVector().add(new Vector(0, 1.62, 0)).add(new Vector(-Math.sin(yaw) * Math.cos(pitch) * d, Math.sin(pitch) * d, Math.cos(yaw) * Math.cos(pitch) * d)); }
    private void spawnDot() {
        if (dot != null) dot.remove(); dotAt = aimSpot();
        dot = arena.world().spawn(dotAt.toLocation(arena.world()).add(-DOT / 2, -DOT / 2, -DOT / 2), BlockDisplay.class, d -> { d.setPersistent(false); d.setBlock(Material.YELLOW_CONCRETE.createBlockData()); d.setGlowing(true); d.setGlowColorOverride(Color.YELLOW); d.setTeleportDuration(2); var t = d.getTransformation(); t.getScale().set((float) DOT, (float) DOT, (float) DOT); d.setTransformation(t); });
        props.add(dot); double sp = new double[]{0.04, 0.07, 0.11}[level]; dotVel = new Vector(random.nextGaussian(), random.nextGaussian() * 0.5, random.nextGaussian()).normalize().multiply(mode == Mode.STATICCLICK ? 0 : sp);
    }
    /** How far your crosshair ray passes from the target's centre (blocks), or -1 if it misses the target. */
    private double aimOff(Vector centre, double half) {
        Location eye = player.getEyeLocation(); Vector o = eye.toVector(), dir = eye.getDirection(); Vector to = centre.clone().subtract(o); double along = to.dot(dir); if (along < 0) return -1;
        Vector closest = o.clone().add(dir.clone().multiply(along)); double off = closest.distance(centre); return off <= half * 1.25 ? off : -1;
    }
    private Vector bodyCentre() { return target.getLocation().toVector().add(new Vector(0, 0.95, 0)); }
    /** A click in the aim room. */
    private void aimClick() {
        if (clicking()) { if (dot == null) return; double off = aimOff(dotAt, DOT / 2);
            if (off < 0) { if (!waiting) { misses++; say(Component.text("Missed", NamedTextColor.RED)); } return; }
            if (waiting) begin(); int pts = (int) Math.round(500 + 500 * Math.max(0, 1 - off / (DOT / 2))); score += pts; player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 1f + (float) (1 - off / (DOT / 2)) * 0.6f); spawnDot(); return; }
        if (waiting && tracking()) { boolean on = mode == Mode.STRAFES || mode == Mode.BOUNCE ? target != null && aimOff(bodyCentre(), 0.6) >= 0 : dot != null && aimOff(dotAt, DOT / 2 + 0.15) >= 0; if (on) begin(); }
    }
    private void aimTick() {
        if (clicking()) { if (mode == Mode.DYNAMICCLICK && dot != null && !waiting) moveDot(false); return; }
        if (mode == Mode.REACTIVE || mode == Mode.SMOOTH) { if (!waiting) moveDot(true); }
        if (mode == Mode.STRAFES && target != null && !waiting) { if (--turnIn <= 0) { strafe = -strafe; turnIn = random.nextInt(6, 22 - level * 4); } phase += strafe * new double[]{0.07, 0.1, 0.13}[level];
            Location c = start(); target.teleport(arena.at(0.5 + Math.sin(phase) * 2.6, 1, c.getZ() - arena.z + 2.6 + Math.cos(phase) * 0.4, 0)); face(); }
        if (mode == Mode.BOUNCE && target != null && !waiting) { phase += new double[]{0.05, 0.075, 0.1}[level]; double a = phase, h = Math.abs(Math.sin(a * 1.7)) * 4.5; Location c = start();
            target.teleport(arena.at(0.5 + Math.sin(a) * 2.2, 1 + h, c.getZ() - arena.z + Math.cos(a) * 2.2, 0)); face(); }
        if (!waiting && clock >= 0) { aimTicks++; boolean on = mode == Mode.STRAFES || mode == Mode.BOUNCE ? target != null && aimOff(bodyCentre(), 0.55) >= 0 : dot != null && aimOff(dotAt, DOT / 2 + 0.1) >= 0;
            if (on) { onTarget++; score = onTarget * 5; if (dot != null) dot.setGlowColorOverride(Color.LIME); } else if (dot != null) dot.setGlowColorOverride(Color.RED); }
    }
    /** Moves the target; reactive targets turn sharply now and then, smooth ones curve. */
    private void moveDot(boolean track) {
        double sp = new double[]{0.05, 0.08, 0.12}[level];
        if (mode == Mode.REACTIVE && --turnIn <= 0) { turnIn = random.nextInt(8, 28 - level * 5); dotVel = new Vector(random.nextGaussian(), random.nextGaussian() * 0.6, random.nextGaussian()).normalize().multiply(sp); }
        if (mode == Mode.SMOOTH) { phase += 0.03 + level * 0.012; dotVel = new Vector(Math.cos(phase) * sp, Math.sin(phase * 1.6) * sp * 0.6, Math.sin(phase * 0.7) * sp * 0.5); }
        Vector next = dotAt.clone().add(dotVel); Location c = start(); double dx = next.getX() - c.getX(), dz = next.getZ() - c.getZ(), dy = next.getY() - c.getY();
        if (Math.abs(dx) > 6 || dz < 3.5 || dz > 9 || dy < 0.4 || dy > 6.5) { dotVel.multiply(-1); next = dotAt.clone().add(dotVel); }
        dotAt = next; dot.teleport(dotAt.toLocation(arena.world()).add(-DOT / 2, -DOT / 2, -DOT / 2));
    }
    /** The pink aim room. */
    private void aimRoom() {
        int cz = -3; // room centre, you stand at its back
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) for (int y = 0; y <= 10; y++) { boolean wall = Math.abs(x) == 9 || Math.abs(z) == 9 || y == 0 || y == 10;
            put(x, y, cz + z, wall ? (((x + z + y) & 7) == 0 ? "MAGENTA_TERRACOTTA" : "PINK_TERRACOTTA") : "AIR"); }
        for (int y = 1; y <= 9; y += 4) for (int x = -8; x <= 8; x += 8) put(x, y + 1, cz + 9, "SHROOMLIGHT");
    }
    /* ---------- elytra divebomb, elytra boost, pearl catch bot ---------- */
    private int tryAt; private boolean flying; private Location takeoff;
    /** Divebomb: the bot stands somewhere on the floor; you start up in the sky. */
    private void newDive() {
        if (target != null) { double a = random.nextDouble(Math.PI * 2), r = level == 0 ? 0 : random.nextDouble(3, 12); target.teleport(arena.at(0.5 + Math.cos(a) * r, 1, 0.5 + Math.sin(a) * r, 0)); }
        var inv = player.getInventory(); for (int i = 0; i < 36; i++) { ItemStack it = inv.getItem(i); if (it != null && (it.getType() == Material.ELYTRA || it.getType() == Material.NETHERITE_CHESTPLATE)) inv.setItem(i, null); }
        inv.setChestplate(Kits.item("elytra:U3")); inv.setItem(2, Kits.item("netherite_chestplate:P4,U3")); // elytra back on, chestplate back in the hotbar for the swap
        player.teleport(diveStart()); player.setVelocity(new Vector()); player.setFallDistance(0); flying = true; tryAt = clock;
    }
    private void divebomb() {
        face(); if (!flying) return;
        if (player.isOnGround() && clock - tryAt > 10) { flying = false; tries++; misses++; say(Component.text("Landed: smash the bot on the way down  |  ✕ " + tries + "/" + goalN(), NamedTextColor.RED)); after(); }
    }
    private void after() { if (tries >= goalN()) Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over) finishDrill(); }, 10); else Bukkit.getScheduler().runTaskLater(plugin, () -> { if (over) return; if (mode == Mode.DIVEBOMB) newDive(); else if (mode == Mode.PEARLBOT) newPillar(); else { player.teleport(start()); player.setVelocity(new Vector()); } }, 12); }
    /** Boost: you take off near the start line; where you land is the score. */
    private void boost() {
        Location l = player.getLocation();
        if (!flying && !player.isOnGround() && l.getY() > arena.at(0, 1.6, 0, 0).getY()) { flying = true; takeoff = l.clone(); tryAt = clock; return; }
        if (flying && player.isOnGround() && clock - tryAt > 6) {
            flying = false; double line = Math.hypot(takeoff.getX() - start().getX(), takeoff.getZ() - start().getZ()), far = Math.hypot(l.getX() - takeoff.getX(), l.getZ() - takeoff.getZ());
            if (line > new double[]{8, 6, 3}[level]) { miss("Take off from the start line"); player.teleport(start()); return; }
            if (far < 4) return; // just a hop
            tries++; int got = (int) Math.round(far); score += got; player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1f + Math.min(1f, got / 60f));
            say(Component.text("Launch: +" + got, NamedTextColor.GREEN).append(Component.text("  |  ✕ " + tries + "/" + goalN() + "  |  total " + score + "  |  " + resetHint(), NamedTextColor.GRAY))); after();
        }
    }
    /** Pearl catch bot: a fresh pillar for the bot, so far away and in front of you. */
    private void newPillar() {
        player.teleport(start()); player.setVelocity(new Vector()); player.setFallDistance(0); player.setCooldown(Material.ENDER_PEARL, 0); player.setCooldown(Material.WIND_CHARGE, 0);
        player.getInventory().setItem(1, Kits.item(Material.ENDER_PEARL, 16)); flying = false;
        double d = new double[]{14, 18, 24}[level], spread = new double[]{0, 0.5, 0.9}[level], a = random.nextDouble(-spread, spread);
        int bx = (int) Math.round(Math.sin(a) * d), bz = (int) Math.round(-14 + Math.cos(a) * d);
        if (botPillar != null) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 1; y <= PILLAR; y++) put(botPillar[0] + x, y, botPillar[1] + z, "AIR");
        botPillar = new int[]{bx, bz}; for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 1; y <= PILLAR; y++) put(bx + x, y, bz + z, y == PILLAR ? (x == 0 && z == 0 ? "SEA_LANTERN" : "DARK_PRISMARINE") : "PRISMARINE_BRICKS");
        if (target != null) target.teleport(arena.at(bx + 0.5, PILLAR + 1, bz + 0.5, 180)); tryAt = clock;
    }
    private int[] botPillar;
    private void pearlBot() {
        face(); Location l = player.getLocation();
        if (!player.isOnGround()) flying = true;
        if (l.getY() < arena.at(0, PILLAR - 1.5, 0, 0).getY() && player.isOnGround()) { tries++; misses++; say(Component.text("Fell: catch across and mace it before you land  |  ✕ " + tries + "/" + goalN(), NamedTextColor.RED)); after(); flying = false; return; }
        if (flying && player.isOnGround() && clock - tryAt > 20 && botPillar != null && Math.hypot(l.getX() - arena.x - botPillar[0] - 0.5, l.getZ() - arena.z - botPillar[1] - 0.5) < 2.5) { flying = false; tries++; misses++; say(Component.text("Landed on its pillar: mace it in the air  |  ✕ " + tries + "/" + goalN(), NamedTextColor.RED)); after(); }
    }
    /** What each difficulty changes, for the difficulty picker. */
    static String levelInfo(Mode m, int lv) {
        return switch (m) {
            case LUNGE_MACE -> new String[]{"The bot hovers one lunge away.", "Two lunges away.", "Three lunges away."}[lv];
            case STUN -> new String[]{"5 s to mace after the axe.", "2.5 s to mace after the axe.", "0.5 s: a real stun slam."}[lv];
            case JUMPRESET -> new String[]{"Within 250 ms of the hit counts.", "Within 180 ms.", "Within 120 ms."}[lv];
            case STATICCLICK -> new String[]{"Targets close to your crosshair.", "Spread wider.", "Anywhere in front of you."}[lv];
            case DYNAMICCLICK, REACTIVE, SMOOTH -> new String[]{"Slow targets.", "Faster.", "Fast."}[lv];
            case STRAFES -> new String[]{"Slow strafes, long turns.", "Faster, quicker turns.", "Very fast with sudden turns."}[lv];
            case BOUNCE -> new String[]{"Slow bounces.", "Faster.", "Fast, right over your head."}[lv];
            case DIVEBOMB -> new String[]{"The bot stands still in the middle.", "It stands somewhere new each dive.", "Somewhere new, and you start further away."}[lv];
            case BOOST -> new String[]{"Any landing counts.", "Land on your feet in the field.", "Only launches from right on the line count."}[lv];
            case PEARLBOT -> new String[]{"The bot's pillar is 14 blocks away.", "18 blocks away, off to the side.", "24 blocks away, anywhere in front."}[lv];
            case HITREACH -> new String[]{"The bot moves slowly in and out.", "Faster, it strafes a little.", "Fast in and out, strafing."}[lv];
            case AIM -> new String[]{"Big target, close to your crosshair.", "Smaller, spread wider.", "Tiny, anywhere in front of you."}[lv];
            case TRACK -> new String[]{"Slow strafes.", "Faster strafes, quicker turns.", "Fast, jittery strafes."}[lv];
            case CRYSTALTIME -> new String[]{"500-800 ms window.", "500-650 ms window.", "500-550 ms: frame perfect."}[lv];
            case CRYSTALPOP -> new String[]{"The bot stands still.", "It hops every 3 s.", "It hops every 1.5 s."}[lv];
            case TOTEM, TOTEMMGMT -> new String[]{"Totems in your hotbar.", "Anywhere in your inventory, some junk.", "Anywhere, lots of junk."}[lv];
            case AXESWAP -> new String[]{"1 s to swap and hit.", "0.7 s.", "0.5 s."}[lv];
            case DTAP -> new String[]{"2 s to mace after the pop.", "1 s.", "0.5 s, like Minemen."}[lv];
            case ANCHOR -> new String[]{"Any anchor next to the bot counts.", "Same, the bot is further from your spawn.", "Only safe anchors count: glowstone between you and it."}[lv];
            case OBBYTRAP -> new String[]{"The bot steps out slowly.", "Faster.", "It steps out quickly."}[lv];
            case STUNWEB -> new String[]{"2 s to web it after the stun.", "1.4 s.", "0.9 s."}[lv];
            case CART -> new String[]{"Blow it within 4.5 blocks of the bot.", "Same, the bot moves further each round.", "Same, be quick."}[lv];
            case HITCRYSTAL -> new String[]{"1.5 s to crystal it after the sword hit.", "1 s.", "0.7 s."}[lv];
            case WTAP, STAP, STRAFE, BLOCKHIT, COMBO, HITSELECT, SMPCRIT, KBCONTROL, RODCOMBO, WEBTRAP -> new String[]{"The bot is slow and swings rarely.", "Faster bot, quicker swings.", "Fast bot, short warnings."}[lv];
            default -> new String[]{"More time to react.", "Less time.", "Very little time."}[lv];
        };
    }
    private void point(int n) { score += n; player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, 1.6f); }
    private void miss(String why) { misses++; say(Component.text(why, NamedTextColor.RED)); }
    private void armed(EntityDamageByEntityEvent e, Material with, float charge, double fall) {
        boolean axe = with.name().endsWith("_AXE"); if (guard) e.setCancelled(true); // a blocked hit does no knockback and leaves them open to the next one
        if (guard && axe) { guard(false); broke = clock; flip = 30; target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BREAK, 1, 1); if (mode == Mode.SHIELD) point(1); else say(Component.text("Shield down. Mace now!", NamedTextColor.YELLOW)); return; }
        if (guard) { target.getWorld().playSound(target.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1, 1); miss(mode == Mode.STUN ? "Blocked. Axe first, then mace" : "Shield is up: use the axe"); return; }
        if (mode == Mode.SHIELD) { if (axe) miss("Shield is down: use the sword"); else if (charge > 0.84) point(1); else miss("Too early"); return; }
        if (with != Material.MACE) return; int gap = clock - broke;
        if (fall <= 1.5) miss("Fall further before you hit"); else if (gap > new int[]{20, 10, 5}[level]) miss("Too slow: " + gap * 50 + " ms after the axe");
        else { point(1); broke = clock - 25; say(Component.text(String.format(Locale.ROOT, "STUN SLAM  %d ms, %.1f blocks", gap * 50, fall), NamedTextColor.GREEN)); }
    }
    @Override public boolean owns(Entity e) { return e.equals(target); }
    /** Wind charges are free to use here. */
    @Override public void launched(Projectile p) { int slot = mode == Mode.MACE || mode == Mode.HEIGHTCTRL ? 1 : mode == Mode.STUN || mode == Mode.PEARLBOT ? 2 : mode == Mode.WINDMOVE || mode == Mode.BOOST ? 0 : -1; if (slot >= 0 && p instanceof WindCharge) Bukkit.getScheduler().runTask(plugin, () -> { if (!over) player.getInventory().setItem(slot, Kits.item(Material.WIND_CHARGE, 64)); }); }

    private void finishDrill() {
        int best = plugin.profiles.drill(player.getUniqueId(), player.getName(), mode.name() + ":" + level, score);
        var b = plugin.profiles.of(player.getUniqueId(), player.getName()).drills.get(mode.name() + ":" + level);
        if (bestStreak > 0) player.sendMessage(Ui.line("Best streak: " + bestStreak, NamedTextColor.AQUA));
        player.sendMessage(Ui.line(mode.title + " (" + LEVELS[level] + ")", NamedTextColor.GOLD).append(Component.text("  Score " + fmt(score) + (totemTotal > 0 && score > 0 ? String.format(Locale.ROOT, ", average %.2fs", totemTotal / score) : misses > 0 ? ", " + misses + " missed" : ""), NamedTextColor.WHITE))
            .append(Component.text("  Today " + fmt(b.day) + ", all-time " + fmt(b.all), NamedTextColor.GRAY)));
        if (best > 0) { Ui.title(player, Component.text(best == 2 ? "NEW BEST" : "BEST TODAY", NamedTextColor.GOLD), Component.text(fmt(score), NamedTextColor.WHITE), 2, 35, 8); player.sendMessage(Component.text("★ Goal reached! " + (best == 2 ? "New personal best!" : "New daily best!"), NamedTextColor.YELLOW)); player.playSound(player, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.4f); }
        else Ui.title(player, Component.text(fmt(score), NamedTextColor.WHITE), Component.text("Score  ·  best today " + fmt(b.day), NamedTextColor.GRAY), 2, 30, 8);
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (!over) restart(); }, 40); // stay and go again, like Minemen (Exit or /leave to stop)
    }
    /** Back to the start of this drill: same room, new run. */
    private void restart() {
        if (over) return; if (streak > 0) endStreak("Reset");
        score = 0; misses = 0; totemTotal = 0; unsafe = 0; lastSword = -1000; onTarget = 0; aimTicks = 0; phase = 0; dot = null; bestStreak = 0; streak = 0; combo = 0; bestCombo = 0; popped = 0; want = -1; totemWait = 20; ring = null; ringMark = null; dropAt = -1; popAt = -1000; airborne = false; inAir = false; lunges = 0; swapped = 0; finished = false; lastBoom = -1000; jumpWait = false; kbAt = -1; trapped = false; roundAt = 0;
        nextSwing = 40; warned = -1; botHit = -1000; blockAt = -1000; kill = -1000; lastLunge = -1000; lastSwap = -1000; swingAt = -1000; rodAt = -1000; nextStep = 0; flip = 40; broke = -100; lastSword = -1000; tryAt = 0; turnIn = 0; inOutFor = 0; strafeFor = 0; idle = 0; wOff = true; sTap = true; // the clock restarts at 0, so do its timers tries = 0; reachSum = 0; jrSum = 0; flying = false; takeoff = null;
        cleanup(); setup();
    }
    @Override public boolean damage(Player victim, EntityDamageEvent e, Entity attacker) { return fighter() && attacker != null && attacker.equals(target); } // only the sparring bot can hit you
    @Override public void died(Player p) { player.setHealth(20); }
    @Override public void left(Player p) { close(); }
    @Override public void abort() { over = true; if (target != null) target.remove(); cleanup(); player.hideBossBar(bar); }
    private void close() { if (over) return; over = true; if (target != null) target.remove(); if (streak > 0) endStreak("Left"); cleanup(); player.hideBossBar(bar); plugin.toLobby(player); plugin.ended(this); arena.release(); }
}
