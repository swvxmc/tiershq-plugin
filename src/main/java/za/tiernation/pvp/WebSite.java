package za.tiernation.pvp;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The TiersHQ website, served by the plugin itself: the page, plus live leaderboards, player stats and training records.
 * The data is gathered on the server thread every few seconds, so the web threads never touch live game data.
 */
final class WebSite {
    /** Tier points per rank, LT5 up to HT1. */
    static final int[] POINTS = {1, 2, 2, 3, 4, 4, 6, 8, 10, 16, 20, 25, 40, 50, 60};
    private final TierNationPvP plugin; private HttpServer server; private final Gson gson = new Gson();
    private volatile String summary = "{}", boards = "{}", training = "{}"; private volatile Map<String, String> players = Map.of();

    WebSite(TierNationPvP plugin) { this.plugin = plugin; }

    void start() {
        if (!plugin.getConfig().getBoolean("site.enabled", true)) return;
        int port = plugin.getConfig().getInt("site.port", 8080);
        try {
            System.setProperty("java.awt.headless", "true"); server = HttpServer.create(new InetSocketAddress(port), 0); server.setExecutor(Executors.newFixedThreadPool(4));
            server.createContext("/", this::handle); server.start();
            plugin.getLogger().info("Website on port " + port + ": http://localhost:" + port);
        } catch (IOException e) { plugin.getLogger().warning("The website could not start on port " + port + ": " + e.getMessage()); return; }
        Bukkit.getScheduler().runTaskTimer(plugin, this::refresh, 20, 20 * 5);
    }
    void stop() { if (server != null) server.stop(0); }

