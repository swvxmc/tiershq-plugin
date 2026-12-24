package za.tiernation.pvp;

/**
 * A spawn built by hand (spawn/aurora.bin.gz): every block of the build, read once. When it's there the lobby is this build
 * instead of the generated one. y is relative to the floor: 0 is the ground players stand on.
 */
final class SpawnData {
    /** Where things are in the Aurora Harbor build (blocks, relative to the floor). */
    static final double SPAWN_X = 0.5, SPAWN_Y = 3, SPAWN_Z = 0.5; // on the sea lantern in the middle (0 67 0 in game)
    /** Facing south at the TiersHQ title, with the hosts and the portal plaza behind it. */
    static final float SPAWN_YAW = 0, SPAWN_PITCH = -14;
    /** Where the floating TiersHQ title sits: straight ahead of spawn, a little above eye height. */
    static final double TITLE_X = 0.5, TITLE_Y = 6.5, TITLE_Z = 12.5;
    /** Portal fronts: x, z, and what they open. */
    static final double[][] PORTALS = {{-0.5, 68}, {-16.5, 55.5}, {16, 57}, {9, 65}, {-10, 64}};
    /** Inside the KIT SHOP building (north-west of the plaza), facing its back wall: where the kit editor takes you. */
    static final double KITS_X = -32.5, KITS_Y = 1, KITS_Z = -29.5; static final float KITS_YAW = 180;
    /** The FFA drop between the two "FFA / Jump in!" signs (block x and z, inclusive). Falling in works like a portal. */
    static final int[] FFA_DROP = {-4, 27, 4, 35};
    static final String[] PORTAL_NAMES = {"Ranked", "Casual", "Training", "FFA", "Bot Fights"};
    static final String[] PORTAL_COLOURS = {"#7FD6FF", "#3FD6C6", "#7CFC5A", "#FFA040", "#C27CFF"};

    private static final BuildData BUILD = new BuildData("/spawn/aurora.bin.gz");
    static boolean present() { return BUILD.present(); }
    static int top() { return BUILD.top(); }
    /** How far the build reaches from the middle (the mountains go out to the edge of the lobby's square). */
    static int reach() { return BUILD.reach(); }
    /** The block here, or null for air. */
    static String at(int x, int y, int z) { return BUILD.at(x, y, z); }
}
