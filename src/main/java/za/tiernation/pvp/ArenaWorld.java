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
    static final int SPACING = 448, FLOOR = 64, RANKED_SLOTS = 140, DOJO_SLOTS = 80; // 10 of every match map and 80 training rooms, ready for launch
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
    static Theme theme(int slot) { return slot == 0 ? Theme.LOBBY : slot <= RANKED_SLOTS ? Theme.values()[(slot - 1) % Theme.RANKED_COUNT] : Theme.DOJO; }
    static int centreX(int slot) { return (slot % 8) * SPACING; }
    static int centreZ(int slot) { return (slot / 8) * SPACING; }
    static int slotAt(int x, int z) { int cx = Math.floorDiv(x + SPACING / 2, SPACING), cz = Math.floorDiv(z + SPACING / 2, SPACING); int s = cz * 8 + cx; return cx < 0 || cx > 7 || cz < 0 || s > RANKED_SLOTS + DOJO_SLOTS ? -1 : s; }

    public Location lobby() { return SpawnData.present() ? new Location(world, SpawnData.SPAWN_X, FLOOR + SpawnData.SPAWN_Y, SpawnData.SPAWN_Z, SpawnData.SPAWN_YAW, SpawnData.SPAWN_PITCH) : new Location(world, 0.5, FLOOR + 1, -24.5, 0, 0); }
    /**
     * Builds every arena ahead of time, a few chunks at a time in the background, so nobody's match waits on map generation.
     * Built chunks are saved to disk, so this only does real work the first time; after that it just checks and finishes.
     */
    public void prebuild(org.bukkit.plugin.Plugin plugin) {
        java.io.File done = new java.io.File(plugin.getDataFolder(), "arenas-built-v" + MAPS + "-" + (RANKED_SLOTS + DOJO_SLOTS));
        if (done.exists()) { plugin.getLogger().info("All " + (RANKED_SLOTS + DOJO_SLOTS) + " arenas are ready."); return; }
        java.util.ArrayDeque<long[]> todo = new java.util.ArrayDeque<>();
        for (int slot = 1; slot <= RANKED_SLOTS + DOJO_SLOTS; slot++) {
            Theme t = theme(slot); int r = (t == Theme.STADIUM ? ArenaShape.STADIUM_OUTER : ArenaShape.radius(t) + 4) + 8, cx = centreX(slot), cz = centreZ(slot);
            for (int x = (cx - r) >> 4; x <= (cx + r) >> 4; x++) for (int z = (cz - r) >> 4; z <= (cz + r) >> 4; z++) todo.add(new long[]{x, z});
        }
        int total = todo.size(); int[] inFlight = {0}, done2 = {0}; long start = System.currentTimeMillis();
        plugin.getLogger().info("Building " + (RANKED_SLOTS + DOJO_SLOTS) + " arenas (" + total + " chunks) in the background. This happens once.");
        // only async loads (never isChunkGenerated, which waits on the disk on the server thread and froze it), a few at a time, paused while busy
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            if (Bukkit.getAverageTickTime() > 30) return;
            while (inFlight[0] < 4 && !todo.isEmpty()) { long[] c = todo.poll(); inFlight[0]++; world.getChunkAtAsync((int) c[0], (int) c[1], true).whenComplete((ch, err) -> { inFlight[0]--; done2[0]++; }); }
            if (done2[0] > 0 && done2[0] % 2000 == 0) plugin.getLogger().info("Arenas: " + done2[0] + " of " + total + " chunks built");
            if (todo.isEmpty() && inFlight[0] == 0) { task.cancel(); try { done.createNewFile(); } catch (java.io.IOException ignored) {}
                plugin.getLogger().info("All " + (RANKED_SLOTS + DOJO_SLOTS) + " arenas are built (" + (System.currentTimeMillis() - start) / 1000 + " s)."); }
        }, 200, 2);
    }

    /** A free arena, picked at random so matches move between maps. Null when everything is busy. */
    public Arena take(boolean dojo) { return take(dojo, null, null); }
    /** A free arena for this gamemode (null kit: any training room). want: that map, if it allows the gamemode. Maps made for the gamemode come first. */
    public Arena take(boolean dojo, Theme want, String kit) {
        if (want != null && kit != null && !want.allows(kit)) want = null;
        List<Integer> free = new ArrayList<>();
        for (int s = dojo ? RANKED_SLOTS + 1 : 1, end = dojo ? RANKED_SLOTS + DOJO_SLOTS : RANKED_SLOTS; s <= end; s++) if (!used.get(s) && (dojo || (want != null ? theme(s) == want : kit == null || theme(s).allows(kit)))) free.add(s);
        if (free.isEmpty()) return null;
        if (!dojo && want == null) {
            List<Integer> own = free.stream().filter(s -> theme(s).dedicated()).toList(); if (!own.isEmpty()) free = new ArrayList<>(own);
            if ("Spear Mace".equals(kit)) { List<Integer> hq = free.stream().filter(s -> theme(s) == Theme.STADIUM).toList(); if (!hq.isEmpty()) free = new ArrayList<>(hq); } // Spear Mace (matches and FFA): the PvPHQ map first
            if (kit != null && kit.endsWith("Mace")) { List<Integer> best = free.stream().filter(s -> theme(s) == Theme.STADIUM || theme(s) == Theme.ROYAL || theme(s) == Theme.CASTLE || theme(s) == Theme.HQ).toList(); if (!best.isEmpty()) free = new ArrayList<>(best); } // the two best mace maps first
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
        public Location pod(boolean red) { if (gated()) return at((red ? -ArenaShape.GATE_ROOM_X : ArenaShape.GATE_ROOM_X) + 0.5, ArenaShape.GATE_ROOM_Y, 0.5, red ? -90 : 90); return at((red ? -1 : 1) * ArenaShape.podX(theme) + 0.5, ArenaShape.POD_Y + 1, 0.5, red ? -90 : 90); }
        public boolean inside(Location l) { return l.getWorld() == world && l.getY() > FLOOR + ArenaShape.MIN_Y && l.getY() < FLOOR + ArenaShape.MAX_Y + 25 && Math.hypot(l.getX() - x, l.getZ() - z) < ArenaShape.radius(theme) + 3; }
        private Location key(Block b) { return b.getLocation(); }
        /** Call before a block changes. */
        public void remember(Block b, BlockData before, boolean byPlayer) { changed.putIfAbsent(key(b), before); if (byPlayer) placed.add(key(b)); }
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
                    Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (d.isValid()) { d.setInterpolationDelay(0); d.setInterpolationDuration(4); d.setTransformation(door(h, sign * 50)); } }, 2);
                    Bukkit.getScheduler().runTaskLater(plugin(), () -> { if (d.isValid()) { d.setInterpolationDelay(0); d.setInterpolationDuration(4); d.setTransformation(door(h, sign * 92)); } }, 6);
                }
                Location c = new Location(world, cx + 0.5, top, cz + 0.5);
                world.playSound(c, Sound.BLOCK_IRON_TRAPDOOR_OPEN, 1.3f, 0.6f); world.playSound(c, Sound.BLOCK_PISTON_CONTRACT, 0.8f, 0.7f);
            }
            dropFloor(true);
            // The cage and the swung-open floor vanish together, in the same tick, once everyone has dropped clear.
            Bukkit.getScheduler().runTaskLater(plugin(), () -> { for (var d : doors) d.remove(); doors.clear(); cages(false); }, 24);
        }
        /** A 3 x 1 x 1.5 floor half turned by this many degrees about its hinge edge (which sits at the entity). */
        private static org.bukkit.util.Transformation door(org.joml.Vector3f hinge, float degrees) {
            var rot = new org.joml.Quaternionf().rotateX((float) Math.toRadians(degrees));
            var t = rot.transform(new org.joml.Vector3f(hinge)).negate();
            return new org.bukkit.util.Transformation(t, rot, new org.joml.Vector3f(3, 1, 1.5f), new org.joml.Quaternionf());
        }
        private void forFloor(java.util.function.BiConsumer<Block, Integer> run) { for (int side = -1; side <= 1; side += 2) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) run.accept(world.getBlockAt(x + side * ArenaShape.podX(theme) + dx, FLOOR + ArenaShape.POD_Y, z + dz), side); }
        public void reset() {
            for (var e : changed.entrySet()) e.getKey().getBlock().setBlockData(e.getValue(), false);
            changed.clear(); placed.clear();
            if (theme.ordinal() < Theme.RANKED_COUNT) { cages(true); dropFloor(false); }
            closeGates();
            for (Entity e : world.getNearbyEntities(at(0, 20, 0, 0), ArenaShape.radius(theme) + 8, 90, ArenaShape.radius(theme) + 8)) if (!(e instanceof Player)) e.remove();
        }
        public void release() { reset(); for (var d : bars) d.remove(); bars.clear(); used.clear(slot); }
        private final List<org.bukkit.entity.BlockDisplay> bars = new ArrayList<>();
        /** The portcullis in each gate: dark oak bars (5 upright, 3 across) in front of the invisible wall. */
        public void closeGates() {
            for (var d : bars) d.remove(); bars.clear(); if (!gated()) return;
            for (int side = -1; side <= 1; side += 2) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -3; dy <= 12; dy++) { // drop rooms built before this map had gates
                Block b = world.getBlockAt(x + side * ArenaShape.podX(theme) + dx, FLOOR + ArenaShape.POD_Y + dy, z + dz); if (!b.getType().isAir()) b.setType(Material.AIR, false); }
            var wood = Bukkit.createBlockData(Material.DARK_OAK_PLANKS); int h = ArenaShape.GATE_Y1 - ArenaShape.GATE_Y0 + 1, w = ArenaShape.GATE_Z1 - ArenaShape.GATE_Z0 + 1;
            for (int side = -1; side <= 1; side += 2) {
                double gx = x + side * ArenaShape.GATE_X + 0.38, y0 = FLOOR + ArenaShape.GATE_Y0, z0 = z + ArenaShape.GATE_Z0;
                for (int i = 0; i < w; i++) bars.add(bar(gx, y0, z0 + i + 0.38, wood, new org.joml.Vector3f(0.24f, h, 0.24f)));
                for (double k : new double[]{0.9, 2.4, 3.9}) bars.add(bar(gx - 0.02, y0 + k, z0, wood, new org.joml.Vector3f(0.28f, 0.22f, w)));
                for (int i = 0; i < w; i++) bars.add(bar(gx, y0 - 0.35, z0 + i + 0.38, wood, new org.joml.Vector3f(0.24f, 0.4f, 0.24f))); // the spiked bottom
            }
        }
        private org.bukkit.entity.BlockDisplay bar(double bx, double by, double bz, BlockData data, org.joml.Vector3f size) {
            return world.spawn(new Location(world, bx, by, bz), org.bukkit.entity.BlockDisplay.class, d -> { d.setBlock(data); d.setPersistent(false); d.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(), new org.joml.Quaternionf(), size, new org.joml.Quaternionf())); });
        }
        /** FIGHT: the portcullis slides up into the wall and the invisible wall behind it goes (it comes back next round). */
        public void openGates() {
            if (!gated()) return; int h = ArenaShape.GATE_Y1 - ArenaShape.GATE_Y0 + 1;
            for (var d : bars) { d.setInterpolationDelay(0); d.setInterpolationDuration(14); var t = d.getTransformation(); d.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(0, h + 0.6f, 0), t.getLeftRotation(), t.getScale(), t.getRightRotation())); }
            for (int side = -1; side <= 1; side += 2) {
                for (int gz = ArenaShape.GATE_Z0; gz <= ArenaShape.GATE_Z1; gz++) for (int gy = ArenaShape.GATE_Y0; gy <= ArenaShape.GATE_Y1; gy++) {
                    Block b = world.getBlockAt(x + side * ArenaShape.GATE_X, FLOOR + gy, z + gz); if (b.getType() == Material.BARRIER) { remember(b, b.getBlockData(), false); b.setType(Material.AIR, false); } }
                Location c = new Location(world, x + side * ArenaShape.GATE_X + 0.5, FLOOR + ArenaShape.GATE_Y0 + 2, z + 0.5);
                world.playSound(c, Sound.BLOCK_CHAIN_PLACE, 1.2f, 0.6f); world.playSound(c, Sound.BLOCK_PISTON_EXTEND, 1f, 0.6f); world.playSound(c, Sound.BLOCK_IRON_DOOR_OPEN, 1f, 0.5f);
            }
            Bukkit.getScheduler().runTaskLater(plugin(), () -> { for (var d : bars) d.remove(); bars.clear(); }, 20);
        }
        /** Loads the ground before anyone falls onto it. */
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
