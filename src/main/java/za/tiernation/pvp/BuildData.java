package za.tiernation.pvp;

import java.io.DataInputStream;
import java.io.InputStream;
import java.util.zip.GZIPInputStream;

/** A hand-built map packed into the plugin (spawn, arenas): every block, read once on first use. y is relative to the floor. */
final class BuildData {
    static final BuildData ROYAL = new BuildData("/arenas/royal.bin.gz"); // Aurora Harbor Arena Square, in place of the generated Royal Arena
    static final BuildData CASTLE = new BuildData("/arenas/castle.bin.gz"); // mcpvp.club's castle courtyard arena, used with permission
    static final BuildData MUSHROOM = new BuildData("/arenas/mushroom.bin.gz"), GRASS = new BuildData("/arenas/grass.bin.gz"); // the MCTiers mushroom and grass arenas
    static final BuildData HQ = new BuildData("/arenas/hq.bin.gz"); // PvPHQ's stadium arena, used with permission

    private final String resource; private boolean loaded; private short[] grid; private byte[] small; private String[] palette;
    private int x0, z0, nx, nz, y0, ny;
    BuildData(String resource) { this.resource = resource; }

    synchronized boolean present() { if (!loaded) load(); return grid != null; }
    private void load() {
        loaded = true;
        try (InputStream raw = BuildData.class.getResourceAsStream(resource)) {
            if (raw == null) return;
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(raw), 1 << 16));
            byte[] magic = new byte[4]; in.readFully(magic); String kind = new String(magic); if (!"TSP1".equals(kind) && !"TSP2".equals(kind)) return; // TSP2: one byte per block
            x0 = in.readInt(); z0 = in.readInt(); nx = in.readInt(); nz = in.readInt(); y0 = in.readInt(); ny = in.readInt();
            String[] pal = new String[in.readInt()];
            for (int i = 0; i < pal.length; i++) { byte[] b = new byte[in.readUnsignedShort()]; in.readFully(b); String s = new String(b, java.nio.charset.StandardCharsets.UTF_8); pal[i] = s.isEmpty() ? null : s; }
            if (kind.equals("TSP2")) { byte[] b = new byte[nx * nz * ny]; in.readFully(b); palette = pal; small = b; grid = new short[0]; return; }
            short[] g = new short[nx * nz * ny]; for (int i = 0; i < g.length; i++) g[i] = in.readShort();
            palette = pal; grid = g;
        } catch (Exception e) { grid = null; }
    }
    int bottom() { return present() ? y0 : ArenaShape.MIN_Y; }
    int top() { return present() ? y0 + ny - 1 : ArenaShape.MAX_Y; }
    /** Furthest any block is from the middle, sideways. */
    int reach() { return present() ? Math.max(Math.max(Math.abs(x0), Math.abs(x0 + nx - 1)), Math.max(Math.abs(z0), Math.abs(z0 + nz - 1))) : 0; }
    /** The block here, or null for air. */
    String at(int x, int y, int z) {
        if (!present()) return null;
        int ix = x - x0, iz = z - z0, iy = y - y0;
        if (ix < 0 || iz < 0 || iy < 0 || ix >= nx || iz >= nz || iy >= ny) return null;
        int at = (iy * nz + iz) * nx + ix; return palette[small != null ? small[at] & 0xFF : grid[at] & 0xFFFF];
    }
}
