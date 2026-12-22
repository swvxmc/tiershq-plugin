package za.tiernation.pvp;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.regex.Pattern;

/** Reads every linked player's tiers from the TierNation website and keeps the last good answer on disk. */
public final class TierFeed {
    public record Entry(String name, Set<UUID> uuids, Map<String, String> tiers, Set<String> retired) {}
    private static final Pattern TIER = Pattern.compile("[HL]T[1-5]"), NAME = Pattern.compile("[A-Za-z0-9_]{1,16}"), HEX = Pattern.compile("[0-9a-f]{32}");
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private final URI address; private final Path cache;
    private volatile Map<UUID, Entry> byId = Map.of();
    private volatile Map<String, Entry> byName = Map.of();
    public volatile long updatedAt; public volatile String problem = "not loaded yet";

    public TierFeed(String site, Path cache) {
        this.address = URI.create(site.replaceAll("/+$", "") + "/api/mod/players"); this.cache = cache;
    }
    public Entry get(UUID id) { return byId.get(id); }
    public Entry named(String name) { return byName.get(name.toLowerCase(Locale.ROOT)); }
    public int size() { return byName.size(); }

    public void loadCache() { try { if (Files.exists(cache)) { set(parse(Files.readString(cache))); updatedAt = Files.getLastModifiedTime(cache).toMillis(); } } catch (Exception e) { problem = "saved copy unreadable"; } }

    /** Blocking: call off the main thread. A failure keeps the tiers we already have. */
    public boolean refresh() {
        try {
            var res = http.send(HttpRequest.newBuilder(address).timeout(Duration.ofSeconds(15)).header("User-Agent", "TierNationPvP/1.0").GET().build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) { problem = "website answered " + res.statusCode(); return false; }
            List<Entry> list = parse(res.body());
            // The bot briefly answers with nobody while it starts up. Don't wipe everyone's tier for that.
            if (list.isEmpty() && !byName.isEmpty()) { problem = "website sent an empty list"; return false; }
            set(list); updatedAt = System.currentTimeMillis(); problem = null;
            Path tmp = cache.resolveSibling(cache.getFileName() + ".tmp");
            Files.writeString(tmp, res.body()); Files.move(tmp, cache, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        catch (Exception e) { problem = e.getClass().getSimpleName(); return false; }
    }

    private void set(List<Entry> list) {
        Map<UUID, Entry> ids = new HashMap<>(); Map<String, Entry> names = new HashMap<>();
        for (Entry e : list) { for (UUID id : e.uuids) ids.putIfAbsent(id, e); names.putIfAbsent(e.name.toLowerCase(Locale.ROOT), e); }
        byId = ids; byName = names;
    }

    static List<Entry> parse(String json) {
        List<Entry> out = new ArrayList<>();
        for (JsonElement el : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("players")) {
            try {
                JsonObject p = el.getAsJsonObject();
                String name = p.get("name").getAsString();
                if (!NAME.matcher(name).matches()) continue;
                Set<UUID> ids = new LinkedHashSet<>();
                for (JsonElement u : p.getAsJsonArray("uuids")) { UUID id = uuid(u.getAsString()); if (id != null) ids.add(id); }
                Map<String, String> tiers = new LinkedHashMap<>();
                for (var t : p.getAsJsonObject("tiers").entrySet()) if (TIER.matcher(t.getValue().getAsString()).matches()) tiers.put(t.getKey(), t.getValue().getAsString());
                Set<String> retired = new HashSet<>();
                if (p.has("retiredAll") && p.get("retiredAll").getAsBoolean()) retired.addAll(tiers.keySet());
                if (p.has("retiredModes")) for (JsonElement m : p.getAsJsonArray("retiredModes")) retired.add(m.getAsString());
                if (!ids.isEmpty() && !tiers.isEmpty()) out.add(new Entry(name, ids, tiers, retired));
            } catch (RuntimeException bad) { /* one odd entry never hides everybody else */ }
        }
        return out;
    }
    static UUID uuid(String s) {
        String h = s.replace("-", "").toLowerCase(Locale.ROOT);
        if (!HEX.matcher(h).matches()) return null;
        return new UUID(Long.parseUnsignedLong(h.substring(0, 16), 16), Long.parseUnsignedLong(h.substring(16), 16));
    }
    /** The best tier: from this kit when asked for one, otherwise across every gamemode. */
    public static Map.Entry<String, String> best(Entry e, String kit) {
        if (kit != null) { String t = e.tiers.get(kit); return t == null ? null : Map.entry(kit, t); }
        return e.tiers.entrySet().stream().min(Comparator.comparingInt(t -> Elo.TIERS.indexOf(t.getValue()))).orElse(null);
    }
}
