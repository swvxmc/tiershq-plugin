package za.tiernation.pvp;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.generator.*;
import za.tiernation.pvp.ArenaShape.Theme;

/** The world that holds the lobby and every arena. Slot 0 is the lobby; each other slot is one arena, 384 blocks apart. */
public final class ArenaWorld {
    static final int SPACING = 448, FLOOR = 64, RANKED_SLOTS = 140, DOJO_SLOTS = 80, // the first set: 10 of every match map and 80 training rooms
        MORE_RANKED = 140, MORE_DOJO = 80, NEW_MAPS = 40, TOTAL = RANKED_SLOTS + DOJO_SLOTS + MORE_RANKED + MORE_DOJO + NEW_MAPS; // NEW_MAPS: 20 Mushroom Arenas and 20 Grass Arenas, after everything else // added after them for launch (so the first set never moves): 20 of every map, 160 training rooms
    /** Training room slots: the second block of the first set, and the last block. */
    static boolean dojoSlot(int s) { int old = TOTAL - NEW_MAPS; return s > RANKED_SLOTS && s <= RANKED_SLOTS + DOJO_SLOTS || s > RANKED_SLOTS + DOJO_SLOTS + MORE_RANKED && s <= old; }
    public final World world;
    private final BitSet used = new BitSet(); private final Random random = new Random();

    /** Raise this whenever the shapes change, so old saved chunks are never mixed with new maps. */
    private static final int MAPS = 27; // 23: PvPHQ Christmas spawn; 24: Castle Court; 25: HQ Stadium, arenas 448 apart; 26: Castle Court remade; 27: the real Castle Court // 21: deep layered ground under every arena; 22: 200 arenas

    public ArenaWorld(String name) {
        world = new WorldCreator(name + "_v" + MAPS).generator(new Generator()).generateStructures(false).createWorld();
        if (world == null) throw new IllegalStateException("could not create world " + name);
        world.setAutoSave(false); world.setTime(6000); world.setStorm(false); world.setThundering(false); world.setClearWeatherDuration(Integer.MAX_VALUE); world.setDifficulty(Difficulty.NORMAL);
        world.setGameRule(GameRules.ADVANCE_TIME, false); world.setGameRule(GameRules.ADVANCE_WEATHER, false); world.setGameRule(GameRules.SPAWN_MOBS, false);
        world.setGameRule(GameRules.RANDOM_TICK_SPEED, 0); world.setGameRule(GameRules.SHOW_ADVANCEMENT_MESSAGES, false);
        world.setGameRule(GameRules.IMMEDIATE_RESPAWN, true); world.setGameRule(GameRules.SHOW_DEATH_MESSAGES, false); world.setGameRule(GameRules.SPAWN_WANDERING_TRADERS, false);
        world.setSpawnLocation(lobby());
        used.set(0);
    }
    /** Block data from a shape name like "IRON_CHAIN[axis=x]" or "STONE"; null is air. */
    static org.bukkit.block.data.BlockData data(String name) { return name == null ? Material.AIR.createBlockData() : name.indexOf('[') >= 0 ? Bukkit.createBlockData("minecraft:" + name.toLowerCase(java.util.Locale.ROOT)) : Material.valueOf(name).createBlockData(); }
    private static org.bukkit.plugin.Plugin plugin() { return org.bukkit.plugin.java.JavaPlugin.getProvidingPlugin(ArenaWorld.class); }
    static Theme theme(int slot) { if (slot == 0) return Theme.LOBBY; if (dojoSlot(slot)) return Theme.DOJO; if (slot > TOTAL - NEW_MAPS) return (slot - (TOTAL - NEW_MAPS) - 1) % 2 == 0 ? Theme.MUSHROOM : Theme.GRASSLAND; int i = slot <= RANKED_SLOTS ? slot - 1 : slot - DOJO_SLOTS - 1; return Theme.values()[i % Theme.FIRST_CYCLE]; }
    static int centreX(int slot) { return (slot % 8) * SPACING; }
    static int centreZ(int slot) { return (slot / 8) * SPACING; }
    static int slotAt(int x, int z) { int cx = Math.floorDiv(x + SPACING / 2, SPACING), cz = Math.floorDiv(z + SPACING / 2, SPACING); int s = cz * 8 + cx; return cx < 0 || cx > 7 || cz < 0 || s > TOTAL ? -1 : s; }