    /** On the server thread: take a snapshot of everything the site shows. */
    private void refresh() {
        Map<String, Object> s = new LinkedHashMap<>();
        List<String> online = new ArrayList<>(); for (Player p : Bukkit.getOnlinePlayers()) if (!p.hasMetadata("NPC")) online.add(plugin.auth.realName(p));
        s.put("online", online.size()); s.put("max", Bukkit.getMaxPlayers()); s.put("players", online);
        s.put("address", plugin.getConfig().getString("address", "tiershq.duckdns.org"));
        s.put("discord", plugin.getConfig().getString("site.discord", ""));
        List<Map<String, Object>> modes = new ArrayList<>();
        for (Kits.Mode m : Kits.MODES.values()) modes.add(Map.of("name", m.name(), "icon", m.icon().getKey().getKey(), "sub", m.sub() || m.draft()));
        s.put("modes", modes); s.put("ranks", Elo.RANKS);
        Map<String, String> skins = new HashMap<>(); for (var p : plugin.profiles.all().values()) if (p.name != null && p.skin != null && !p.skin.isBlank()) skins.put(p.name.toLowerCase(Locale.ROOT), p.skin); s.put("skins", skins); // whose skin each player wears (/skin)
        Map<String, String> colours = new LinkedHashMap<>(); for (String r : Elo.RANKS) colours.put(r, Ui.tierColor(r).asHexString()); s.put("colours", colours);
        int total = 0; for (var p : plugin.profiles.all().values()) if (p.ratings.values().stream().anyMatch(r -> r.played() > 0)) total++; s.put("rankedPlayers", total);
        summary = gson.toJson(s);

        Map<String, Object> b = new LinkedHashMap<>();
        for (Kits.Mode m : Kits.MODES.values()) {
            List<Map<String, Object>> rows = new ArrayList<>();
            for (var e : plugin.profiles.ranked(m.name(), 50)) { var r = e.getValue().ratings.get(m.name()); if (r == null) continue;
                rows.add(Map.of("name", e.getValue().name, "elo", r.elo, "rank", Elo.rank(r.elo), "wins", r.wins, "losses", r.losses)); }
            b.put(m.name(), rows);
        }
        // The overall ladder: tier points added up across every gamemode, like PvPHQ.
        List<Map<String, Object>> overall = new ArrayList<>();
        for (var p : plugin.profiles.all().values()) {
            int pts = 0, w = 0, l = 0; List<Map<String, Object>> badges = new ArrayList<>();
            for (var r : p.ratings.entrySet()) { var v = r.getValue(); if (v.played() == 0) continue; w += v.wins; l += v.losses; if (v.counted() < Elo.PLACEMENTS || !Kits.MODES.containsKey(r.getKey())) continue; String rank = Elo.rank(v.elo); pts += POINTS[Elo.RANKS.indexOf(rank)]; badges.add(Map.of("mode", r.getKey(), "icon", Kits.MODES.get(r.getKey()).icon().getKey().getKey(), "rank", rank, "i", Elo.RANKS.indexOf(rank))); }
            if (w + l == 0) continue; badges.sort((x, y) -> (Integer) y.get("i") - (Integer) x.get("i"));
            overall.add(Map.of("name", p.name, "points", pts, "wins", w, "losses", l, "badges", badges));
        }
        overall.sort((x, y) -> (Integer) y.get("points") != (Integer) x.get("points") ? (Integer) y.get("points") - (Integer) x.get("points") : (Integer) y.get("wins") - (Integer) x.get("wins"));
        b.put("Overall", overall.subList(0, Math.min(100, overall.size())));
        boards = gson.toJson(b);

        String today = java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg")).toString();
        Map<String, Object> t = new LinkedHashMap<>();
        for (Training.Mode mode : Training.Mode.values()) for (int lv = 0; lv < 3; lv++) {
            String key = mode.name() + ":" + lv; List<Map<String, Object>> day = new ArrayList<>(), all = new ArrayList<>();
            for (var p : plugin.profiles.all().values()) { var best = p.drills.get(key); if (best == null) continue; if (best.all > 0) all.add(Map.of("name", p.name, "score", best.all)); if (today.equals(best.on) && best.day > 0) day.add(Map.of("name", p.name, "score", best.day)); }
            Comparator<Map<String, Object>> by = (x, y) -> Double.compare((Double) y.get("score"), (Double) x.get("score"));
            day.sort(by); all.sort(by);
            if (!all.isEmpty()) t.put(key, Map.of("drill", mode.title, "category", mode.category(), "level", Training.LEVELS[lv], "race", mode == Training.Mode.RACE, "daily", day.subList(0, Math.min(10, day.size())), "all", all.subList(0, Math.min(10, all.size()))));
        }
        training = gson.toJson(t);

        Map<String, String> ps = new HashMap<>();
        for (var e : plugin.profiles.all().entrySet()) {
            var p = e.getValue(); if (p.name == null || p.name.equals("?")) continue;
            Map<String, Object> o = new LinkedHashMap<>(); o.put("name", p.name); o.put("skin", p.skin == null || p.skin.isBlank() ? p.name : p.skin); o.put("role", p.role); o.put("online", online.contains(p.name));
            Map<String, Object> rs = new LinkedHashMap<>(); for (var r : p.ratings.entrySet()) if (r.getValue().played() > 0) rs.put(r.getKey(), Map.of("elo", r.getValue().elo, "rank", r.getValue().counted() < Elo.PLACEMENTS ? "Placing" : Elo.rank(r.getValue().elo), "wins", r.getValue().wins, "losses", r.getValue().losses));
            o.put("ratings", rs);
            Map<String, Object> ffa = new LinkedHashMap<>(); for (var f : p.ffa.entrySet()) ffa.put(f.getKey(), Map.of("kills", f.getValue().kills, "deaths", f.getValue().deaths, "best", f.getValue().best)); o.put("ffa", ffa);
            ps.put(p.name.toLowerCase(Locale.ROOT), gson.toJson(o));
        }
        players = ps;
    }

