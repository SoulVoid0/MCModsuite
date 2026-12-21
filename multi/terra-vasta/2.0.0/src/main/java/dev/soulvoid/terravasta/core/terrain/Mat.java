package dev.soulvoid.terravasta.core.terrain;

/**
 * Block codes for generated ruins (cities, roads, bridges, farms, buildings), free of Minecraft classes: a material
 * index in the low byte, a direction in bits 8-9 (0 north, 1 east, 2 south, 3 west; for logs the axis: 0 up, 1 along
 * x, 2 along z), connections in bits 10-13 and a loot table in bits 14-18.
 */
public final class Mat {

    public static final String[] IDS = {
        "minecraft:air",                       // 0
        "minecraft:stone_bricks",              // 1
        "minecraft:cracked_stone_bricks",      // 2
        "minecraft:mossy_stone_bricks",        // 3
        "minecraft:bricks",                    // 4
        "minecraft:gray_concrete",             // 5
        "minecraft:light_gray_concrete",       // 6
        "minecraft:white_concrete",            // 7
        "minecraft:black_concrete",            // 8
        "minecraft:andesite",                  // 9
        "minecraft:cobblestone",               // 10
        "minecraft:mossy_cobblestone",         // 11
        "minecraft:gravel",                    // 12
        "minecraft:smooth_stone",              // 13
        "minecraft:moss_block",                // 14
        "minecraft:grass_block",               // 15
        "minecraft:coarse_dirt",               // 16
        "minecraft:glass",                     // 17
        "minecraft:light_gray_stained_glass",  // 18
        "minecraft:cyan_stained_glass",        // 19
        "minecraft:black_stained_glass",       // 20
        "minecraft:oak_planks",                // 21
        "minecraft:spruce_planks",             // 22
        "minecraft:dark_oak_planks",           // 23
        "minecraft:white_terracotta",          // 24
        "minecraft:terracotta",                // 25
        "minecraft:deepslate_tiles",           // 26
        "minecraft:polished_andesite",         // 27
        "minecraft:smooth_stone_slab",         // 28
        "minecraft:iron_bars",                 // 29
        "minecraft:vine",                      // 30 (facing: the wall it hangs on)
        "minecraft:dark_oak_stairs",           // 31 (facing)
        "minecraft:spruce_stairs",             // 32
        "minecraft:stone_brick_stairs",        // 33
        "minecraft:brick_stairs",              // 34
        "minecraft:moss_carpet",               // 35
        "minecraft:short_grass",               // 36
        "minecraft:stone_brick_wall",          // 37
        "minecraft:cyan_terracotta",           // 38
        "minecraft:light_gray_terracotta",     // 39
        "minecraft:polished_deepslate",        // 40
        "minecraft:dirt",                      // 41
        "minecraft:cobweb",                    // 42
        "minecraft:fern",                      // 43
        "minecraft:dark_oak_slab",             // 44
        "minecraft:stone_brick_slab",          // 45
        "minecraft:rooted_dirt",               // 46
        "minecraft:farmland",                  // 47 (moist)
        "minecraft:wheat",                     // 48 (facing bits: growth 0..3)
        "minecraft:carrots",                   // 49
        "minecraft:potatoes",                  // 50
        "minecraft:beetroots",                 // 51
        "minecraft:water",                     // 52
        "minecraft:hay_block",                 // 53
        "minecraft:oak_fence",                 // 54 (connection bits, see fence)
        "minecraft:spruce_fence",              // 55
        "minecraft:red_terracotta",            // 56
        "minecraft:oak_log",                   // 57 (axis)
        "minecraft:dirt_path",                 // 58
        "minecraft:pumpkin",                   // 59
        "minecraft:spruce_slab",               // 60
        "minecraft:stripped_spruce_log",       // 61 (axis)
        "minecraft:chest",                     // 62 (facing, loot table)
        "minecraft:barrel",                    // 63 (facing, loot table)
        "minecraft:ladder",                    // 64 (facing: away from the wall it hangs on)
        "minecraft:cobblestone_wall",          // 65 (connection bits)
        "minecraft:mossy_cobblestone_wall",    // 66
        "minecraft:yellow_concrete",           // 67
        "minecraft:spruce_log",                // 68 (axis)
        "minecraft:dark_oak_log",              // 69 (axis)
        "minecraft:mud_bricks",                // 70
        "minecraft:crafting_table",            // 71
        "minecraft:furnace",                   // 72 (facing)
        "minecraft:campfire",                  // 73 (burnt out)
        "minecraft:bookshelf",                 // 74
        "minecraft:red_concrete",              // 75
        "minecraft:cobblestone_stairs",        // 76 (facing)
        "minecraft:oak_stairs",                // 77 (facing)
        "minecraft:oak_slab",                  // 78
        "minecraft:cobblestone_slab",          // 79
        "minecraft:andesite_wall",             // 80 (connection bits)
        "minecraft:sandstone",                 // 81
        "minecraft:packed_mud",                // 82
        "minecraft:stone",                     // 83
        "minecraft:dead_bush",                 // 84
        "minecraft:oak_leaves",                // 85
        "minecraft:lantern",                   // 86 (hanging)
    };

