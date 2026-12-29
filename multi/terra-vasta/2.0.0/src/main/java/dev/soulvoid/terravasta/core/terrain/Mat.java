package dev.soulvoid.terravasta.core.terrain;

/**
 * Block codes for generated ruins (cities, roads, bridges, farms, buildings), free of Minecraft classes: a material
 * index in the low byte, a direction in bits 8-9 (0 north, 1 east, 2 south, 3 west; for logs the axis: 0 up, 1 along
 * x, 2 along z), connections or the form of the block in bits 10-13 and a loot table in bits 14-18, or for painted
 * blocks their design in bits 14-25 (see {@link #design}).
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
        "minecraft:white_bed",                 // 87
        "minecraft:red_bed",                   // 88
        "minecraft:brown_bed",                 // 89
        "minecraft:oak_door",                  // 90
        "minecraft:spruce_door",               // 91
        "minecraft:oak_trapdoor",              // 92
        "minecraft:spruce_trapdoor",           // 93
        "minecraft:torch",                     // 94
        "minecraft:wall_torch",                // 95
        "minecraft:white_wool",                // 96
        "minecraft:red_wool",                  // 97
        "minecraft:yellow_wool",               // 98
        "minecraft:blue_wool",                 // 99
        "minecraft:green_wool",                // 100
        "minecraft:brown_wool",                // 101
        "minecraft:composter",                 // 102
        "minecraft:lectern",                   // 103
        "minecraft:cartography_table",         // 104
        "minecraft:fletching_table",           // 105
        "minecraft:smithing_table",            // 106
        "minecraft:stonecutter",               // 107
        "minecraft:smoker",                    // 108
        "minecraft:blast_furnace",             // 109
        "minecraft:brewing_stand",             // 110
        "minecraft:loom",                      // 111
        "minecraft:grindstone",                // 112
        "minecraft:cauldron",                  // 113
        "minecraft:bell",                      // 114
        "minecraft:blue_concrete",             // 115
        "minecraft:orange_concrete",           // 116
        "minecraft:green_concrete",            // 117
        "minecraft:light_blue_concrete",       // 118
        "minecraft:red_carpet",                // 119
        "minecraft:white_carpet",              // 120
        "minecraft:brown_carpet",              // 121
        "minecraft:melon",                     // 122
        "minecraft:redstone_lamp",             // 123
        "minecraft:smooth_quartz",             // 124
        "minecraft:glass_pane",                // 125
        "minecraft:birch_planks",              // 126
        "minecraft:jungle_planks",             // 127
        "minecraft:acacia_planks",             // 128
        "minecraft:birch_slab",                // 129
        "minecraft:jungle_slab",               // 130
        "minecraft:oak_pressure_plate",        // 131
        "minecraft:note_block",                // 132
        "minecraft:poppy",                     // 133
        "minecraft:dandelion",                 // 134
        "minecraft:cornflower",                // 135
        "minecraft:lily_pad",                  // 136
        "minecraft:sand",                      // 137
        "minecraft:podzol",                    // 138
        "minecraft:spruce_leaves",             // 139
        "minecraft:chain",                     // 140
        "minecraft:flower_pot",                // 141
        "minecraft:azalea_leaves",             // 142
        "minecraft:deepslate_tile_stairs",     // 143 (facing)
        "minecraft:smooth_sandstone",          // 144
        "minecraft:cut_sandstone",             // 145
        "minecraft:yellow_terracotta",         // 146
        "minecraft:orange_terracotta",         // 147
        "minecraft:pink_terracotta",           // 148
        "minecraft:light_blue_terracotta",     // 149
        "minecraft:calcite",                   // 150
        "minecraft:oxidized_cut_copper",       // 151
        "minecraft:dark_prismarine",           // 152
        "minecraft:dark_prismarine_stairs",    // 153 (facing)
        "minecraft:mangrove_planks",           // 154
        "minecraft:tuff_bricks",               // 155
        "minecraft:quartz_pillar",             // 156 (axis)
        "minecraft:rail",                      // 157 (facing: the way it runs)
        "minecraft:iron_block",                // 158
        "minecraft:sea_lantern",               // 159
        "minecraft:iron_trapdoor",             // 160
        "minecraft:white_glazed_terracotta",   // 161
        "minecraft:polished_blackstone",       // 162
        "terravasta:painted_planks",           // 163
        "terravasta:painted_slab",             // 164
        "terravasta:painted_stairs",           // 165
        "terravasta:painted_vertical_slab",    // 166
        "minecraft:blue_stained_glass",        // 167
        "minecraft:light_blue_stained_glass",  // 168
        "minecraft:green_stained_glass",       // 169
        "minecraft:brown_stained_glass",       // 170
        "minecraft:polished_granite",          // 171
        "minecraft:polished_diorite",          // 172
        "minecraft:deepslate_bricks",          // 173
        "minecraft:red_sandstone",             // 174
        "minecraft:brown_terracotta",          // 175
        "minecraft:green_terracotta",          // 176
        "minecraft:oxidized_cut_copper_stairs",// 177
        "minecraft:mud_brick_stairs",          // 178
        "minecraft:brick_slab",                // 179
        "minecraft:deepslate_tile_slab",       // 180
        "minecraft:dark_prismarine_slab",      // 181
        "minecraft:oxidized_cut_copper_slab",  // 182
        "minecraft:mud_brick_slab",            // 183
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
        ANDESITE_WALL = 80, SANDSTONE = 81, PACKED_MUD = 82, STONE = 83, DEAD_BUSH = 84, OAK_LEAVES = 85, LANTERN = 86,
        WHITE_BED = 87, RED_BED = 88, BROWN_BED = 89, OAK_DOOR = 90, SPRUCE_DOOR = 91, OAK_TRAPDOOR = 92, SPRUCE_TRAPDOOR = 93, TORCH = 94,
        WALL_TORCH = 95, WHITE_WOOL = 96, RED_WOOL = 97, YELLOW_WOOL = 98, BLUE_WOOL = 99, GREEN_WOOL = 100, BROWN_WOOL = 101,
        COMPOSTER = 102, LECTERN = 103, CARTOGRAPHY = 104, FLETCHING = 105, SMITHING = 106, STONECUTTER = 107, SMOKER = 108,
        BLAST_FURNACE = 109, BREWING_STAND = 110, LOOM = 111, GRINDSTONE = 112, CAULDRON = 113, BELL = 114, BLUE_CONCRETE = 115,
        ORANGE_CONCRETE = 116, GREEN_CONCRETE = 117, LIGHT_BLUE_CONCRETE = 118, RED_CARPET = 119, WHITE_CARPET = 120, BROWN_CARPET = 121,
        MELON = 122, REDSTONE_LAMP = 123, QUARTZ = 124, PANE = 125, BIRCH = 126, JUNGLE = 127, ACACIA = 128, BIRCH_SLAB = 129,
        JUNGLE_SLAB = 130, PLATE = 131, NOTE_BLOCK = 132, POPPY = 133, DANDELION = 134, CORNFLOWER = 135, LILY_PAD = 136, SAND = 137,
        PODZOL = 138, SPRUCE_LEAVES = 139, CHAIN = 140, FLOWER_POT = 141, AZALEA_LEAVES = 142, DEEPSLATE_STAIRS = 143, SMOOTH_SANDSTONE = 144,
        CUT_SANDSTONE = 145, YELLOW_TERRACOTTA = 146, ORANGE_TERRACOTTA = 147, PINK_TERRACOTTA = 148, LIGHT_BLUE_TERRACOTTA = 149, CALCITE = 150,
        OXIDIZED_COPPER = 151, DARK_PRISMARINE = 152, PRISMARINE_STAIRS = 153, MANGROVE = 154, TUFF_BRICKS = 155, QUARTZ_PILLAR = 156, RAIL = 157,
        IRON_BLOCK = 158, SEA_LANTERN = 159, IRON_TRAPDOOR = 160, WHITE_TILES = 161, BLACKSTONE = 162,
        PAINT = 163, PAINT_SLAB = 164, PAINT_STAIRS = 165, PAINT_UPRIGHT = 166, GLASS_BLUE = 167, GLASS_LIGHT_BLUE = 168, GLASS_GREEN = 169,
        GLASS_BROWN = 170, POLISHED_GRANITE = 171, POLISHED_DIORITE = 172, DEEPSLATE_BRICKS = 173, RED_SANDSTONE = 174, BROWN_TERRACOTTA = 175,
        GREEN_TERRACOTTA = 176, COPPER_STAIRS = 177, MUD_BRICK_STAIRS = 178, BRICK_SLAB = 179, DEEPSLATE_SLAB = 180, PRISMARINE_SLAB = 181,
        COPPER_SLAB = 182, MUD_BRICK_SLAB = 183;

    /** Not blocks but creatures that live there: they are spawned once, with the chunk. */
    public static final int VILLAGER = 250, CHILD = 251, GOLEM = 252, CAT = 253, SHEEP = 254, CHICKEN = 255, CREATURES = 250;

    public static final int NORTH = 0, EAST = 1, SOUTH = 2, WEST = 3;

    /** Loot tables of chests and barrels ({@code terravasta:chests/...}); index 0 is none. */
    public static final String[] LOOT = {null, "city_house", "city_apartment", "city_tower", "cabin", "farm", "ruin", "station", "outpost",
        "city_mall", "city_shop", "city_police", "city_fire_station", "city_hospital", "city_village"};
    public static final int LOOT_HOUSE = 1, LOOT_APARTMENT = 2, LOOT_TOWER = 3, LOOT_CABIN = 4, LOOT_FARM = 5, LOOT_RUIN = 6, LOOT_STATION = 7,
        LOOT_OUTPOST = 8, LOOT_MALL = 9, LOOT_SHOP = 10, LOOT_POLICE = 11, LOOT_FIRE = 12, LOOT_HOSPITAL = 13, LOOT_VILLAGE = 14;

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

    /**
     * The other form of a block, in the bits fences use for their connections: 1 is the upper half of a door, the head of a
     * bed, a slab, stair or trapdoor at the top of its block, a lantern that stands, a campfire that burns; 2 is open.
     */
    public static int form(final int code, final int form) {
        return code | form << 10;
    }

    /** A fence, wall or pane that joins whatever it finds beside it once the chunk is done. */
    public static int join(final int mat) {
        return mat | 1 << 8;
    }

    /** Fence connection bits (north 1, east 2, south 4, west 8). */
    public static int links(final int code) {
        return (code >> 10) & 15;
    }

    /** What the paint of the cities looks like: one colour, its lower half mixed with another, papered on the inside, or with a pattern. */
    public static final int PLAIN = 0, FADED = 1, PAPERED = 2, PATTERNED = 3;

    /** The number of a painted design: two dye colours (0-15), one of four woods and how they are put on. */
    public static int design(final int first, final int second, final int wood, final int how) {
        return first & 15 | (second & 15) << 4 | (wood & 3) << 8 | (how & 3) << 10;
    }

    /** A painted block of a design; its front looks towards {@code dir} (stairs: the way up). */
    public static int paint(final int mat, final int design, final int dir) {
        return mat | dir << 8 | design << 14;
    }

    /** The design of a painted block. */
    public static int design(final int code) {
        return (code >> 14) & 4095;
    }

    public static boolean painted(final int code) {
        return id(code) >= PAINT && id(code) <= PAINT_UPRIGHT;
    }

    /** The dyes as they come out of a paint bucket, in Minecraft's order. */
    public static final int[] DYES = {0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52, 0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432,
        0x5E7C16, 0xB02E26, 0x1D1D21};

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
