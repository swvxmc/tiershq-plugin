package za.tiernation.pvp;

import java.io.File;
import java.io.IOException;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.block.ShulkerBox;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;

/**
 * Every gamemode on the TierNation tier list. The layouts copy the official testing kits (kits/kits.js and its pictures,
 * December 2026). Modes marked draft have no official kit yet. Staff can change any kit in game with /tnkit.
 */
public final class Kits {
    /** terrain: explosions and tools may break the arena itself. natural: health comes back from food. sub: a sub tier. */
    public record Mode(String name, Material icon, boolean terrain, boolean natural, boolean sub, boolean draft, String layout) {}
    static final NamespacedKey HEAD = new NamespacedKey("tiernation", "golden_head");
    public static final Map<String, Mode> MODES = new LinkedHashMap<>();
    private static void mode(String name, Material icon, String flags, String layout) { MODES.put(name, new Mode(name, icon, flags.contains("t"), !flags.contains("u"), flags.contains("s"), flags.contains("d"), layout)); }

    /*
     * Layout: helmet chestplate leggings boots | off hand | 3 rows of 9 | hotbar.
     * item*count, item:enchantments (letter + level), - is an empty slot, item x7 repeats a slot.
     */
    private static final String
        NETH = "netherite_helmet:P4,U3,M1,R3,Q1 netherite_chestplate:P4,U3,M1 netherite_leggings:B4,U3,M1,W3 netherite_boots:P4,U3,M1,F4,D3",
        CART_SWORD = "netherite_sword:S5,E3,U3,M1,A2,K1", CART_BOW = "bow:O5,L1,U3,I1", CART_PICK = "netherite_pickaxe:Y5,U3,M1",
        XBOW_ROWS = "arrow*64 ender_pearl*16 tnt_minecart x4 experience_bottle*64 speed2 strength2 / @cart ender_pearl*16 tnt_minecart x3 firework_rocket*64 fire speed2 strength2 / @cart ender_pearl*16 golden_apple*64 tnt_minecart x2 elytra fire speed2 strength2",
        MACE_ARMOR = "netherite_helmet:P4 netherite_chestplate:P4 netherite_leggings:P4 netherite_boots:P4,F4";
    static {
        mode("Sword", Material.DIAMOND_SWORD, "", "diamond_helmet:P3,U3 diamond_chestplate:P3,U3 diamond_leggings:P3,U3 diamond_boots:P3,U3 | - | - x9 / - x9 / - x9 | diamond_sword:U3,E3 - x8");
        mode("Axe", Material.DIAMOND_AXE, "", "diamond_helmet diamond_chestplate diamond_leggings diamond_boots | shield | - x9 / - x9 / - x9 | diamond_sword diamond_axe bow crossbow - x4 arrow*6");
        mode("Mace", Material.MACE, "", MACE_ARMOR + " | totem_of_undying | wind_charge*64 strength2 x7 @potions / ender_pearl*16 speed2 x7 golden_apple*64 / ender_pearl*16 strength2 x4 speed2 x3 totem_of_undying | netherite_sword:S5,U3 netherite_axe:S5,U3 ender_pearl*16 golden_apple*64 wind_charge*64 elytra mace:N5,U3,Z1 mace:H4,U3 shield:U3");
        mode("Spear Mace", Material.NETHERITE_SPEAR, "", "netherite_helmet:P4,R3,Q1 netherite_chestplate:P4 netherite_leggings:P4,W3 netherite_boots:P4,F4,D3,V3 | shield:U3 | wind_charge*64 x2 strength2 speed2 strength2 speed2 strength2 speed2 strength2 / ender_pearl*16 cooked_beef*64 speed2 x2 strength2 speed2 strength2 speed2 strength2 / ender_pearl*16 totem_of_undying speed2 x2 strength2 speed2 strength2 speed2 strength2 | netherite_sword:S5,E3,U3,M1 netherite_axe:S5,Y5,U3,M1 ender_pearl*16 golden_apple*64 totem_of_undying wind_charge*64 mace:N5,Z1,U3 netherite_spear:S5,J3,U3,M1 strength2");
        mode("Rocket Mace", Material.FIREWORK_ROCKET, "d", MACE_ARMOR + " | totem_of_undying | firework_rocket*64 strength2 x7 golden_apple*64 / firework_rocket*64 speed2 x7 ender_pearl*16 / wind_charge*64 strength2 x4 speed2 x3 totem_of_undying | netherite_sword:S5,U3 netherite_axe:S5,U3 ender_pearl*16 golden_apple*64 firework_rocket*64 elytra:U3 mace:N5,U3,Z1 mace:H4,U3 shield:U3");
        mode("SMP", Material.SHIELD, "", "netherite_helmet:P4,U3,M1 netherite_chestplate:P4,U3,M1 netherite_leggings:P4,U3,M1,W3 netherite_boots:P4,U3,M1,F4 | shield:U3,M1 | strength2 x9 / speed2 x9 / experience_bottle*64 golden_apple*64 ender_pearl*16 strength2 x2 speed2 x2 fire x2 | netherite_sword:S5,A2,E3 golden_apple*64 ender_pearl*16 netherite_axe:S5 netherite_sword:S5,A2,E3,K1 strength2 speed2 fire totem_of_undying");
        mode("Diamond SMP", Material.DIAMOND_CHESTPLATE, "", "diamond_helmet:P4,U3,M1 diamond_chestplate:P4,U3,M1 diamond_leggings:P4,U3,M1,W3 diamond_boots:P4,U3,M1,F4,D3 | shield:U3,M1 | netherite_pickaxe:T1,Y5,U3,M1 oak_log*64 water_bucket x4 strength2 x3 / strength2 x7 speed1long fire / experience_bottle*64 chorus_fruit*3 strength2 golden_apple*64 strength2 x3 speed1long fire | diamond_sword:S5,A2,U3 diamond_axe:S5,U3 ender_pearl*12 golden_apple*64 cobweb*48 totem_of_undying strength2 speed1long fire");
        mode("Money SMP", Material.GOLD_INGOT, "d", "netherite_helmet:P4,U3,M1 netherite_chestplate:P4,U3,M1 netherite_leggings:P4,U3,M1,W3 netherite_boots:P4,U3,M1,F4,D3 | shield:U3,M1 | strength2 x7 totem_of_undying x2 / speed2 x7 cobweb*64 water_bucket / experience_bottle*64 golden_apple*64 ender_pearl*16 x2 oak_log*64 strength2 speed2 fire x2 | netherite_sword:S5,A2,E3,U3,M1 netherite_axe:S5,Y5,U3,M1 ender_pearl*16 golden_apple*64 cobweb*64 water_bucket strength2 speed2 totem_of_undying");
        mode("Cart", Material.TNT_MINECART, "t", NETH + " | totem_of_undying | arrow*64 ender_pearl*16 tnt_minecart x4 experience_bottle*64 speed2 strength2 / @cart ender_pearl*16 tnt_minecart x4 fire speed2 strength2 / @cart ender_pearl*16 " + CART_PICK + " tnt_minecart x2 golden_apple*64 fire speed2 strength2 | " + CART_SWORD + " tnt_minecart " + CART_BOW + " golden_apple*64 cobweb*64 rail*64 ender_pearl*16 oak_log*64 netherite_axe:S5,Y5,U3,M1");
        mode("Xbow", Material.CROSSBOW, "t", NETH + " | totem_of_undying | " + XBOW_ROWS + " | " + CART_SWORD + " ender_pearl*16 crossbow:C3,U3,M1 golden_apple*64 rail*64 tnt_minecart " + CART_PICK + " cobweb*64 " + CART_BOW);
        mode("NethPot", Material.NETHERITE_HELMET, "", "netherite_helmet:P4,U3 netherite_chestplate:P4,U3 netherite_leggings:P4,U3 netherite_boots:P4,U3,F4 | golden_apple*64 | heal2 x5 strength2 x4 / heal2 x5 speed2 x4 / heal2 x7 experience_bottle*64 totem_of_undying | netherite_sword:S5,U3 heal2 x5 strength2 speed2 totem_of_undying");
        mode("Diamond Pot", Material.DIAMOND_HELMET, "", "diamond_helmet:P4,U3 diamond_chestplate:P4,U3 diamond_leggings:P4,U3 diamond_boots:P4,U3 | heal2 | heal2 x6 speed2 strength2 regen / heal2 x6 speed2 strength2 regen / heal2 x6 speed2 strength2 regen | diamond_sword:S5 heal2 x7 cooked_beef*5");
        mode("Crystal", Material.END_CRYSTAL, "t", NETH + " | totem_of_undying | ender_pearl*16 experience_bottle*64 elytra shield:U3,M1 totem_of_undying x4 slowfall_arrow*64 / ender_pearl*16 experience_bottle*64 firework_rocket*24 " + CART_PICK + " totem_of_undying x4 end_crystal*64 / ender_pearl*16 experience_bottle*64 x2 netherite_axe:S5,Y5,U3,M1 totem_of_undying x4 obsidian*64 | netherite_sword:S5,U3,M1,E3,K1 ender_pearl*16 golden_apple*64 crossbow:C3,G4,U3,M1 obsidian*64 end_crystal*64 totem_of_undying respawn_anchor*64 glowstone*64");
        mode("UHC", Material.GOLDEN_APPLE, "u", "diamond_helmet:P3 diamond_chestplate:P2 diamond_leggings:P3 diamond_boots:P3 | shield | - x3 water_bucket x3 - x2 arrow*10 / - x4 lava_bucket - x3 bow:O1 / - x4 diamond_pickaxe:Y3 - x3 oak_planks*64 | diamond_sword:S4 diamond_axe:S1,Y3 cobweb*8 @head*2 golden_apple*8 water_bucket lava_bucket crossbow:G1 oak_planks*64");
        mode("OGV", Material.BOW, "", "diamond_helmet:P4,U3,R3,Q1 diamond_chestplate:P4,U3 diamond_leggings:P4,U3 diamond_boots:P4,U3,F4,D3 | golden_apple*64 | diamond_helmet:P4,U3,R3,Q1 diamond_chestplate:P4,U3 diamond_leggings:P4,U3 diamond_boots:P4,U3,F4,D3 diamond_pickaxe:Y5,U3,T1 arrow golden_apple*64 fire x2 / ender_pearl*16 x2 strength2 x7 / ender_pearl*16 x2 speed2 x7 | diamond_sword:S5,U3,A2,E3 bow:O5,L1,X2,I1 strength2 speed2 ender_pearl*16 strength2 speed2 strength2 speed2");
        mode("Diamond Vanilla", Material.DIAMOND_LEGGINGS, "t", "diamond_helmet:P4,U3,M1,R3,Q1 diamond_chestplate:P4,U3,M1 diamond_leggings:B4,U3,M1 diamond_boots:P4,U3,M1,F4,D3 | totem_of_undying | ender_pearl*16 x2 experience_bottle*64 totem_of_undying x4 strength2 speed2 / ender_pearl*16 x2 experience_bottle*64 totem_of_undying x3 speed2 strength2 speed2 / end_crystal*64 obsidian*64 experience_bottle*64 totem_of_undying x3 strength2 x2 speed2 | end_crystal*64 obsidian*64 speed2 diamond_sword:S5,E3,U3,M1 ender_pearl*16 diamond_pickaxe:Y5,U3,M1 strength2 totem_of_undying golden_apple*64");
        mode("Speed", Material.SUGAR, "s", "diamond_helmet:P3 diamond_chestplate:P3 iron_leggings:P3 diamond_boots:P3 | - | - x9 / - x9 / - x9 | diamond_sword - x8");
        mode("Creeper", Material.CREEPER_SPAWN_EGG, "ts", "chainmail_helmet:P3 chainmail_chestplate:P3 chainmail_leggings:P3 chainmail_boots:P3,F4 | totem_of_undying | golden_pickaxe:Y5,U3 slow_arrow*10 wind x5 cobblestone*64 creeper_spawn_egg*64 / water_bucket harm_arrow*10 wind x5 cobblestone*64 creeper_spawn_egg*64 / stone_axe:S5,Y5,U3 ender_pearl*16 wind x5 shield creeper_spawn_egg*64 | stone_sword:S5,A2,K2,U3 ender_pearl*16 totem_of_undying crossbow:C1 tnt*32 cobweb*32 golden_apple*64 bow:O1,X2 creeper_spawn_egg*64");
        mode("Bed", Material.RED_BED, "tsd", NETH + " | totem_of_undying | red_bed x7 totem_of_undying x2 / red_bed x7 totem_of_undying ender_pearl*16 / experience_bottle*64 red_bed x4 strength2 speed2 totem_of_undying ender_pearl*16 | netherite_sword:S5,U3,M1,E3,K1 red_bed ender_pearl*16 golden_apple*64 obsidian*64 " + CART_PICK + " red_bed x2 totem_of_undying");
        // LA Practice style: diamond, team wool, logs, webs, water, Strength II and Turtle Master splashes. Blue wool turns red for the red side.
        mode("Hole Fights", Material.DIAMOND_PICKAXE, "tsd", "diamond_helmet:P4,U3,M1 diamond_chestplate:P4,U3,M1 diamond_leggings:P4,U3,M1 diamond_boots:P4,U3,M1,F4 | shield:U3,M1 | diamond_sword:S5,U3,M1 turtle2 diamond_pickaxe:Y5,U3,M1 golden_apple*64 blue_wool*64 water_bucket experience_bottle*64 cobweb*64 diamond_axe:S5,Y5,U3,M1 / strength2 x4 totem_of_undying strength2 x4 / strength2 x9 | diamond_sword:S5,U3,M1 turtle2 oak_log*64 golden_apple*64 blue_wool*64 water_bucket water_bucket cobweb*64 strength2");
        // Subtiers kits added Dec 2026. Drafts: staff can fine-tune any of them in game with /tnkit.
        mode("Ely Spear", Material.ELYTRA, "sd", "netherite_helmet:P4,U3 elytra:U3 netherite_leggings:P4,U3 netherite_boots:P4,U3,F4 | totem_of_undying | netherite_chestplate:P4,U3 totem_of_undying x3 strength2 x5 / firework_rocket*64 x2 totem_of_undying x2 speed2 x5 / experience_bottle*64 golden_apple*64 ender_pearl*16 wind_charge*64 totem_of_undying x2 strength2 speed2 fire | netherite_spear:J3,S5,U3 firework_rocket*64 netherite_sword:S5,U3 golden_apple*64 ender_pearl*16 wind_charge*64 totem_of_undying netherite_axe:S5,U3 firework_rocket*64");
        mode("Lifesteal", Material.NETHER_STAR, "sd", "netherite_helmet:P4,U3 netherite_chestplate:P4,U3 netherite_leggings:P4,U3 netherite_boots:P4,U3,F4 | shield:U3 | strength2 x9 / speed2 x9 / experience_bottle*64 golden_apple*64 ender_pearl*16 cobweb*64 strength2 x2 speed2 x2 fire | netherite_sword:S5,A2,U3 netherite_axe:S5,U3 golden_apple*64 ender_pearl*16 cobweb*64 water_bucket strength2 speed2 fire");
        mode("Debuff", Material.SPIDER_EYE, "sd", "diamond_helmet:P2,U3 diamond_chestplate:P2,U3 diamond_leggings:P2,U3 diamond_boots:P2,U3,F4 | - | heal2 x9 / heal2 x5 poison slow x2 weak / heal2 x5 speed2 x2 fire x2 | diamond_sword:S3,A1,U3 ender_pearl*16 speed2 heal2 x5 cooked_beef*64");
        mode("Shieldless UHC", Material.GOLDEN_CARROT, "us", "diamond_helmet:P3 diamond_chestplate:P2 diamond_leggings:P3 diamond_boots:P3 | - | - x3 water_bucket x3 - x2 arrow*10 / - x4 lava_bucket - x3 bow:O1 / - x4 diamond_pickaxe:Y3 - x3 oak_planks*64 | diamond_sword:S4 diamond_axe:S1,Y3 cobweb*8 @head*2 golden_apple*8 water_bucket lava_bucket crossbow:G1 oak_planks*64");
        mode("Bed Fight", Material.BLUE_BED, "sd", "leather_helmet leather_chestplate leather_leggings leather_boots | - | - x9 / - x9 / - x9 | stone_sword wooden_pickaxe:Y1 shears blue_wool*64 blue_wool*64 golden_apple*4 - x3");
        mode("The Bridge", Material.BLUE_TERRACOTTA, "sd", "leather_helmet leather_chestplate leather_leggings leather_boots | - | - x9 / - x9 / - x8 arrow | iron_sword bow diamond_pickaxe:Y2 blue_terracotta*64 blue_terracotta*64 golden_apple*8 - x3");
        mode("Sumo", Material.SLIME_BALL, "sd", "- - - - | - | - x9 / - x9 / - x9 | - x9");
        mode("Spleef", Material.DIAMOND_SHOVEL, "sd", "- - - - | - | - x9 / - x9 / - x9 | diamond_shovel:Y5,U3 snowball*16 - x7");
        // The menu order Juan picked: top row Sword..SMP, bottom row Spear Mace..Xbow; drafts and sub tiers on the second page.
        List<String> order = List.of("Sword", "Axe", "Mace", "UHC", "NethPot", "Diamond Pot", "SMP", "Spear Mace", "Crystal", "Diamond SMP", "Diamond Vanilla", "OGV", "Cart", "Xbow", "Rocket Mace", "Money SMP", "Speed", "Creeper", "Bed", "Hole Fights");
        Map<String, Mode> sorted = new LinkedHashMap<>(); for (String k : order) if (MODES.containsKey(k)) sorted.put(k, MODES.get(k)); sorted.putAll(MODES); MODES.clear(); MODES.putAll(sorted);
    }

