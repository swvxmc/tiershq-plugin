package za.tiernation.pvp;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** Ratings, records and drill bests, plus the list of members whose website tier is shown. */
public final class Profiles {
    public static final class Rating { public int elo = Elo.START, wins, losses, streak; /** Insight: the tier your play looks like (rank index, -1 = not graded yet) */ public double insight = -1; public int insightGames; public Map<String, Double> insightStats; /** set by staff with /setrank: counts as placed */ public boolean placed; /** the tier staff gave with /setrank (e.g. after a tier test), or null */ public String staffTier; public int played() { return wins + losses; } /** games for placement purposes */ public int counted() { return placed ? Math.max(played(), Elo.PLACEMENTS + 1) : played(); } }
    public static final class Best { public double all, day; public String on = ""; }
    public static final class Profile { public String name = "?"; public Map<String, Rating> ratings = new HashMap<>(); public Map<String, Best> drills = new HashMap<>(); public Settings settings = new Settings();
        public String role; /** every rank they have (role is the highest, kept for older code and the website) */ public Set<String> roles; /** rainbow trims: the colours it cycles through (null = the server default), how fast (0 slow .. 3 fastest) and whether it runs down the armor as a wave */ public List<String> rainbowColors; public int rainbowSpeed = 1; public boolean rainbowWave = true; public String nick; public String skin; /** achievements unlocked (ids) */ public Set<String> achievements = new HashSet<>(); /** skin picture you last wore (textures.minecraft.net), for the website */ public String tex; /** jail: until this time (ms), -1 for good, 0 not jailed */ public long jailUntil; public String jailReason; /** kits a tier test was offered for */ public Set<String> tests = new HashSet<>(); /** armour piece to "pattern:material" */ public Map<String, String> trims = new HashMap<>(); /** trims: one set for every kit, or each kit its own (kitTrims, falling back to trims) */ /** automute */ public long muteUntil; public int muteOffenses; public boolean trimsPerKit; public Map<String, Map<String, String>> kitTrims = new HashMap<>(); /** kit to: which kit slot sits in each inventory slot, -1 for none */ public Map<String, int[]> layouts = new HashMap<>(); public Map<String, Ffa> ffa = new HashMap<>(); public Set<UUID> friends = new LinkedHashSet<>();
        public Settings settings() { return settings == null ? settings = new Settings() : settings; } }
    /** What a player picked in the settings menu. */
    public static final class Settings { /** death sound you play when you get a kill (Match.DEATH_SOUNDS) */ public int deathSound; /** tier tag above the name instead of in front of it */ public boolean tagAbove; public boolean pings = true, duels = true, spectators = true, requeue = false, lobbyPlayers = true, tag = true, sidebar = true, fly = false, crystalFast = true, windBoost = true, /** spawn wind charges, elytra and rockets (for the ranks that get them) */ toys = true; /** gamemode whose tier your tag shows, or null for your best */ public String tagKit; public int time = 0, speed = 0; /** friend requests on; party invites and messages: 0 anyone, 1 friends, 2 nobody */ public boolean friendRequests = true, queueAlerts = true; public int partyInvites = 0, messages = 0; }
    public static final class Ffa { public int kills, deaths, best; }
    private static final class Data { Map<UUID, Profile> players = new HashMap<>(); Map<UUID, String> allowed = new LinkedHashMap<>(); }
    private static final ZoneId ZA = ZoneId.of("Africa/Johannesburg");
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Path file; private Data data = new Data(); private boolean dirty;
    private final Object writing = new Object();