    public static final int AIR = 0, STONE_BRICKS = 1, CRACKED = 2, MOSSY = 3, BRICKS = 4, GRAY_CONCRETE = 5, LIGHT_GRAY_CONCRETE = 6,
        WHITE_CONCRETE = 7, BLACK_CONCRETE = 8, ANDESITE = 9, COBBLE = 10, MOSSY_COBBLE = 11, GRAVEL = 12, SMOOTH_STONE = 13, MOSS = 14,
        GRASS = 15, COARSE_DIRT = 16, GLASS = 17, GLASS_GRAY = 18, GLASS_CYAN = 19, GLASS_BLACK = 20, OAK = 21, SPRUCE = 22, DARK_OAK = 23,
        WHITE_TERRACOTTA = 24, TERRACOTTA = 25, DEEPSLATE_TILES = 26, POLISHED_ANDESITE = 27, SMOOTH_SLAB = 28, IRON_BARS = 29, VINE = 30,
        DARK_OAK_STAIRS = 31, SPRUCE_STAIRS = 32, STONE_BRICK_STAIRS = 33, BRICK_STAIRS = 34, MOSS_CARPET = 35, SHORT_GRASS = 36,
        STONE_BRICK_WALL = 37, CYAN_TERRACOTTA = 38, LIGHT_GRAY_TERRACOTTA = 39, POLISHED_DEEPSLATE = 40, DIRT = 41, COBWEB = 42, FERN = 43,
        DARK_OAK_SLAB = 44, STONE_BRICK_SLAB = 45, ROOTED_DIRT = 46, FARMLAND = 47, WHEAT = 48, CARROTS = 49, POTATOES = 50,
        BEETROOTS = 51, WATER = 52, HAY = 53, OAK_FENCE = 54, SPRUCE_FENCE = 55, RED_TERRACOTTA = 56, OAK_LOG = 57, DIRT_PATH = 58,
        PUMPKIN = 59, SPRUCE_SLAB = 60, STRIPPED_SPRUCE_LOG = 61, CHEST = 62, BARREL = 63, LADDER = 64, COBBLE_WALL = 65,
        MOSSY_COBBLE_WALL = 66, YELLOW_CONCRETE = 67, SPRUCE_LOG = 68, DARK_OAK_LOG = 69, MUD_BRICKS = 70, CRAFTING = 71, FURNACE = 72,
        CAMPFIRE = 73, BOOKSHELF = 74, RED_CONCRETE = 75, COBBLE_STAIRS = 76, OAK_STAIRS = 77, OAK_SLAB = 78, COBBLE_SLAB = 79,
        ANDESITE_WALL = 80, SANDSTONE = 81, PACKED_MUD = 82, STONE = 83, DEAD_BUSH = 84, OAK_LEAVES = 85, LANTERN = 86;

    public static final int NORTH = 0, EAST = 1, SOUTH = 2, WEST = 3;

    /** Loot tables of chests and barrels ({@code terravasta:chests/...}); index 0 is none. */
    public static final String[] LOOT = {null, "city_house", "city_apartment", "city_tower", "cabin", "farm", "ruin", "station", "outpost"};
    public static final int LOOT_HOUSE = 1, LOOT_APARTMENT = 2, LOOT_TOWER = 3, LOOT_CABIN = 4, LOOT_FARM = 5, LOOT_RUIN = 6, LOOT_STATION = 7,
        LOOT_OUTPOST = 8;

    public static int facing(final int mat, final int dir) {
        return mat | dir << 8;
    }

    /** A chest or barrel that fills itself from loot table {@code table} when first opened. */
    public static int loot(final int mat, final int dir, final int table) {
        return mat | dir << 8 | table << 14;
    }

    /** Index into {@link #LOOT}, 0 none. */
    public static int table(final int code) {
        return (code >> 14) & 31;
    }

    /** A log lying along x or z ({@code dir} the way it points), or standing if {@code dir} is negative. */
    public static int log(final int mat, final int dir) {
        return dir < 0 ? mat : mat | ((dir & 1) == 1 ? 1 : 2) << 8;
    }

    /** A fence (or pane, or wall) joined to its neighbours on the north, east, south and west sides. */
    public static int fence(final int mat, final boolean n, final boolean e, final boolean s, final boolean w) {
        return mat | (n ? 1 << 10 : 0) | (e ? 1 << 11 : 0) | (s ? 1 << 12 : 0) | (w ? 1 << 13 : 0);
    }

    /** Fence connection bits (north 1, east 2, south 4, west 8). */
    public static int links(final int code) {
        return (code >> 10) & 15;
    }

    public static int id(final int code) {
        return code & 0xff;
    }

    public static int dir(final int code) {
        return (code >> 8) & 3;
    }

    /** Receives the blocks of a chunk's ruins. */
    public interface Sink {
        void set(int x, int y, int z, int code);
    }

    private Mat() {}
}
