package za.tiernation.pvp;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.file.*;
import java.util.*;

/** The last few hundred 1v1 results, for the website's Matches page. Kept in matches.json. */
final class MatchLog {
    record Entry(String kit, boolean ranked, String red, String blue, int redScore, int blueScore, int redElo, int blueElo, int redChange, int blueChange, long time) {}
    private static final int KEEP = 500;
    private final Path file; private final Gson gson = new Gson(); private final Deque<Entry> entries = new ArrayDeque<>();

    MatchLog(Path file) {
        this.file = file;
        try { if (Files.exists(file)) { List<Entry> l = gson.fromJson(Files.readString(file), new TypeToken<List<Entry>>() {}.getType()); if (l != null) entries.addAll(l); } } catch (Exception ignored) {}
    }
    synchronized void add(Entry e) { entries.addFirst(e); while (entries.size() > KEEP) entries.removeLast(); String json = gson.toJson(new ArrayList<>(entries)); Thread.startVirtualThread(() -> { try { Files.writeString(file, json); } catch (Exception ignored) {} }); }
    /** Head-to-head between two names over the kept matches: {a's wins, b's wins}. */
    synchronized int[] record(String a, String b) { int[] r = new int[2]; for (Entry e : entries) { boolean ab = e.red().equalsIgnoreCase(a) && e.blue().equalsIgnoreCase(b), ba = e.red().equalsIgnoreCase(b) && e.blue().equalsIgnoreCase(a); if (!ab && !ba || e.redScore() == e.blueScore()) continue; boolean redWon = e.redScore() > e.blueScore(); if (ab == redWon) r[0]++; else r[1]++; } return r; }
    synchronized List<Entry> recent(String kit, int limit) { List<Entry> out = new ArrayList<>(); for (Entry e : entries) { if (kit != null && !kit.equals(e.kit())) continue; out.add(e); if (out.size() >= limit) break; } return out; }
}