    public Profiles(Path file) throws IOException {
        this.file = file;
        // An unreadable file stops the plugin instead of quietly starting everyone at zero.
        if (Files.exists(file)) { Data read = gson.fromJson(Files.readString(file), new TypeToken<Data>() {}.getType()); if (read != null) data = read; }
        if (data.players == null) data.players = new HashMap<>(); if (data.allowed == null) data.allowed = new LinkedHashMap<>();
    }
    public Profile of(UUID id, String name) { Profile p = data.players.computeIfAbsent(id, k -> new Profile()); if (name != null && !name.equals(p.name) && !name.equals(p.nick)) { p.name = name; dirty = true; } return p; }
    public Rating rating(UUID id, String name, String kit, String siteTier) {
        Rating r = of(id, name).ratings.computeIfAbsent(kit, k -> new Rating());
        if (r.played() == 0 && !r.placed) r.elo = Elo.seed(siteTier); // the website tier only decides where you start
        return r;
    }
    /** All of a player's ranks, best first. */
    public static List<Role> roles(Profile p) {
        Set<Role> out = new TreeSet<>(); Role main = Role.of(p.role); if (main != null) out.add(main);
        if (p.roles != null) for (String r : p.roles) { Role x = Role.of(r); if (x != null) out.add(x); } return new ArrayList<>(out);
    }
    /** Saves a set of ranks: role becomes the best of them. */
    public static void setRoles(Profile p, Collection<Role> rs) { List<Role> l = new ArrayList<>(new TreeSet<>(rs)); p.roles = new LinkedHashSet<>(l.stream().map(Role::id).toList()); p.role = l.isEmpty() ? null : l.get(0).id(); if (p.roles.isEmpty()) p.roles = null; }
    public UUID find(String name) { return data.players.entrySet().stream().filter(e -> e.getValue().name.equalsIgnoreCase(name)).map(Map.Entry::getKey).findFirst().orElse(null); }
    public void touch() { dirty = true; }
    public Map<UUID, Profile> all() { return data.players; }
    /** Cracked server: a name played before on a premium account keeps its stats under the new offline id, if the new id has none yet. */
    public void adopt(UUID now, String name) {
        UUID old = data.players.entrySet().stream().filter(e -> !e.getKey().equals(now) && name.equalsIgnoreCase(e.getValue().name)).map(Map.Entry::getKey).findFirst().orElse(null);
        if (old == null) return; Profile mine = data.players.get(now);
        if (mine != null && !mine.ratings.isEmpty()) return;
        data.players.put(now, data.players.remove(old)); String a = data.allowed.remove(old); if (a != null) data.allowed.put(now, a); dirty = true;
    }
    public Map<UUID, String> allowed() { return data.allowed; }
    public List<Map.Entry<UUID, Profile>> ranked(String kit, int n) {
        return data.players.entrySet().stream().filter(e -> e.getValue().ratings.containsKey(kit) && e.getValue().ratings.get(kit).played() > 0)
            .sorted(Comparator.comparingInt((Map.Entry<UUID, Profile> e) -> e.getValue().ratings.get(kit).elo).reversed()).limit(n).toList();
    }
    public List<Map.Entry<UUID, Profile>> killers(String kit, int n) {
        return data.players.entrySet().stream().filter(e -> e.getValue().ffa != null && e.getValue().ffa.containsKey(kit) && e.getValue().ffa.get(kit).kills > 0)
            .sorted(Comparator.comparingInt((Map.Entry<UUID, Profile> e) -> e.getValue().ffa.get(kit).kills).reversed()).limit(n).toList();
    }
    public List<Profile> top(String kit, int n) {
        return data.players.values().stream().filter(p -> p.ratings.containsKey(kit) && p.ratings.get(kit).played() > 0)
            .sorted(Comparator.comparingInt((Profile p) -> p.ratings.get(kit).elo).reversed()).limit(n).toList();
    }
    /** Saves a drill score. Returns 2 for a new all-time best, 1 for today's best, 0 otherwise. */
    public int drill(UUID id, String name, String key, double score) {
        Best b = of(id, name).drills.computeIfAbsent(key, k -> new Best());
        String today = LocalDate.now(ZA).toString();
        if (!today.equals(b.on)) { b.on = today; b.day = 0; }
        dirty = true;
        int result = score > b.all ? 2 : score > b.day ? 1 : 0;
        b.all = Math.max(b.all, score); b.day = Math.max(b.day, score);
        return result;
    }
    /** Turns the data into text on the main thread; run the returned task anywhere. Null when nothing changed. */
    /** /resetranks: ranked Elo, wins, losses and placement back to the start (Insight skill data is kept). who = null: everyone; kit = null: every gamemode. */
    public int resetRatings(UUID who, String kit) {
        int n = 0;
        for (var e : data.players.entrySet()) { if (who != null && !who.equals(e.getKey())) continue;
            for (var r : e.getValue().ratings.entrySet()) { if (kit != null && !kit.equals(r.getKey())) continue; Rating x = r.getValue(); x.elo = Elo.START; x.wins = 0; x.losses = 0; x.streak = 0; x.placed = false; n++; } }
        if (n > 0) touch(); return n;
    }
    public Runnable save() {
        if (!dirty) return null;
        dirty = false; String text = gson.toJson(data);
        return () -> { synchronized (writing) { try {
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp"); Files.writeString(tmp, text);
            if (Files.exists(file)) Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { throw new java.io.UncheckedIOException(e); } } };
    }
}