    public Location lobby() { return SpawnData.present() ? new Location(world, SpawnData.SPAWN_X, FLOOR + SpawnData.SPAWN_Y, SpawnData.SPAWN_Z, SpawnData.SPAWN_YAW, SpawnData.SPAWN_PITCH) : new Location(world, 0.5, FLOOR + 1, -24.5, 0, 0); }
    /**
     * Builds every arena ahead of time, a few chunks at a time in the background, so nobody's match waits on map generation.
     * Built chunks are saved to disk, so this only does real work the first time; after that it just checks and finishes.
     */
    public void prebuild(org.bukkit.plugin.Plugin plugin) {
        java.io.File done = new java.io.File(plugin.getDataFolder(), "arenas-built-v" + MAPS + "-" + TOTAL);
        if (done.exists()) { plugin.getLogger().info("All " + TOTAL + " arenas are ready."); return; }
        // Progress is saved as it goes, so a restart carries on where it stopped (re-opening built chunks makes the server save them all again).
        java.io.File saved = new java.io.File(plugin.getDataFolder(), "arenas-progress-v" + MAPS + "-" + TOTAL); int from = 1;
        try { if (saved.exists()) from = Integer.parseInt(java.nio.file.Files.readString(saved.toPath()).trim()) + 1; } catch (Exception ignored) {}
        java.util.ArrayDeque<long[]> todo = new java.util.ArrayDeque<>(); int[] left = new int[TOTAL + 2];
        for (int slot = from; slot <= TOTAL; slot++) {
            Theme t = theme(slot); int r = (t == Theme.STADIUM ? ArenaShape.STADIUM_OUTER : ArenaShape.radius(t) + 4) + 8, cx = centreX(slot), cz = centreZ(slot);
            for (int x = (cx - r) >> 4; x <= (cx + r) >> 4; x++) for (int z = (cz - r) >> 4; z <= (cz + r) >> 4; z++) { todo.add(new long[]{x, z, slot}); left[slot]++; }
        }
        int[] next = {from};
        if (from > 1) plugin.getLogger().info("Arenas 1 to " + (from - 1) + " were built before: carrying on from arena " + from + ".");
        int total = todo.size(); int[] inFlight = {0}, done2 = {0}; long start = System.currentTimeMillis();
        plugin.getLogger().info("Building " + TOTAL + " arenas (" + total + " chunks) in the background. This happens once.");
        // only async loads (never isChunkGenerated, which waits on the disk on the server thread and froze it), a few at a time, paused while busy
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (Bukkit.getAverageTickTime() > 30) return;
            while (inFlight[0] < 4 && !todo.isEmpty()) { long[] c = todo.poll(); inFlight[0]++; world.getChunkAtAsync((int) c[0], (int) c[1], true).whenComplete((ch, err) -> Bukkit.getScheduler().runTask(plugin, () -> { inFlight[0]--; done2[0]++; left[(int) c[2]]--;
                int before = next[0]; while (next[0] <= TOTAL && left[next[0]] <= 0) next[0]++;
                if (next[0] != before && (next[0] % 5 == 0 || next[0] > TOTAL)) try { java.nio.file.Files.writeString(saved.toPath(), String.valueOf(next[0] - 1)); } catch (java.io.IOException ignored) {} })); }
            if (done2[0] > 0 && done2[0] % 2000 == 0) plugin.getLogger().info("Arenas: " + done2[0] + " of " + total + " chunks built");
            if (todo.isEmpty() && inFlight[0] == 0) { task.cancel(); try { done.createNewFile(); } catch (java.io.IOException ignored) {}
                plugin.getLogger().info("All " + TOTAL + " arenas are built (" + (System.currentTimeMillis() - start) / 1000 + " s)."); }
        }, 200, 2);
    }

    /** A free arena, picked at random so matches move between maps. Null when everything is busy. */
    public Arena take(boolean dojo) { return take(dojo, null, null); }
    /** A free arena for this gamemode (null kit: any training room). want: that map, if it allows the gamemode. Maps made for the gamemode come first. */
    public Arena take(boolean dojo, Theme want, String kit) {
        if (want != null && kit != null && !want.allows(kit)) want = null;
        List<Integer> free = new ArrayList<>();
        for (int s = 1; s <= TOTAL; s++) if (dojoSlot(s) == dojo && !used.get(s) && (dojo || (want != null ? theme(s) == want : kit == null || theme(s).allows(kit)))) free.add(s);
        if (free.isEmpty()) return null;
        if (!dojo && want == null) {
            List<Integer> own = free.stream().filter(s -> theme(s).dedicated()).toList(); if (!own.isEmpty()) free = new ArrayList<>(own);
            if (kit != null && kit.endsWith("Mace")) { List<Integer> best = free.stream().filter(s -> theme(s) == Theme.HQ || theme(s) == Theme.CASTLE || theme(s) == Theme.MUSHROOM || theme(s) == Theme.GRASSLAND).toList(); if (!best.isEmpty()) free = new ArrayList<>(best); } // the mace gamemodes: HQ Stadium, Castle Court and the Mushroom and Grass Arenas first, the other mace maps only when both are busy
        }
        int slot = dojo ? free.get(0) : free.get(random.nextInt(free.size()));
        used.set(slot); return new Arena(slot);
    }

    /** One arena in use. Remembers every changed block so the map is perfect again for the next round. */
    public final class Arena {
        public final int slot; public final Theme theme; public final int x, z;
        public World world() { return world; }
        private final Map<Location, BlockData> changed = new LinkedHashMap<>();
        private final Set<Location> placed = new HashSet<>();
        /** True when this gamemode may damage the floor. */
        public boolean terrain;
        private Arena(int slot) { this.slot = slot; theme = theme(slot); x = centreX(slot); z = centreZ(slot); }
        public Location at(double dx, double dy, double dz, float yaw) { return new Location(world, x + dx, FLOOR + dy, z + dz, yaw, 0); }
        /** True on maps where you start behind a gate in the wall (no drop room). */
        public boolean gated() { return ArenaShape.gated(theme); }
        private ArenaShape.Gate gt() { return ArenaShape.gate(theme); }
        public Location pod(boolean red) { if (gated()) return at(ArenaShape.roomX(theme, red ? -1 : 1) + 0.5, gt().y0(), gt().roomZ() + 0.5, red ? -90 : 90); return at((red ? -1 : 1) * ArenaShape.podX(theme) + 0.5, ArenaShape.POD_Y + 1, 0.5, red ? -90 : 90); }
        public boolean inside(Location l) { return l.getWorld() == world && l.getY() > FLOOR + ArenaShape.MIN_Y && l.getY() < FLOOR + ArenaShape.MAX_Y + 25 && Math.hypot(l.getX() - x, l.getZ() - z) < ArenaShape.radius(theme) + 3; }
        private Location key(Block b) { return b.getLocation(); }
        /** Call before a block changes. */
        public void remember(Block b, BlockData before, boolean byPlayer) { changed.putIfAbsent(key(b), before); changedAt.putIfAbsent(key(b), System.currentTimeMillis()); if (byPlayer) placed.add(key(b)); }
        private final Map<Location, Long> changedAt = new HashMap<>();
        /** Puts back every block changed more than this long ago, except where someone is standing (FFA maps that get blown up). */
        public void regen(long olderThanMs) {
            long now = System.currentTimeMillis(); var it = changed.entrySet().iterator();
            while (it.hasNext()) { var e = it.next(); Long at = changedAt.get(e.getKey()); if (at == null || now - at < olderThanMs) continue;
                Location c = e.getKey().clone().add(0.5, 0.5, 0.5); boolean busy = false; for (Player p : world.getPlayers()) { Location l = p.getLocation(); if (Math.abs(l.getX() - c.getX()) < 1.3 && Math.abs(l.getZ() - c.getZ()) < 1.3 && c.getY() > l.getY() - 1.2 && c.getY() < l.getY() + 2.6) { busy = true; break; } }
                if (busy) continue; e.getKey().getBlock().setBlockData(e.getValue(), false); it.remove(); changedAt.remove(e.getKey()); placed.remove(e.getKey()); }
        }
        public boolean wasPlaced(Block b) { return placed.contains(key(b)); }
        private final List<org.bukkit.entity.BlockDisplay> doors = new ArrayList<>();
        /** Puts the solid floor back (or takes it away) under both drop rooms. */
        public void dropFloor(boolean open) {
            if (theme.ordinal() >= Theme.RANKED_COUNT || gated()) return;
            if (!open) { for (var d : doors) d.remove(); doors.clear(); }
            Material m = open ? Material.AIR : Material.valueOf(ArenaShape.FLOOR_BLOCK);
            for (int side = -1; side <= 1; side += 2) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                world.getBlockAt(x + side * ArenaShape.podX(theme) + dx, FLOOR + ArenaShape.POD_Y, z + dz).setType(m, false);
        }
        /** The cages vanish a moment after the drop, with a puff of smoke, and come back for the next round. */
        public void cages(boolean on) {
            if (theme.ordinal() >= Theme.RANKED_COUNT || gated()) return; int px = ArenaShape.podX(theme);
            for (int side = -1; side <= 1; side += 2) {
                for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -3; dy <= 12; dy++) {
                    int lx = side * px + dx, ly = ArenaShape.POD_Y + dy; Block b = world.getBlockAt(x + lx, FLOOR + ly, z + dz);
                    // Taking the cage away clears its whole space up in the sky, so nothing of an older cage design is ever left behind.
                    // The whole cage space is cleared first, so a cage from an older design (in chunks made before an update) is always replaced by the current one.
                    if (ArenaShape.isPod(theme, lx, ly, dz) && on) b.setBlockData(data(ArenaShape.block(theme, lx, ly, dz)), false); else if (!b.getType().isAir()) b.setType(Material.AIR, false);
                }
                if (!on) { Location c = new Location(world, x + side * px + 0.5, FLOOR + ArenaShape.POD_Y + 3, z + 0.5);
                    world.spawnParticle(Particle.LARGE_SMOKE, c, 40, 1.6, 2.5, 1.6, 0.02); world.spawnParticle(Particle.ASH, c, 60, 2, 3, 2, 0); world.playSound(c, Sound.BLOCK_CHAIN_BREAK, 1.2f, 0.7f); world.playSound(c, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8f, 0.8f); }
            }
        }
        public void flashFloor(boolean last) {}
        /**
         * Ring 0: the floor splits down the middle and both halves swing down and away under you, like a pair of trapdoors.
         * The halves are display blocks rotating on hinges at the two sides; the real floor is gone at once so you drop.
         */
        public void shatter(int ring) {
            if (ring != 0 || theme.ordinal() >= Theme.RANKED_COUNT || gated()) return;
            var data = Bukkit.createBlockData(Material.valueOf(ArenaShape.FLOOR_BLOCK));
            for (int side = -1; side <= 1; side += 2) {
                double cx = x + side * ArenaShape.podX(theme) - 1, cz = z, top = FLOOR + ArenaShape.POD_Y + 1;
                for (int half = 0; half < 2; half++) {
                    boolean a = half == 0; // a: the half towards -z, hinged on its -z edge
                    Location hinge = new Location(world, cx, top, a ? cz - 1 : cz + 2);
                    var h = new org.joml.Vector3f(0, 1, a ? 0 : 1.5f);
                    float sign = a ? 1 : -1;
                    var d = world.spawn(hinge, org.bukkit.entity.BlockDisplay.class, b -> { b.setBlock(data); b.setPersistent(false); b.setTransformation(door(h, 0)); b.setInterpolationDuration(0); b.setTeleportDuration(0); });
                    doors.add(d);
                    Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (d.isValid()) { d.setInterpolationDelay(0); d.setInterpolationDuration(18); d.setTransformation(door(h, sign * 50)); } }, 2);
                    Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (d.isValid()) { d.setInterpolationDelay(0); d.setInterpolationDuration(18); d.setTransformation(door(h, sign * 92)); } }, 20);
                }
                Location c = new Location(world, cx + 0.5, top, cz + 0.5);
                world.playSound(c, Sound.BLOCK_IRON_TRAPDOOR_OPEN, 1.3f, 0.6f); world.playSound(c, Sound.BLOCK_PISTON_CONTRACT, 0.8f, 0.7f);
            }
            dropFloor(true);
            // The cage and the swung-open floor vanish together, in the same tick, once everyone has dropped clear.
            int built = cageRound; Bukkit.getScheduler().runTaskLater(plugin(), () -> { for (var d : doors) d.remove(); doors.clear(); if (cageRound == built) cages(false); }, 80); // not if a new round (or match) has put the cages back since // 4 s: the doors finish swinging and hang open a moment, then the cage goes
        }
        /** A 3 x 1 x 1.5 floor half turned by this many degrees about its hinge edge (which sits at the entity). */
        private static org.bukkit.util.Transformation door(org.joml.Vector3f hinge, float degrees) {
            var rot = new org.joml.Quaternionf().rotateX((float) Math.toRadians(degrees));
            var t = rot.transform(new org.joml.Vector3f(hinge)).negate();
            return new org.bukkit.util.Transformation(t, rot, new org.joml.Vector3f(3, 1, 1.5f), new org.joml.Quaternionf());
        }
        private void forFloor(java.util.function.BiConsumer<Block, Integer> run) { for (int side = -1; side <= 1; side += 2) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) run.accept(world.getBlockAt(x + side * ArenaShape.podX(theme) + dx, FLOOR + ArenaShape.POD_Y, z + dz), side); }
        private int cageRound;
        public void reset() {
            cageRound++;
            for (var e : changed.entrySet()) e.getKey().getBlock().setBlockData(e.getValue(), false);
            changed.clear(); placed.clear(); changedAt.clear();
            if (theme.ordinal() < Theme.RANKED_COUNT) { cages(true); dropFloor(false); }
            closeGates();
            for (Entity e : world.getNearbyEntities(at(0, 20, 0, 0), ArenaShape.radius(theme) + 8, 90, ArenaShape.radius(theme) + 8)) if (!(e instanceof Player)) e.remove();
        }
        public void release() { reset(); used.clear(slot); }
        /** The portcullis: real spruce fences filling each opening (5 x 5), down until the fight starts. */
        public void closeGates() {
            if (!gated()) return; gateRound++; for (var d : gateBars) d.remove(); gateBars.clear();
            for (int side = -1; side <= 1; side += 2) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -3; dy <= 12; dy++) { // drop rooms built before this map had gates
                Block b = world.getBlockAt(x + side * ArenaShape.podX(theme) + dx, FLOOR + ArenaShape.POD_Y + dy, z + dz); if (!b.getType().isAir()) b.setType(Material.AIR, false); }
            syncRooms(); fences(true);
        }
        /** The gate rooms exactly as the map has them (arenas built before a map got its rooms are fixed here). */
        private void syncBox(int x0, int x1, int z0, int z1, int y0, int y1) {
            for (int lx = x0; lx <= x1; lx++) for (int lz = z0; lz <= z1; lz++) for (int ly = y0; ly <= y1; ly++) { String want = ArenaShape.block(theme, lx, ly, lz); Block b = world.getBlockAt(x + lx, FLOOR + ly, z + lz);
                if (want == null) { if (!b.getType().isAir()) b.setType(Material.AIR, false); } else if (!b.getBlockData().equals(data(want))) b.setBlockData(data(want), false); }
        }
        private void syncRooms() {
            if (theme == Theme.MUSHROOM || theme == Theme.GRASSLAND) for (int lx : new int[]{-157, 143}) syncBox(lx, lx + 13, -8, 8, 0, 8); // the gatehouse rooms of 3.30.1 (moved into the towers): filled back in
            if (theme == Theme.MUSHROOM || theme == Theme.GRASSLAND) { syncBox(-140, -133, -62, -56, 17, 23); syncBox(132, 139, -62, -56, 17, 23); } // the tower rooms of 3.31 (moved to the arches): towers whole again
            for (int side = -1; side <= 1; side += 2) { int g = ArenaShape.gateX(theme, side), r = ArenaShape.roomX(theme, side), from = Math.min(g - side, r + side * 4), to = Math.max(g - side, r + side * 4);
                for (int lx = from; lx <= to; lx++) for (int lz = gt().roomZ() - 6; lz <= gt().roomZ() + 6; lz++) for (int ly = gt().y0() - 2; ly <= Math.max(gt().y0() + 6, gt().y1() + 1); ly++) {
                    String want = ArenaShape.block(theme, lx, ly, lz); Block b = world.getBlockAt(x + lx, FLOOR + ly, z + lz);
                    if (want == null) { if (!b.getType().isAir()) b.setType(Material.AIR, false); } else if (!b.getBlockData().equals(data(want))) b.setBlockData(data(want), false); } }
        }
        /** How long the portcullis takes to slide (ticks), and how long after FIGHT it comes back down. */
        static final int GATE_SLIDE = 30, GATE_SHUT_AFTER = 100;
        private int gateRound; private final List<org.bukkit.entity.BlockDisplay> gateBars = new ArrayList<>();
        /** FIGHT: the fences turn into one piece that slides smoothly up into the wall; a few seconds later it slides back down and anyone still in a gate room is put out into the courtyard. */
        public void openGates() {
            if (!gated()) return; int round = ++gateRound, rows = gt().y1() - gt().y0() + 1;
            fences(false); slide(0, rows + 0.3f);
            for (int side = -1; side <= 1; side += 2) { Location c = gateCentre(side); world.playSound(c, Sound.BLOCK_PISTON_EXTEND, 1f, 0.5f); world.playSound(c, Sound.BLOCK_CHAIN_PLACE, 1.2f, 0.6f); }
            Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (gateRound != round) return; for (var d : gateBars) d.remove(); gateBars.clear(); }, GATE_SLIDE + 2);
            if (gt().launch()) watchDoors(round);
            Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (gateRound != round) return;
                slide(rows + 0.3f, 0); for (int side = -1; side <= 1; side += 2) { Location c = gateCentre(side); world.playSound(c, Sound.BLOCK_PISTON_CONTRACT, 1f, 0.5f); world.playSound(c, Sound.BLOCK_CHAIN_PLACE, 1.2f, 0.5f); }
                Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (gateRound != round) return; putOut(); for (var d : gateBars) d.remove(); gateBars.clear(); fences(true); }, GATE_SLIDE);
            }, GATE_SHUT_AFTER);
        }
        private org.bukkit.scheduler.BukkitTask ffaDoors;
        /** FFA on a gated map: you spawn in a gate room, so both gateways stay open, and tower doors gust out anyone who steps through. */
        public void openForFfa() {
            if (!gated()) return; gateRound++; for (var d : gateBars) d.remove(); gateBars.clear(); fences(false);
            if (!gt().launch() || ffaDoors != null) return; Map<UUID, Integer> last = new HashMap<>();
            ffaDoors = new org.bukkit.scheduler.BukkitRunnable() { @Override public void run() { int now = Bukkit.getCurrentTick();
                for (Player p : world.getPlayers()) { if (p.getGameMode() == GameMode.SPECTATOR || now - last.getOrDefault(p.getUniqueId(), -100) < 40) continue; Location l = p.getLocation(); double lx = l.getX() - x, lz = l.getZ() - z, ly = l.getY() - FLOOR;
                    for (int side = -1; side <= 1; side += 2) { double past = (lx - (ArenaShape.gateX(theme, side) + 0.5)) * gt().out(side);
                        if (past > 0.6 && past < 4 && Math.abs(lz - gt().roomZ() - 0.5) < 3 && ly > gt().y0() - 2 && ly < gt().y1() + 2) { last.put(p.getUniqueId(), now); fly(p, side); } } }
            } }.runTaskTimer(plugin(), 1, 1);
        }
        /** The FFA is over: gusts stop and the gateways shut again. */
        public void closeForFfa() { if (ffaDoors != null) { ffaDoors.cancel(); ffaDoors = null; } if (gated()) fences(true); }
        /** Where a player spawns in FFA: inside a gate room facing the gateway on gated maps, else at the start spot. */
        public Location ffaSpawn(int side, int dx, int dz) {
            if (!gated()) return start(side, dx, dz);
            Location l = pod(side < 0); return l.add(0, 0, Math.max(-1, Math.min(1, dz)) * 0.8);
        }
        /** Tower doors: stepping out over the drop, three gusts carry you forward into the arena (no fall damage). */
        private void watchDoors(int round) {
            Set<UUID> sent = new HashSet<>();
            new org.bukkit.scheduler.BukkitRunnable() { int t = 0; @Override public void run() {
                if (gateRound != round || ++t > GATE_SHUT_AFTER + GATE_SLIDE) { cancel(); return; }
                for (Player p : world.getPlayers()) { if (p.getGameMode() == GameMode.SPECTATOR || sent.contains(p.getUniqueId())) continue; Location l = p.getLocation(); double lx = l.getX() - x, lz = l.getZ() - z, ly = l.getY() - FLOOR;
                    for (int side = -1; side <= 1; side += 2) { double past = (lx - (ArenaShape.gateX(theme, side) + 0.5)) * gt().out(side);
                        if (past > 0.6 && past < 4 && Math.abs(lz - gt().roomZ() - 0.5) < 3 && ly > gt().y0() - 2 && ly < gt().y1() + 2) { sent.add(p.getUniqueId()); fly(p, side); } } }
            } }.runTaskTimer(plugin(), 1, 1);
        }
        /** Out of an arch: wind gusts carry you in a long arc down to the middle of the map (just your side of it), no fall damage. */
        private void fly(Player p, int side) {
            Location from = p.getLocation().clone(); int tx = side * 6, tz = (int) Math.round(from.getZ() - z) / 3; // land a few blocks your side of the middle
            Location to = at(tx + 0.5, ArenaShape.ground(theme, tx, tz) + 1, tz + 0.5, 0);
            double dist = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ()); int ticks = (int) Math.max(20, Math.min(80, dist / 2.2));
            double peak = Math.max(from.getY(), to.getY()) + 10;
            for (int k = 0; k < 3; k++) { int n = k; Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (!p.isOnline()) return; Location l = p.getLocation();
                p.getWorld().spawnParticle(Particle.GUST_EMITTER_LARGE, l.clone().add(side * 0.8, 0.4, 0), 1); p.getWorld().spawnParticle(Particle.GUST, l.clone().add(0, 0.6, 0), 6, 0.8, 0.5, 0.8, 0);
                p.getWorld().playSound(l, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 2f, 0.7f + n * 0.12f); p.getWorld().playSound(l, Sound.ENTITY_BREEZE_WIND_BURST, 1.2f, 0.8f); }, k * (ticks / 3L)); }
            new org.bukkit.scheduler.BukkitRunnable() { int t = 0; @Override public void run() {
                if (!p.isOnline() || p.isDead() || !p.getWorld().equals(world)) { cancel(); return; } p.setFallDistance(0);
                if (++t > ticks) { if (t > ticks + 60 || p.isOnGround()) { p.setFallDistance(0); cancel(); } return; } // the last bit is a normal fall, still no fall damage
                double f = (double) t / ticks, nx = from.getX() + (to.getX() - from.getX()) * f, nz = from.getZ() + (to.getZ() - from.getZ()) * f;
                double ny = from.getY() + (to.getY() - from.getY()) * f + 4 * (peak - Math.max(from.getY(), to.getY())) * f * (1 - f) + (peak - Math.max(from.getY(), to.getY())) * 0; // a smooth arc
                Location l = p.getLocation(); p.setVelocity(new org.bukkit.util.Vector(nx - l.getX(), ny - l.getY(), nz - l.getZ()));
            } }.runTaskTimer(plugin(), 1, 1);
        }
        private void gusts(Player p, int dir) {
            for (int k = 0; k < 3; k++) { int n = k; Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (!p.isOnline()) return;
                org.bukkit.util.Vector v = p.getVelocity(); p.setVelocity(new org.bukkit.util.Vector(dir * 1.9, n == 0 ? 0.9 : 0.7, v.getZ() * 0.4)); p.setFallDistance(0); // big gusts: like a wind charge burst right behind you
                Location l = p.getLocation(); p.getWorld().spawnParticle(Particle.GUST_EMITTER_LARGE, l.clone().add(-dir * 0.8, 0.4, 0), 1); p.getWorld().spawnParticle(Particle.GUST, l.clone().add(0, 0.6, 0), 6, 0.8, 0.5, 0.8, 0);
                p.getWorld().playSound(l, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 2f, 0.7f + n * 0.12f); p.getWorld().playSound(l, Sound.ENTITY_BREEZE_WIND_BURST, 1.2f, 0.8f); }, k * 7L); }
            new org.bukkit.scheduler.BukkitRunnable() { int t = 0; @Override public void run() { if (!p.isOnline() || ++t > 100 || t > 20 && p.isOnGround()) { if (p.isOnline()) p.setFallDistance(0); cancel(); return; } p.setFallDistance(0); } }.runTaskTimer(plugin(), 1, 1); // no fall damage until you land
        }
        private Location gateCentre(int side) { return new Location(world, x + ArenaShape.gateX(theme, side) + 0.5, FLOOR + gt().y0() + 2, z + gt().roomZ() + 0.5); }
        /** The portcullis as display blocks, moved from one height to another (blocks above its shut place) over GATE_SLIDE ticks. */
        private void slide(float from, float to) {
            for (var d : gateBars) d.remove(); gateBars.clear(); BlockData fence = fenceData();
            for (int side = -1; side <= 1; side += 2) for (int gz = gt().z0(); gz <= gt().z1(); gz++) for (int gy = gt().y0(); gy <= gt().y1(); gy++) {
                var d = world.spawn(new Location(world, x + ArenaShape.gateX(theme, side), FLOOR + gy, z + gz), org.bukkit.entity.BlockDisplay.class, b -> { b.setBlock(fence); b.setPersistent(false); b.setTransformation(lift(from)); b.setInterpolationDuration(0); });
                gateBars.add(d);
            }
            List<org.bukkit.entity.BlockDisplay> now = new ArrayList<>(gateBars);
            Bukkit.getScheduler().runTaskLater(plugin(), () -> { for (var d : now) if (d.isValid()) { d.setInterpolationDelay(0); d.setInterpolationDuration(GATE_SLIDE - 2); d.setTransformation(lift(to)); } }, 2);
        }
        private static org.bukkit.util.Transformation lift(float up) { return new org.bukkit.util.Transformation(new org.joml.Vector3f(0, up, 0), new org.joml.Quaternionf(), new org.joml.Vector3f(1, 1, 1), new org.joml.Quaternionf()); }
        /** Anyone still in a gate room (or standing in the gateway) when it shuts is put just outside it, facing the middle. */
        /** Where a side starts on the field: just outside its start room on gated maps, else under its drop room. */
        public Location start(int side) { return start(side, 0, 0); }
        public Location start(int side, int dx, int dz) {
            int ox = (gated() ? ArenaShape.gateX(theme, side) - side * (gt().launch() ? 8 : 4) : side * ArenaShape.podX(theme)) + dx, oz = (gated() && gt().launch() ? gt().roomZ() : 0) + dz;
            return at(ox + 0.5, ArenaShape.ground(theme, ox, oz) + 1, oz + 0.5, side < 0 ? -90 : 90);
        }
        private void putOut() {
            for (Player p : world.getPlayers()) { if (p.getGameMode() == GameMode.SPECTATOR) continue; Location l = p.getLocation(); double lx = l.getX() - x, lz = l.getZ() - z, ly = l.getY() - FLOOR;
                int side = lx < 0 ? -1 : 1; double face = ArenaShape.gateX(theme, side) + 0.5, out = (lx - face) * side; // how far past the gate's middle, away from the field
                if (out < -0.7 || out > 10 || Math.abs(lz - gt().roomZ()) > 8 || ly < gt().y0() - 2 || ly > gt().y0() + 12) continue;
                int ox = ArenaShape.gateX(theme, side) - side * (gt().launch() ? 8 : 4), oz = gt().launch() ? gt().roomZ() : 0;
                p.teleport(at(ox + 0.5, ArenaShape.ground(theme, ox, oz) + 1, oz + 0.5, side < 0 ? -90 : 90)); p.setFallDistance(0); p.playSound(p, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f); }
        }
        private static BlockData fenceData() { return Bukkit.createBlockData("minecraft:spruce_fence[north=true,south=true,east=false,west=false,waterlogged=false]"); }
        /** The real fence blocks: down (solid) or gone (while it's up, or sliding). */
        private void fences(boolean shut) {
            BlockData fence = fenceData(), air = Material.AIR.createBlockData();
            for (int side = -1; side <= 1; side += 2) for (int gz = gt().z0(); gz <= gt().z1(); gz++) for (int gy = gt().y0(); gy <= gt().y1(); gy++)
                world.getBlockAt(x + ArenaShape.gateX(theme, side), FLOOR + gy, z + gz).setBlockData(shut ? fence : air, false);
        }
        /** Loads the ground before anyone falls onto it. */
        /** Just the chunks around both start spots and the middle, so a match can begin while the rest loads behind it. */
        public CompletableFuture<Void> loadNear() {
            Set<Long> keys = new HashSet<>(); List<CompletableFuture<?>> all = new ArrayList<>();
            for (Location l : List.of(pod(true), pod(false), at(0.5, FLOOR + 1, 0.5, 0))) { int ccx = l.getBlockX() >> 4, ccz = l.getBlockZ() >> 4;
                for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) if (keys.add(((long) (ccx + dx) << 32) ^ ((ccz + dz) & 0xffffffffL))) all.add(world.getChunkAtAsync(ccx + dx, ccz + dz, true)); }
            return CompletableFuture.allOf(all.toArray(CompletableFuture[]::new));
        }
        public CompletableFuture<Void> load() {
            int r = (ArenaShape.radius(theme) >> 4) + 1; List<CompletableFuture<?>> all = new ArrayList<>();
            for (int cx = -r; cx <= r; cx++) for (int cz = -r; cz <= r; cz++) all.add(world.getChunkAtAsync((x >> 4) + cx, (z >> 4) + cz, true));
            return CompletableFuture.allOf(all.toArray(CompletableFuture[]::new));
        }
    }

    static final class Generator extends ChunkGenerator {
        private final Map<String, Material> materials = new java.util.concurrent.ConcurrentHashMap<>(); private final Map<String, org.bukkit.block.data.BlockData> states = new java.util.concurrent.ConcurrentHashMap<>();
        @Override public void generateNoise(WorldInfo info, Random random, int chunkX, int chunkZ, ChunkData data) {
            int slot = slotAt(chunkX * 16 + 8, chunkZ * 16 + 8);
            if (slot < 0) return;
            Theme theme = theme(slot); int ox = chunkX * 16 - centreX(slot), oz = chunkZ * 16 - centreZ(slot), r = theme == Theme.STADIUM ? ArenaShape.STADIUM_OUTER : ArenaShape.radius(theme) + 4;
            if (Math.abs(ox + 8) > r + 8 || Math.abs(oz + 8) > r + 8) return;
            int top = theme == Theme.LOBBY ? Math.max(ArenaShape.MAX_Y, SpawnData.top()) : ArenaShape.top(theme);
            for (int bx = 0; bx < 16; bx++) for (int bz = 0; bz < 16; bz++) for (int y = theme == Theme.LOBBY ? Math.min(ArenaShape.MIN_Y, SpawnData.bottom()) : ArenaShape.MIN_Y; y <= top; y++) {
                String name = ArenaShape.block(theme, ox + bx, y, oz + bz);
                if (name == null) continue;
                if (name.indexOf('[') >= 0) data.setBlock(bx, FLOOR + y, bz, states.computeIfAbsent(name, n -> Bukkit.createBlockData("minecraft:" + n.toLowerCase(java.util.Locale.ROOT))));
                else data.setBlock(bx, FLOOR + y, bz, materials.computeIfAbsent(name, Material::valueOf));
            }
        }
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
        @Override public Location getFixedSpawnLocation(World world, Random random) { return new Location(world, 0.5, FLOOR + 1, -24.5); }
        @Override public BiomeProvider getDefaultBiomeProvider(WorldInfo info) {
            return new BiomeProvider() {
                @Override public Biome getBiome(WorldInfo i, int x, int y, int z) { return slotAt(x, z) == 0 ? Biome.SNOWY_PLAINS : Biome.PLAINS; } // snow falls in spawn
                @Override public List<Biome> getBiomes(WorldInfo i) { return List.of(Biome.PLAINS, Biome.SNOWY_PLAINS); }
            };
        }
    }
}
