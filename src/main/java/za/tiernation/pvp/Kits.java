package za.tiernation.pvp;

import java.io.File;
import java.io.IOException;
import java.util.*;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/** Kits by website gamemode name. The defaults are starting points: staff can change any of them with /tnkit save. */
public final class Kits {
    public static final Map<String, Material> ICONS = new LinkedHashMap<>();
    static { ICONS.put("Sword", Material.DIAMOND_SWORD); ICONS.put("Axe", Material.DIAMOND_AXE); ICONS.put("Mace", Material.MACE); ICONS.put("Diamond SMP", Material.SHIELD); }
    private final File file; private final YamlConfiguration yaml;
    private final Map<String, ItemStack[]> kits = new HashMap<>();

    public Kits(File file) {
        this.file = file; yaml = YamlConfiguration.loadConfiguration(file);
        for (String kit : ICONS.keySet()) {
            List<?> list = yaml.getList(kit);
            kits.put(kit, list == null ? standard(kit) : list.stream().map(o -> o instanceof ItemStack i ? i : null).toArray(ItemStack[]::new));
        }
    }
    public static String find(String text) { String t = text.replace("_", "").replace(" ", "").replace("-", ""); for (String k : ICONS.keySet()) if (k.replace(" ", "").equalsIgnoreCase(t)) return k; return null; }
    public static String id(String kit) { return kit.toLowerCase(Locale.ROOT).replace(' ', '_'); }

    public void give(Player p, String kit) {
        ItemStack[] from = kits.get(kit), copy = new ItemStack[41];
        for (int i = 0; i < copy.length && i < from.length; i++) copy[i] = from[i] == null ? null : from[i].clone();
        p.getInventory().setContents(copy); p.getInventory().setHeldItemSlot(0);
    }
    public ItemStack[] armor(String kit) { ItemStack[] k = kits.get(kit); return new ItemStack[]{k[36], k[37], k[38], k[39]}; }
    public void save(String kit, Player p) throws IOException {
        ItemStack[] c = new ItemStack[41], from = p.getInventory().getContents();
        for (int i = 0; i < 41; i++) c[i] = from[i] == null ? null : from[i].clone();
        yaml.set(kit, Arrays.asList(c)); yaml.save(file); kits.put(kit, c);
    }
    public void reset(String kit) throws IOException { yaml.set(kit, null); yaml.save(file); kits.put(kit, standard(kit)); }

    /* slots: 0-8 hotbar, 9-35 inventory, 36-39 boots to helmet, 40 off hand */
    private static ItemStack[] standard(String kit) {
        ItemStack[] k = new ItemStack[41];
        switch (kit) {
            case "Sword" -> { armor(k, "DIAMOND", 0); k[0] = item(Material.DIAMOND_SWORD, 1); }
            case "Axe" -> {
                armor(k, "DIAMOND", 0); k[0] = item(Material.DIAMOND_AXE, 1); k[1] = item(Material.DIAMOND_SWORD, 1);
                k[2] = item(Material.CROSSBOW, 1); k[3] = item(Material.BOW, 1); k[9] = item(Material.ARROW, 6); k[40] = item(Material.SHIELD, 1);
            }
            case "Mace" -> {
                armor(k, "NETHERITE", 4);
                k[0] = item(Material.NETHERITE_SWORD, 1, Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3);
                k[1] = item(Material.NETHERITE_AXE, 1, Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3);
                k[2] = item(Material.MACE, 1, Enchantment.DENSITY, 5, Enchantment.UNBREAKING, 3);
                k[3] = item(Material.MACE, 1, Enchantment.BREACH, 4, Enchantment.UNBREAKING, 3);
                k[4] = item(Material.WIND_CHARGE, 64); k[5] = item(Material.ENDER_PEARL, 16); k[6] = item(Material.GOLDEN_APPLE, 64);
                k[7] = item(Material.ELYTRA, 1, Enchantment.UNBREAKING, 3); k[8] = item(Material.TOTEM_OF_UNDYING, 1);
                for (int i = 9; i < 14; i++) k[i] = item(Material.TOTEM_OF_UNDYING, 1);
                k[14] = item(Material.WIND_CHARGE, 64); k[15] = item(Material.ENDER_PEARL, 16);
                for (int i = 27; i < 31; i++) k[i] = potion(PotionType.STRONG_STRENGTH);
                for (int i = 31; i < 35; i++) k[i] = potion(PotionType.STRONG_SWIFTNESS);
                k[40] = item(Material.SHIELD, 1, Enchantment.UNBREAKING, 3);
            }
            default -> {
                armor(k, "DIAMOND", 4);
                k[0] = item(Material.DIAMOND_SWORD, 1, Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3);
                k[1] = item(Material.DIAMOND_AXE, 1, Enchantment.SHARPNESS, 5, Enchantment.UNBREAKING, 3);
                k[2] = item(Material.ENDER_PEARL, 16); k[3] = item(Material.GOLDEN_APPLE, 64); k[4] = item(Material.COBWEB, 16);
                k[5] = item(Material.WATER_BUCKET, 1); k[6] = item(Material.OAK_PLANKS, 64);
                k[7] = potion(PotionType.STRONG_STRENGTH); k[8] = potion(PotionType.STRONG_SWIFTNESS);
                for (int i = 9; i < 13; i++) k[i] = potion(PotionType.STRONG_STRENGTH);
                for (int i = 18; i < 22; i++) k[i] = potion(PotionType.STRONG_SWIFTNESS);
                k[27] = item(Material.EXPERIENCE_BOTTLE, 64); k[28] = item(Material.EXPERIENCE_BOTTLE, 64);
                k[40] = item(Material.SHIELD, 1, Enchantment.UNBREAKING, 3);
            }
        }
        return k;
    }
    private static void armor(ItemStack[] k, String set, int protection) {
        String[] part = {"BOOTS", "LEGGINGS", "CHESTPLATE", "HELMET"};
        for (int i = 0; i < 4; i++) { k[36 + i] = new ItemStack(Material.valueOf(set + "_" + part[i])); if (protection > 0) { k[36 + i].addUnsafeEnchantment(Enchantment.PROTECTION, protection); k[36 + i].addUnsafeEnchantment(Enchantment.UNBREAKING, 3); k[36 + i].addUnsafeEnchantment(Enchantment.MENDING, 1); } }
        if (protection > 0) k[36].addUnsafeEnchantment(Enchantment.FEATHER_FALLING, 4);
    }
    static ItemStack item(Material m, int amount, Object... enchants) { ItemStack i = new ItemStack(m, amount); for (int n = 0; n < enchants.length; n += 2) i.addUnsafeEnchantment((Enchantment) enchants[n], (Integer) enchants[n + 1]); return i; }
    private static ItemStack potion(PotionType type) { ItemStack i = new ItemStack(Material.SPLASH_POTION); i.editMeta(PotionMeta.class, m -> m.setBasePotionType(type)); return i; }
}
