package za.tiernation.pvp;

import java.util.Locale;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;

/** Server ranks, best first (a player with several shows the first). They change how a player looks, plus staff powers and trims (config.yml). */
enum Role {
    OWNER(0x2E7BE8, "OWNER", 0), CO_OWNER(0x8A55E8, "CO OWNER", 1), SR_ADMIN(0xB3202E, "SR ADMIN", 2), ADMIN(0xE53935, "ADMIN", 3), JR_ADMIN(0xF07A7A, "JR ADMIN", 4),
    SR_MOD(0x1E8A4A, "SR MOD", 5), MOD(0x3CC046, "MOD", 6), JR_MOD(0x6FA8F0, "JR MOD", 7), HELPER(0x2BB8D8, "HELPER", 8),
    BUILDER(0x2E9E6A, "BUILDER", 9), MEDIA(0xE8456E, "MEDIA", 10), TESTER(0x55AAFF, "TESTER", -1), BOOSTER(0xFF7FD4, "BOOSTER", -1),
    MVP(0x6A4FD8, "MVP", 11), VIP(0xF2B01E, "VIP", 12);
    /** Everyone without a rank (only shown as a picture, to players with the TiersHQ pack). */
    static final char PLAYER_GLYPH = (char) (0xE100 + 13);
    /** The TiersHQ logo (32 pixels tall, hangs below its line). */
    static final char LOGO_GLYPH = '\uE120';
    static final Key FONT = Key.key("tiershq", "badges");
    final TextColor colour; final String label; private final int glyph;
    Role(int colour, String label, int glyph) { this.colour = TextColor.color(colour); this.label = label; this.glyph = glyph; }
    /** What you type and what's saved: owner, co_owner, sr_mod, vip ... */
    String id() { return label.toLowerCase(Locale.ROOT).replace(' ', '_'); }
    String title() { StringBuilder b = new StringBuilder(); for (String w : label.split(" ")) b.append(b.isEmpty() ? "" : " ").append(w.length() <= 2 ? w : w.charAt(0) + w.substring(1).toLowerCase(Locale.ROOT)); return b.toString(); }
    /** Owner to Jr Admin. */
    boolean admin() { return ordinal() <= JR_ADMIN.ordinal(); }
    /** Admins and mods. */
    boolean staff() { return ordinal() <= JR_MOD.ordinal(); }
    /** VIP and every rank above it (all ranks): armor trims, spawn toys. */
    boolean perks() { return true; }
    Component badge() { return Component.text(label, colour, TextDecoration.BOLD); }
    /** The picture badge from the TiersHQ resource pack (text for ranks that have no picture). */
    Component badge(boolean pack) { return pack && glyph >= 0 ? glyph((char) (0xE100 + glyph)) : badge(); }
    static Component glyph(char c) { return Component.text(String.valueOf(c), NamedTextColor.WHITE).font(FONT).decoration(TextDecoration.BOLD, false); }
    static Role of(String text) {
        if (text == null) return null; String t = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z+]", "");
        if (t.equals("vipplus") || t.equals("vip+")) return VIP; if (t.equals("staff")) return MOD; // old ranks: VIP+ became VIP, Staff became Mod
         if (t.equals("moderator")) return MOD; if (t.equals("srmoderator")) return SR_MOD; if (t.equals("jrmoderator")) return JR_MOD;
        for (Role r : values()) if (r.id().replace("_", "").equals(t) || r.name().replace("_", "").equalsIgnoreCase(t)) return r; return null;
    }
}
