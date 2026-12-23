package za.tiernation.pvp;

import java.util.Locale;
import net.kyori.adventure.text.Component;

/** Server ranks. They only change how a player looks, plus armor trims for the roles listed in config.yml. */
enum Role {
    OWNER("§c"), ADMIN("§6"), STAFF("§a"), TESTER("§9"), MEDIA("§5"), BOOSTER("§d"), VIP("§e");
    private final String colour;
    Role(String colour) { this.colour = colour; }
    String id() { return name().toLowerCase(Locale.ROOT); }
    Component badge() { return Glyphs.glyph("role." + id(), colour + "[" + name() + "]§r"); }
    static Role of(String text) { if (text == null) return null; for (Role r : values()) if (r.id().equals(text.toLowerCase(Locale.ROOT))) return r; return null; }
}
