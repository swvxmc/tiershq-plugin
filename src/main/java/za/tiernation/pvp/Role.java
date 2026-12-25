package za.tiernation.pvp;

import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;

/** Server ranks. They only change how a player looks, plus armor trims for the roles listed in config.yml. */
enum Role {
    OWNER(0xFF5555, "OWNER"), ADMIN(0xFFAA00, "ADMIN"), STAFF(0x55FF55, "STAFF"), HELPER(0x5EE8C4, "HELPER"), TESTER(0x55AAFF, "TESTER"), MEDIA(0xD15CFF, "MEDIA"), BOOSTER(0xFF7FD4, "BOOSTER"), VIP_PLUS(0xFFAA22, "VIP+"), VIP(0xFFD84A, "VIP");
    final TextColor colour; final String label;
    Role(int colour, String label) { this.colour = TextColor.color(colour); this.label = label; }
    /** What you type and what's saved: owner, helper, vip+ ... */
    String id() { return label.toLowerCase(Locale.ROOT); }
    String title() { return label.charAt(0) + label.substring(1).toLowerCase(Locale.ROOT); }
    Component badge() { return Component.text(label, colour, TextDecoration.BOLD); }
    static Role of(String text) { if (text == null) return null; for (Role r : values()) if (r.id().equals(text.toLowerCase(Locale.ROOT)) || r.name().equalsIgnoreCase(text) || text.equalsIgnoreCase("vipplus") && r == VIP_PLUS) return r; return null; }
}
