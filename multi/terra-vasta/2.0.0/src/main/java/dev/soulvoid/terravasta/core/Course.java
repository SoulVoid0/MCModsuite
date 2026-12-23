package dev.soulvoid.terravasta.core;

/**
 * Where a player is going, for the order chunks are built in: the place to build round (in chunks; ahead of the player by
 * as far as they get while a chunk is being made), the direction of travel, and how much it counts (0 standing ..
 * {@link #MOST}).
 */
public record Course(double x, double z, double dx, double dz, double weight, double lead) {

    private static final double MOST = 3.0;
    /** About how long a chunk takes from its place at the head of the queue until it can be seen. */
    private static final double SECONDS = 4.0;

    /**
     * @param x blocks
     * @param vx blocks a second
     * @param view how far the player sees, in chunks
     */
    public static Course of(final double x, final double z, final double vx, final double vz, final int view) {
        final double speed = Math.sqrt(vx * vx + vz * vz);
        // walking (4.3 blocks a second) changes nothing, flying (11) a good deal, an elytra (30 and more) nearly all
        final double w = Math.min(MOST, Math.max(0, (speed - 4.5) / 10));
        if (w == 0)
            return new Course(x / 16, z / 16, 0, 0, 0, 0);
        final double dx = vx / speed, dz = vz / speed;
        // nearer than that a fast player is past a chunk before it is there
        final double lead = Math.min(0.6 * view, Math.min(1, w) * SECONDS * speed / 16);
        return new Course(x / 16 + dx * lead, z / 16 + dz * lead, dx, dz, w, lead);
    }

    /** What a chunk (its middle, in chunks) is worth to the players: the lowest is wanted first. */
    public static double cost(final Course[] courses, final double cx, final double cz) {
        double best = Double.MAX_VALUE;
        for (final Course c : courses) {
            final double dx = cx - c.x, dz = cz - c.z, d = Math.sqrt(dx * dx + dz * dz);
            // d (1 + w (1 - cos of the angle to the way ahead))
            best = Math.min(best, d + c.weight * (d - dx * c.dx - dz * c.dz));
        }
        return best;
    }
}
