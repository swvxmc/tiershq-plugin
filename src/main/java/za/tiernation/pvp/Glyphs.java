package za.tiernation.pvp;

import java.util.Locale;
import net.kyori.adventure.text.*;
import net.kyori.adventure.text.format.*;

/** Pictures from the texture pack, written as translations. Anyone without the pack sees the plain text instead, so nothing ever shows as an empty box. */
final class Glyphs {
    private Glyphs() {}
    static final int STEPS = 8;
    static Component glyph(String key, String plain) { return Component.translatable().key("tn." + key).fallback(plain).color(NamedTextColor.WHITE).shadowColor(ShadowColor.none()).decoration(TextDecoration.BOLD, false).decoration(TextDecoration.ITALIC, false).build(); }
    static Component tier(String tier) { return glyph("tier." + tier, tier); }
    /** at counts in eighths of a tier up the ladder: 0 is LT5, 8 is MT5. */
    static Component reel(int at, String plain) { return glyph("reel." + Math.clamp(at, 0, (Elo.RANKS.size() - 1) * STEPS), plain); }
    static Component landed(int rank, String plain) { return glyph("reel." + ((Elo.RANKS.size() - 1) * STEPS + 1 + rank), plain); }
    static Component number(int n) { TextComponent.Builder b = Component.text(); for (char c : String.valueOf(Math.max(0, n)).toCharArray()) b.append(glyph("d." + c, String.valueOf(c))); return b.build(); }

    /** Small capitals for titles and headings. */
    static String caps(String s) { StringBuilder b = new StringBuilder(); for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) b.append(c >= 'a' && c <= 'z' ? "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ".charAt(c - 'a') : c); return b.toString(); }
}
