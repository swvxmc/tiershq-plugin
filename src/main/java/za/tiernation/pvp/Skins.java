package za.tiernation.pvp;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Skins on the cracked server. After logging in you get the skin of the premium account with your name (if there is one),
 * and /skin <name> wears any premium player's skin. Looked up from Mojang and kept for a few hours.
 */
final class Skins {
    private record Skin(String value, String signature, long at) {}
    private static final long KEEP = 6 * 3_600_000L;
    private final TierNationPvP plugin; private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Map<String, Skin> cache = new ConcurrentHashMap<>();
    Skins(TierNationPvP plugin) { this.plugin = plugin; }

    boolean needed() { return !Bukkit.getOnlineMode() && plugin.getConfig().getBoolean("skins.enabled", true); }

    /** After joining (and logging in). */
    void apply(Player p, Runnable then) {
        if (!needed() || !plugin.getConfig().getBoolean("skins.on-join", true)) { then.run(); return; }
        String want = plugin.profiles.of(p.getUniqueId(), null).skin; if (want == null) want = plugin.auth.realName(p);
        String name = want;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Skin s = lookup(name);
            Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && s != null) wear(p, s); then.run(); });
        });
    }
    void command(Player p, String[] a) {
        if (!needed()) { p.sendMessage(Ui.bad("This server checks accounts with Mojang, so your own skin already shows.")); return; }
        if (a.length == 0) { p.sendMessage(Ui.line("Use /skin <name> to wear a premium player's skin, or /skin reset.", NamedTextColor.GRAY)); return; }
        var prof = plugin.profiles.of(p.getUniqueId(), null);
        boolean reset = a[0].equalsIgnoreCase("reset") || a[0].equalsIgnoreCase("off");
        String name = reset ? plugin.auth.realName(p) : a[0];
        if (!Auth.NAME.matcher(name).matches()) { p.sendMessage(Ui.bad("That isn't a Minecraft name.")); return; }
        p.sendMessage(Ui.line("Getting " + name + "'s skin...", NamedTextColor.GRAY));
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Skin s = lookup(name);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!p.isOnline()) return;
                if (s == null && !reset) { p.sendMessage(Ui.bad("No premium account called " + name + ", or Mojang didn't answer. Try again in a bit.")); return; }
                prof.skin = reset ? null : name; plugin.profiles.touch();
                if (s != null) wear(p, s); else clear(p);
                p.sendMessage(Ui.line(reset ? "Skin reset." : "You're wearing " + name + "'s skin.", NamedTextColor.GREEN));
            });
        });
    }
    private void wear(Player p, Skin s) {
        PlayerProfile pp = p.getPlayerProfile(); pp.removeProperty("textures");
        pp.setProperty(new ProfileProperty("textures", s.value, s.signature)); p.setPlayerProfile(pp); plugin.tag(p);
        String url = url(s.value); var prof = plugin.profiles.of(p.getUniqueId(), null); if (url != null && !url.equals(prof.tex)) { prof.tex = url; plugin.profiles.touch(); }
    }
    /** The skin picture's address inside a textures value, or null. Only Mojang's own texture server. */
    static String url(String value) {
        try { String u = JsonParser.parseString(new String(java.util.Base64.getDecoder().decode(value), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject()
                .getAsJsonObject("textures").getAsJsonObject("SKIN").get("url").getAsString();
            return u.matches("https?://textures\\.minecraft\\.net/texture/[0-9a-f]+") ? u.replace("http://", "https://") : null; } catch (Exception e) { return null; }
    }
    /** For the website: the skin picture of a premium name (blocking, cached). */
    String urlOf(String name) { Skin s = lookup(name); return s == null ? null : url(s.value); }
    private void clear(Player p) { PlayerProfile pp = p.getPlayerProfile(); if (pp.removeProperty("textures")) { p.setPlayerProfile(pp); plugin.tag(p); } }

    private Skin lookup(String name) {
        String key = name.toLowerCase(Locale.ROOT); Skin c = cache.get(key);
        if (c != null && System.currentTimeMillis() - c.at < KEEP) return c;
        try {
            var r = http.send(HttpRequest.newBuilder(URI.create("https://api.mojang.com/users/profiles/minecraft/" + name)).timeout(Duration.ofSeconds(6)).build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) return c;
            String id = JsonParser.parseString(r.body()).getAsJsonObject().get("id").getAsString();
            var t = http.send(HttpRequest.newBuilder(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + id + "?unsigned=false")).timeout(Duration.ofSeconds(6)).build(), HttpResponse.BodyHandlers.ofString());
            if (t.statusCode() != 200) return c;
            for (var e : JsonParser.parseString(t.body()).getAsJsonObject().getAsJsonArray("properties")) {
                JsonObject o = e.getAsJsonObject();
                if ("textures".equals(o.get("name").getAsString())) { Skin s = new Skin(o.get("value").getAsString(), o.has("signature") ? o.get("signature").getAsString() : null, System.currentTimeMillis()); cache.put(key, s); return s; }
            }
        } catch (Exception e) { plugin.getLogger().fine("Skin lookup for " + name + " failed: " + e.getMessage()); }
        return c;
    }
}
