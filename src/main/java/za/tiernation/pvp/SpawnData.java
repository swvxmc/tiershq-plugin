package za.tiernation.pvp;

/**
 * A spawn built by hand (spawn/pvphq.bin.gz, the PvPHQ Christmas spawn, used with permission from its owner; the old Aurora Harbor build is kept in builds/): every block of the build, read once. When it's there the lobby is this build
 * instead of the generated one. y is relative to the floor: 0 is the ground players stand on.
 */
final class SpawnData {
    /** Where things are in the PvPHQ Christmas spawn (blocks, relative to the floor: 0 is the plaza, world y 62 in the original). */
    static final double SPAWN_X = 0.5, SPAWN_Y = 3, SPAWN_Z = 0.5; // on top of the fountain in the middle of the square
    /** Facing north, up the square to the big Christmas tree, with the portals in an arc in front. */
    static final float SPAWN_YAW = 180, SPAWN_PITCH = -10;
    /** The floating TiersHQ title: ahead of spawn, above the portals. */
    static final double TITLE_X = 0.5, TITLE_Y = 9, TITLE_Z = -12.5;
    /** The middle of the square: portal labels sit on the side facing it. */
    static final double PLAZA_X = 0.5, PLAZA_Z = 0.5;
    /** Walk-in portals on the open square, an arc north of the fountain: x, z. Same order as PORTAL_NAMES. */
    static final double[][] PORTALS = {{0.5, -23.5}, {-11.5, -20.5}, {12.5, -20.5}, {21.5, -11.5}, {-20.5, -11.5}};
    /** The square has no kit shop room: editing a kit doesn't move you. */
    static final boolean KIT_ROOM = false;
    static final double KITS_X = 0.5, KITS_Y = 3, KITS_Z = 0.5; static final float KITS_YAW = 180;
    /** The red FFA drop south of the fountain (block x and z, inclusive). Falling in works like a portal. */
    static final int[] FFA_DROP = {-4, 27, 4, 35};
    /** The four hosts (x, y, z) round the fountain, and the two leaderboards beside them. */
    static final int[][] HOSTS = {{-14, 1, -8}, {15, 1, -8}, {-14, 1, 9}, {15, 1, 9}};
    static final double[][] BOARDS = {{-19.5, 4.2, 0.5}, {20.5, 4.2, 0.5}};
    static final String CREDIT = "Christmas spawn by PvPHQ \u2764 thanks noot noot";
    static final String[] PORTAL_NAMES = {"Ranked", "Casual", "Training", "FFA", "Bot Fights"};
    static final String[] PORTAL_COLOURS = {"#7FD6FF", "#3FD6C6", "#7CFC5A", "#FFA040", "#C27CFF"};

    private static final BuildData BUILD = new BuildData("/spawn/pvphq.bin.gz");
    static boolean present() { return BUILD.present(); }
    static int top() { return BUILD.top(); }
    static int bottom() { return BUILD.bottom(); }
    /** How far the build reaches from the middle (the mountains go out to the edge of the lobby's square). */
    static int reach() { return BUILD.reach(); }
    /** The block here, or null for air. */
    static String at(int x, int y, int z) { return BUILD.at(x, y, z); }
}