    /** Spears can jab, and so lunge, without waiting for the attack bar. */
    boolean instantLunge;
    private final File file; private final YamlConfiguration yaml;
    private final Map<String, ItemStack[]> kits = new HashMap<>();
    /** Players' own kits, by "Owner's Name". */
    static final Map<String, ItemStack[]> CUSTOM = new HashMap<>();
    static final Mode CUSTOM_MODE = new Mode("Custom", Material.CHEST, true, true, false, false, null);
    static boolean custom(String kit) { return !MODES.containsKey(kit) && CUSTOM.containsKey(kit); }
    /** The gamemode's rules; custom kits play like a normal survival fight with natural regeneration. */
    static Mode mode(String kit) { return MODES.getOrDefault(kit, CUSTOM_MODE); }

    public Kits(File file) {
        this.file = file; yaml = YamlConfiguration.loadConfiguration(file);
        for (Mode m : MODES.values()) {
            List<?> list = yaml.getList(m.name);
            kits.put(m.name, list == null ? build(m) : list.stream().map(o -> o instanceof ItemStack i ? i : null).toArray(ItemStack[]::new));
        }
    }
    /** Accepts "spear_mace", "spear mace" and the usual short names. */
    public static String find(String text) {
        String t = text.replaceAll("[ _-]", "").toLowerCase(Locale.ROOT);
        t = switch (t) { case "vanilla", "cpvp" -> "crystal"; case "diasmp", "dsmp" -> "diamondsmp"; case "diapot", "pot" -> "diamondpot"; case "diavanilla", "dv" -> "diamondvanilla"; case "crossbow" -> "xbow"; case "neth", "nethop" -> "nethpot"; case "hole", "holefight" -> "holefights"; case "msmp" -> "moneysmp"; case "smace" -> "spearmace"; default -> t; };
        for (String k : MODES.keySet()) if (id(k).replace("_", "").equals(t)) return k;
        String bare = t.replace("'", ""); for (String k : CUSTOM.keySet()) if (k.replaceAll("[ _'-]", "").toLowerCase(Locale.ROOT).equals(bare)) return k; // a custom kit, "Owner's Name"
        return null;
    }
    /** The gamemode's icon as text, straight from the game's own item pictures: no resource pack needed. */
    static Component sprite(String kit) {
        String s = switch (kit) { case "Xbow" -> "crossbow_standby"; case "Bed" -> null; default -> mode(kit).icon().getKey().getKey(); };
        var picture = s == null ? net.kyori.adventure.text.object.ObjectContents.sprite(net.kyori.adventure.key.Key.key("minecraft:blocks"), net.kyori.adventure.key.Key.key("minecraft:block/red_wool")) : net.kyori.adventure.text.object.ObjectContents.sprite(net.kyori.adventure.key.Key.key("minecraft:items"), net.kyori.adventure.key.Key.key("minecraft:item/" + s));
        return Component.object(picture).color(NamedTextColor.WHITE);
    }
    public static String id(String kit) { return kit.toLowerCase(Locale.ROOT).replace(' ', '_'); }