    /**
     * For the TiersHQ Discord bot on the relay, behind a long secret from bot-secret.txt (wrong secret: a plain 404, after a pause).
     * GET  /bot/SECRET/file/NAME   one of the bot's files from plugins/TierNationPvP/bot (setup.sh, bundle.tgz, version), or "token" = discord-token.txt
     * GET  /bot/SECRET/role?name=X&role=media|mvp|vip|booster|tester|none   sets an in-game rank
     * GET  /bot/SECRET/online?name=X   whether a player is online (tournament check-ins)
     */
    private String botSecret() { try { return java.nio.file.Files.readString(plugin.getDataFolder().toPath().resolve("bot-secret.txt")).trim(); } catch (IOException e) { return null; } }
    private void bot(HttpExchange x, String path, String q) throws IOException {
        String[] part = path.split("/"); String secret = botSecret();
        if (secret == null || secret.length() < 24 || part.length < 4 || !java.security.MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8), part[2].getBytes(StandardCharsets.UTF_8))) {
            try { Thread.sleep(400); } catch (InterruptedException ignored) {} send(x, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8)); return; }
        var dir = plugin.getDataFolder().toPath();
        switch (part[3]) {
            case "file" -> {
                String name = part.length > 4 ? part[4] : "";
                var file = switch (name) { case "token" -> dir.resolve("discord-token.txt"); case "setup.sh", "bundle.tgz", "version" -> dir.resolve("bot").resolve(name); default -> null; };
                if (file == null || !java.nio.file.Files.isRegularFile(file)) { send(x, 404, "text/plain", "Missing".getBytes(StandardCharsets.UTF_8)); return; }
                send(x, 200, name.equals("bundle.tgz") ? "application/gzip" : "text/plain", java.nio.file.Files.readAllBytes(file));
            }
            case "role" -> {
                String name = param(q, "name"), role = param(q, "role");
                if (name.isEmpty() || !Set.of("media", "mvp", "vip", "vip+", "booster", "tester", "none").contains(role)) { send(x, 400, "text/plain", "Bad request".getBytes(StandardCharsets.UTF_8)); return; } // the bot can't hand out or take away staff ranks
                Bukkit.getScheduler().runTask(plugin, () -> { UUID id = plugin.profiles.find(name); String now = id == null ? null : plugin.profiles.of(id, null).role;
                    if (id == null) return;
                    plugin.roleCommand(Bukkit.getConsoleSender(), role.equals("none") ? new String[]{name, "remove", "booster"} : new String[]{name, role}); }); // ranks add up; "none" (a boost ended) only takes away Booster
                json(x, "{\"ok\":true}");
            }
            case "online" -> { String name = param(q, "name"); json(x, "{\"online\":" + (Bukkit.getPlayerExact(name) != null) + "}"); }
            default -> send(x, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
        }
    }
    private void handle(HttpExchange x) throws IOException {
        try (x) {
            String path = x.getRequestURI().getPath(), q = Optional.ofNullable(x.getRequestURI().getRawQuery()).orElse("");
            if (path.startsWith("/bot/")) { bot(x, path, q); return; }
            switch (path) {
                case "/", "/index.html" -> send(x, 200, "text/html; charset=utf-8", resource("web/index.html"));
                case "/logo.png" -> send(x, 200, "image/png", resource("web/logo.png"));
                case "/api/summary" -> json(x, summary);
                case "/api/leaderboards" -> json(x, boards);
                case "/api/training" -> json(x, training);
                case "/api/matches" -> { String m = param(q, "mode"); json(x, gson.toJson(plugin.matchLog.recent(m.isEmpty() || !Kits.MODES.containsKey(m) ? null : m, 100))); }
                case "/api/player" -> { String name = param(q, "name").toLowerCase(Locale.ROOT); String p = players.get(name); if (p == null) json(x, 404, "{\"error\":\"not found\"}"); else json(x, p); }
                case "/api/search" -> { String part = param(q, "q").toLowerCase(Locale.ROOT); List<String> hits = new ArrayList<>(); if (part.length() >= 2) for (String n : players.keySet()) if (n.contains(part) && hits.size() < 8) hits.add(gson.fromJson(players.get(n), Map.class).get("name").toString()); json(x, gson.toJson(hits)); }
                default -> {
                    if (path.startsWith("/head/")) { head(x, URLDecoder.decode(path.substring(6), StandardCharsets.UTF_8).replace(".png", ""), param(q, "s")); return; }
                    String mode = path.startsWith("/modes/") && path.endsWith(".png") ? URLDecoder.decode(path.substring(7, path.length() - 4), StandardCharsets.UTF_8) : null;
                    if (mode != null && Kits.MODES.containsKey(mode)) { x.getResponseHeaders().set("Cache-Control", "max-age=86400"); send(x, 200, "image/png", resource("web/modes/" + mode + ".png")); } // only real gamemode names: no path tricks
                    else send(x, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8)); }
            }
        } catch (RuntimeException e) { plugin.getLogger().fine("Website: " + e); }
    }
    // Player heads drawn from the skin each player wears in game, so they match (cracked players, /skin, everything).
    private final java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(5)).followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build();
    private final Map<String, byte[]> skinPngs = Collections.synchronizedMap(new LinkedHashMap<>(64, 0.75f, true) { protected boolean removeEldestEntry(Map.Entry<String, byte[]> e) { return size() > 400; } });
    private final Map<String, Object[]> headCache = new java.util.concurrent.ConcurrentHashMap<>(); // name|size -> {png, time}
    private void head(HttpExchange x, String name, String sizeParam) throws IOException {
        if (!name.matches("[A-Za-z0-9_]{1,16}")) { send(x, 404, "text/plain", new byte[0]); return; }
        int size = 32; try { size = Math.max(8, Math.min(256, Integer.parseInt(sizeParam))); } catch (NumberFormatException ignored) {}
        String key = name.toLowerCase(Locale.ROOT) + "|" + size; Object[] c = headCache.get(key);
        byte[] png = c != null && System.currentTimeMillis() - (long) c[1] < 600_000 ? (byte[]) c[0] : null;
        if (png == null) {
            String url = skinUrl(name);
            byte[] skin = url == null ? null : skinPngs.get(url);
            if (url != null && skin == null) try { var r = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(java.time.Duration.ofSeconds(6)).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray()); if (r.statusCode() == 200) { skin = r.body(); skinPngs.put(url, skin); } } catch (Exception e) { plugin.getLogger().fine("Skin fetch: " + e.getMessage()); }
            png = render(skin, size);
            if (png == null) { x.getResponseHeaders().set("Location", "https://mc-heads.net/avatar/MHF_Steve/" + size); send(x, 302, "text/plain", new byte[0]); return; }
            headCache.put(key, new Object[]{png, System.currentTimeMillis()});
        }
        x.getResponseHeaders().set("Cache-Control", "max-age=600"); send(x, 200, "image/png", png);
    }
    /** Online: the skin they have on right now. Otherwise the one they last wore, then the premium account they picked with /skin or their own name. */
    private String skinUrl(String name) {
        try {
            Player on = Bukkit.getPlayerExact(name);
            if (on != null) for (var pr : on.getPlayerProfile().getProperties()) if ("textures".equals(pr.getName())) { String u = Skins.url(pr.getValue()); if (u != null) return u; }
            Profiles.Profile best = null; for (var p : plugin.profiles.all().values()) if (name.equalsIgnoreCase(p.name) && (best == null || p.tex != null)) best = p;
            if (best != null && best.tex != null) return best.tex;
            return plugin.skins.urlOf(best != null && best.skin != null && !best.skin.isBlank() ? best.skin : name);
        } catch (RuntimeException e) { return null; }
    }
    private static byte[] render(byte[] skin, int size) {
        if (skin == null) return null;
        try {
            var img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(skin)); if (img == null || img.getWidth() < 64) return null;
            int k = img.getWidth() / 64; var out = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            var g = out.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(img, 0, 0, size, size, 8 * k, 8 * k, 16 * k, 16 * k, null); // face
            g.drawImage(img, 0, 0, size, size, 40 * k, 8 * k, 48 * k, 16 * k, null); // hat layer
            g.dispose(); var bo = new java.io.ByteArrayOutputStream(); javax.imageio.ImageIO.write(out, "png", bo); return bo.toByteArray();
        } catch (Exception e) { return null; }
    }
    private static String param(String q, String key) { for (String kv : q.split("&")) { int i = kv.indexOf('='); if (i > 0 && kv.substring(0, i).equals(key)) return URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8); } return ""; }
    private byte[] resource(String name) throws IOException { try (InputStream in = plugin.getResource(name)) { return in == null ? new byte[0] : in.readAllBytes(); } }
    private void json(HttpExchange x, String body) throws IOException { json(x, 200, body); }
    private void json(HttpExchange x, int code, String body) throws IOException { x.getResponseHeaders().set("Cache-Control", "no-store"); send(x, code, "application/json; charset=utf-8", body.getBytes(StandardCharsets.UTF_8)); }
    private static void send(HttpExchange x, int code, String type, byte[] body) throws IOException { x.getResponseHeaders().set("Content-Type", type); x.sendResponseHeaders(code, body.length); x.getResponseBody().write(body); }
}
