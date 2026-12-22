package za.tiernation.pvp;

import java.util.*;

/** One queue per kit and type. Pairs the closest ratings; the allowed gap grows the longer someone waits. */
public final class Matchmaker {
    public record Entry(UUID id, int elo, long since) {}
    public record Pair(String queue, UUID a, UUID b) {}
    private final Map<String, List<Entry>> queues = new LinkedHashMap<>();

    public static String key(String kit, boolean ranked) { return (ranked ? "R:" : "C:") + kit; }

    public void join(String queue, UUID id, int elo, long now) {
        leave(id);
        queues.computeIfAbsent(queue, k -> new ArrayList<>()).add(new Entry(id, elo, now));
    }
    public boolean leave(UUID id) { boolean any = false; for (var q : queues.values()) any |= q.removeIf(e -> e.id.equals(id)); return any; }
    public String queueOf(UUID id) { for (var q : queues.entrySet()) for (Entry e : q.getValue()) if (e.id.equals(id)) return q.getKey(); return null; }
    public Entry entry(UUID id) { for (var q : queues.values()) for (Entry e : q) if (e.id.equals(id)) return e; return null; }
    public int size(String queue) { return queues.getOrDefault(queue, List.of()).size(); }

    /** 150 Elo at first, 10 more per second, and anyone after a minute. Casual ignores rating. */
    static int window(long waitedMs) { return waitedMs >= 60_000 ? Integer.MAX_VALUE : 150 + (int) (waitedMs / 1000) * 10; }

    public List<Pair> pairUp(long now) {
        List<Pair> out = new ArrayList<>();
        for (var q : queues.entrySet()) {
            List<Entry> list = q.getValue();
            boolean ranked = q.getKey().startsWith("R:");
            boolean again = true;
            while (again && list.size() > 1) {
                again = false;
                Entry first = null, second = null; int best = Integer.MAX_VALUE;
                for (int i = 0; i < list.size(); i++) for (int j = i + 1; j < list.size(); j++) {
                    Entry a = list.get(i), b = list.get(j);
                    int gap = ranked ? Math.abs(a.elo - b.elo) : 0;
                    int allowed = Math.max(window(now - a.since), window(now - b.since));
                    if ((!ranked || gap <= allowed) && gap < best) { best = gap; first = a; second = b; }
                }
                if (first != null) { list.remove(first); list.remove(second); out.add(new Pair(q.getKey(), first.id, second.id)); again = true; }
            }
        }
        return out;
    }
}
