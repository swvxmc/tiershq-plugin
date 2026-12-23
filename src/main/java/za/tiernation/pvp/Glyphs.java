package za.tiernation.pvp;

import java.util.Locale;

/** Small capitals for menu titles. */
final class Glyphs {
    private Glyphs() {}
    static String caps(String s) { StringBuilder b = new StringBuilder(); for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) b.append(c >= 'a' && c <= 'z' ? "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ".charAt(c - 'a') : c); return b.toString(); }
}