    /** Set once the plugin runs: adds each player's own layout and trims. */
    TierNationPvP plugin;
    ItemStack[] copy(String kit) { ItemStack[] from = kits.containsKey(kit) ? kits.get(kit) : CUSTOM.getOrDefault(kit, new ItemStack[41]), copy = new ItemStack[41]; for (int i = 0; i < copy.length && i < from.length; i++) copy[i] = from[i] == null ? null : from[i].clone(); return copy; }
    public void give(Player p, String kit) {
        ItemStack[] copy = copy(kit);
        if (plugin != null) { copy = KitEditor.arrange(copy, plugin.profiles.of(p.getUniqueId(), p.getName()).layouts.get(kit)); plugin.editor.trim(p, kit, copy); }
        if (instantLunge) for (ItemStack i : copy) if (i != null && i.containsEnchantment(Enchantment.LUNGE)) i.setData(io.papermc.paper.datacomponent.DataComponentTypes.MINIMUM_ATTACK_CHARGE, 0f);
        adjust(kit, copy);
        p.getInventory().setContents(copy); p.getInventory().setHeldItemSlot(0);
        if (kit.equals("Speed")) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, PotionEffect.INFINITE_DURATION, 1, false, false, true));
        kitEffects(p, kit);
        potUp(p, copy);
    }
    /** Cart and Xbow swords always have Knockback I; UHC golden heads come from the GoldenHeads plugin when it's installed (even in kits saved before). */
    static void adjust(String kit, ItemStack[] items) {
        boolean cart = kit.equals("Cart") || kit.equals("Xbow"), uhc = kit.equals("UHC") || kit.equals("Shieldless UHC");
        ItemStack gh = uhc ? pluginHead() : null;
        for (int n = 0; n < items.length; n++) { ItemStack i = items[n]; if (i == null) continue;
            if (cart && i.getType().name().endsWith("_SWORD") && i.getEnchantmentLevel(Enchantment.KNOCKBACK) < 1) i.addUnsafeEnchantment(Enchantment.KNOCKBACK, 1);
            if (gh != null && i.hasItemMeta() && i.getItemMeta().getPersistentDataContainer().has(HEAD)) { ItemStack h = gh.clone(); h.setAmount(i.getAmount()); items[n] = h; } }
    }
    /** A fresh golden head from the GoldenHeads plugin (Doomwen), or null if it isn't installed. */
    static ItemStack pluginHead() {
        var gp = org.bukkit.Bukkit.getPluginManager().getPlugin("GoldenHeads"); if (gp == null || !gp.isEnabled()) return null;
        try { return (ItemStack) gp.getClass().getMethod("goldenHead").invoke(gp); } catch (ReflectiveOperationException | ClassCastException ex) { return null; }
    }
    /** Spear Mace matches where both players voted for Haste II (set by the plugin). */
    static java.util.function.Predicate<Player> HASTE = p -> false;
    /** Effects a gamemode always has (they come back after a totem pop): Haste II in Spear Mace when both players voted for it. */
    static void kitEffects(Player p, String kit) {
        if (!"Spear Mace".equals(kit)) return;
        if (HASTE.test(p)) p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, PotionEffect.INFINITE_DURATION, 1, false, false, true)); else p.removePotionEffect(PotionEffectType.HASTE);
    }
    private static final Set<String> BUFFS = Set.of("speed", "strength", "fire_resistance", "regeneration", "resistance", "jump_boost", "slow_falling", "water_breathing", "night_vision");
    /** Gamemodes where you'd pot up first: you start with the effects of the buff potions in your kit (the potions stay for later). */
    static void potUp(Player p, ItemStack[] items) {
        Map<PotionEffectType, PotionEffect> best = new HashMap<>();
        for (ItemStack i : items) {
            if (i == null || !(i.getItemMeta() instanceof PotionMeta pm)) continue; Material m = i.getType(); if (m != Material.POTION && m != Material.SPLASH_POTION && m != Material.LINGERING_POTION) continue;
            List<PotionEffect> all = new ArrayList<>(pm.getCustomEffects()); if (pm.getBasePotionType() != null) all.addAll(pm.getBasePotionType().getPotionEffects());
            if (all.stream().anyMatch(e -> e.getType().getKey().getKey().equals("slowness"))) continue; // turtle master and the like
            for (PotionEffect e : all) if (BUFFS.contains(e.getType().getKey().getKey())) best.merge(e.getType(), e, (a, b) -> a.getAmplifier() != b.getAmplifier() ? (a.getAmplifier() > b.getAmplifier() ? a : b) : a.getDuration() >= b.getDuration() ? a : b);
        }
        for (PotionEffect e : best.values()) p.addPotionEffect(new PotionEffect(e.getType(), e.getDuration(), e.getAmplifier(), false, true, true));
    }
    /** The kit exactly as staff saved it, for editing. */
    void giveOriginal(Player p, String kit) { p.getInventory().setContents(copy(kit)); }
    /** The whole kit (0-35 inventory, 36-39 armour, 40 off hand), copied. */
    public ItemStack[] layout(String kit) { ItemStack[] k = kits.get(kit); ItemStack[] out = new ItemStack[k.length]; for (int i = 0; i < k.length; i++) out[i] = k[i] == null ? null : k[i].clone(); return out; }
    public ItemStack[] armor(String kit) { ItemStack[] k = kits.get(kit); return new ItemStack[]{k[36], k[37], k[38], k[39]}; }
    public int count(String kit) { int n = 0; for (ItemStack i : kits.get(kit)) if (i != null && !i.isEmpty()) n++; return n; }
    public void save(String kit, Player p) throws IOException {
        ItemStack[] c = new ItemStack[41], from = p.getInventory().getContents();
        for (int i = 0; i < 41; i++) c[i] = from[i] == null ? null : from[i].clone();
        yaml.set(kit, Arrays.asList(c)); yaml.save(file); kits.put(kit, c);
    }
    public void reset(String kit) throws IOException { yaml.set(kit, null); yaml.save(file); kits.put(kit, build(MODES.get(kit))); }

    /* ---------- reading the layouts ---------- */
    /** Splits a layout into 41 slot texts: 0-8 hotbar, 9-35 inventory, 36-39 boots to helmet, 40 off hand. No Bukkit, so tests can check it. */
    static String[] slots(String layout) {
        String[] part = layout.split("\\|"), out = new String[41];
        if (part.length != 4) throw new IllegalArgumentException("4 parts expected: " + layout);
        List<String> armor = row(part[0], 4), rows = new ArrayList<>(), bar = row(part[3], 9);
        String[] three = part[2].split("/"); if (three.length != 3) throw new IllegalArgumentException("3 rows expected: " + layout);
        for (String r : three) rows.addAll(row(r, 9));
        for (int i = 0; i < 9; i++) out[i] = bar.get(i);
        for (int i = 0; i < 27; i++) out[9 + i] = rows.get(i);
        for (int i = 0; i < 4; i++) out[39 - i] = armor.get(i);
        out[40] = row(part[1], 1).get(0);
        for (int i = 0; i < 41; i++) if (out[i].equals("-")) out[i] = null;
        return out;
    }
    private static List<String> row(String text, int size) {
        List<String> out = new ArrayList<>(); String[] w = text.trim().split("\\s+");
        for (int i = 0; i < w.length; i++) if (w[i].matches("x\\d+")) { String last = out.get(out.size() - 1); for (int n = Integer.parseInt(w[i].substring(1)); n > 1; n--) out.add(last); } else out.add(w[i]);
        if (out.size() != size) throw new IllegalArgumentException(out.size() + " slots instead of " + size + ": " + text);
        return out;
    }
    private static ItemStack[] build(Mode m) { String[] s = slots(m.layout); ItemStack[] out = new ItemStack[41]; for (int i = 0; i < 41; i++) if (s[i] != null) out[i] = item(s[i]); return out; }

    static ItemStack item(String text) {
        String[] a = text.split(":"), n = a[0].split("\\*"); int amount = n.length > 1 ? Integer.parseInt(n[1]) : 1;
        ItemStack special = switch (n[0]) {
            case "strength2" -> potion(Material.SPLASH_POTION, PotionType.STRONG_STRENGTH); case "speed2" -> potion(Material.SPLASH_POTION, PotionType.STRONG_SWIFTNESS);
            case "speed1long" -> potion(Material.SPLASH_POTION, PotionType.LONG_SWIFTNESS); case "fire" -> potion(Material.SPLASH_POTION, PotionType.LONG_FIRE_RESISTANCE);
            case "heal2" -> potion(Material.SPLASH_POTION, PotionType.STRONG_HEALING); case "turtle2" -> potion(Material.SPLASH_POTION, PotionType.STRONG_TURTLE_MASTER); case "regen" -> potion(Material.SPLASH_POTION, PotionType.LONG_REGENERATION);
            case "wind" -> potion(Material.SPLASH_POTION, PotionType.WIND_CHARGED); case "harm_arrow" -> potion(Material.TIPPED_ARROW, PotionType.STRONG_HARMING);
            case "poison" -> potion(Material.SPLASH_POTION, PotionType.STRONG_POISON); case "slow" -> potion(Material.SPLASH_POTION, PotionType.LONG_SLOWNESS); case "weak" -> potion(Material.SPLASH_POTION, PotionType.LONG_WEAKNESS);
            case "slow_arrow" -> potion(Material.TIPPED_ARROW, PotionType.STRONG_SLOWNESS); case "slowfall_arrow" -> potion(Material.TIPPED_ARROW, PotionType.LONG_SLOW_FALLING);
            case "@head" -> head();
            case "@cart" -> shulker("tnt_minecart x9 / tnt_minecart x5 golden_apple*64 rail*64 - x2 / strength2 x5 speed2 x3 fire", "speed2 x2");
            case "@potions" -> shulker("speed2 x9 / speed2 x4 strength2 x5 / strength2 x9", null);
            default -> null;
        };
        ItemStack i = special != null ? special : new ItemStack(Material.valueOf(n[0].toUpperCase(Locale.ROOT)));
        i.setAmount(amount);
        if (a.length > 1) for (String e : a[1].split(",")) i.addUnsafeEnchantment(enchantment(e.charAt(0)), Integer.parseInt(e.substring(1)));
        return i;
    }
    private static Enchantment enchantment(char c) {
        return switch (c) {
            case 'P' -> Enchantment.PROTECTION; case 'B' -> Enchantment.BLAST_PROTECTION; case 'U' -> Enchantment.UNBREAKING; case 'M' -> Enchantment.MENDING;
            case 'R' -> Enchantment.RESPIRATION; case 'Q' -> Enchantment.AQUA_AFFINITY; case 'W' -> Enchantment.SWIFT_SNEAK; case 'F' -> Enchantment.FEATHER_FALLING;
            case 'D' -> Enchantment.DEPTH_STRIDER; case 'V' -> Enchantment.SOUL_SPEED; case 'S' -> Enchantment.SHARPNESS; case 'E' -> Enchantment.SWEEPING_EDGE;
            case 'A' -> Enchantment.FIRE_ASPECT; case 'K' -> Enchantment.KNOCKBACK; case 'Y' -> Enchantment.EFFICIENCY; case 'T' -> Enchantment.SILK_TOUCH;
            case 'O' -> Enchantment.POWER; case 'L' -> Enchantment.FLAME; case 'I' -> Enchantment.INFINITY; case 'X' -> Enchantment.PUNCH;
            case 'C' -> Enchantment.QUICK_CHARGE; case 'G' -> Enchantment.PIERCING; case 'N' -> Enchantment.DENSITY; case 'H' -> Enchantment.BREACH;
            case 'Z' -> Enchantment.WIND_BURST; case 'J' -> Enchantment.LUNGE; default -> throw new IllegalArgumentException("enchantment " + c);
        };
    }
    /** Gamemodes fought with swords and axes: they play on the small arenas. */
    static final java.util.Set<String> SWORD_KITS = java.util.Set.of("Sword", "Axe", "NethPot", "Diamond Pot", "UHC", "SMP", "Diamond SMP", "Money SMP", "OGV", "Diamond Vanilla", "Speed");
    static boolean sword(String kit) { return SWORD_KITS.contains(kit); }
    static ItemStack item(Material m, int amount) { return new ItemStack(m, amount); }
    private static ItemStack potion(Material m, PotionType type) { ItemStack i = new ItemStack(m); i.editMeta(PotionMeta.class, x -> x.setBasePotionType(type)); return i; }
    private static ItemStack head() {
        ItemStack i = new ItemStack(Material.GOLDEN_APPLE);
        var eat = i.getData(io.papermc.paper.datacomponent.DataComponentTypes.CONSUMABLE); // half a golden apple's eating time
        if (eat != null) i.setData(io.papermc.paper.datacomponent.DataComponentTypes.CONSUMABLE, io.papermc.paper.datacomponent.item.Consumable.consumable().consumeSeconds(eat.consumeSeconds() / 2).animation(eat.animation()).sound(eat.sound()).hasConsumeParticles(eat.hasConsumeParticles()).addEffects(eat.consumeEffects()).build());
        i.editMeta(m -> { m.displayName(Component.text("Golden Head", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false)); m.setEnchantmentGlintOverride(true); m.getPersistentDataContainer().set(HEAD, PersistentDataType.BOOLEAN, true); });
        return i;
    }
    private static ItemStack shulker(String rows, String gaps) {
        ItemStack box = new ItemStack(Material.SHULKER_BOX); List<ItemStack> items = new ArrayList<>();
        for (String r : rows.split("/")) for (String s : row(r, 9)) items.add(s.equals("-") ? null : item(s));
        if (gaps != null) for (String s : row(gaps, 2)) items.set(items.indexOf(null), item(s));
        box.editMeta(BlockStateMeta.class, m -> { ShulkerBox b = (ShulkerBox) m.getBlockState(); b.getInventory().setContents(items.toArray(ItemStack[]::new)); m.setBlockState(b); });
        return box;
    }
}
