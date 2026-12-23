package za.tiernation.pvp;

import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;

/** Server ranks. They only change how a player looks, plus armor trims for the roles listed in config.yml. */
enum Role {
    OWNER(0xFF5555), ADMIN(0xFFAA00), STAFF(0x55FF55), TESTER(0x55AAFF), MEDIA(0xD15CFF), BOOSTER(0xFF7FD4), VIP(0xFFD84A);
    final TextColor colour;
    Role(int colour) { this.colour = TextColor.color(colour); }
    String id() { return name().toLowerCase(Locale.ROOT); }
    String title() { return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT); }
    Component badge() { return Component.text(name(), colour, TextDecoration.BOLD); }
    static Role of(String text) { if (text == null) return null; for (Role r : values()) if (r.id().equals(text.toLowerCase(Locale.ROOT))) return r; return null; }
}
