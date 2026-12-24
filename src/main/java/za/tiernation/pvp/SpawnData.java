package za.tiernation.pvp;

import java.io.DataInputStream;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

/**
 * A spawn built by hand (spawn/aurora.bin.gz): every block of the build, read once. When it's there the lobby is this build
 * instead of the generated one. y is relative to the floor: 0 is the ground players stand on.
 */
final class SpawnData {
    /** Where things are in the Aurora Harbor build (blocks, relative to the floor). */
    static final double SPAWN_X = 0.5, SPAWN_Z = 18.5;
    /** Portal fronts: x, z, and what they open. */
    static final double[][] PORTALS = {{-0.5, 68}, {-16.5, 55.5}, {16, 57}, {9, 65}, {-10, 64}};
    static final String[] PORTAL_NAMES = {"Ranked", "Casual", "Training", "FFA", "Bot Fights"};
    static final String[] PORTAL_COLOURS = {"#7FD6FF", "#3FD6C6", "#7CFC5A", "#FFA040", "#C27CFF"};

    private static boolean loaded; private static short[] grid; private static String[] palette;
    private static int x0, z0, nx, nz, y0, ny;

    static synchronized boolean present() { if (!loaded) load(); return grid != null; }
    private static void load() {
        loaded = true;
        try (InputStream raw = SpawnData.class.getResourceAsStream("/spawn/aurora.bin.gz")) {
            if (raw == null) return;
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(raw), 1 << 16));
            byte[] magic = new byte[4]; in.readFully(magic); if (!"TSP1".equals(new String(magic))) return;
            x0 = in.readInt(); z0 = in.readInt(); nx = in.readInt(); nz = in.readInt(); y0 = in.readInt(); ny = in.readInt();
            String[] pal = new String[in.readInt()];
            for (int i = 0; i < pal.length; i++) { byte[] b = new byte[in.readUnsignedShort()]; in.readFully(b); String s = new String(b, java.nio.charset.StandardCharsets.UTF_8); pal[i] = s.isEmpty() ? null : s; }
            short[] g = new short[nx * nz * ny]; for (int i = 0; i < g.length; i++) g[i] = in.readShort();
            palette = pal; grid = g;
        } catch (Exception e) { grid = null; }
    }
    static int top() { return present() ? y0 + ny - 1 : ArenaShape.MAX_Y; }
    /** The block here, or null for air. */
    static String at(int x, int y, int z) {
        if (!present()) return null;
        int ix = x - x0, iz = z - z0, iy = y - y0;
        if (ix < 0 || iz < 0 || iy < 0 || ix >= nx || iz >= nz || iy >= ny) return null;
        return palette[grid[(iy * nz + iz) * nx + ix] & 0xFFFF];
    }
}
