// Where Voxy has land of its own (client.VoxyMask, client.VoxyLand).
uniform sampler2D uVoxy;           // 1 = this 128 x 128 tile, wrapping round every 512 tiles
uniform sampler2D uVoxyChunks;     // 1 = this chunk, wrapping round every 2048
uniform vec2 uVoxyCam;             // the camera in those textures, in blocks
uniform vec3 uVoxyReach;           // how far from the camera each of the two counts; the height Voxy draws up to

bool voxyAt(vec2 p) {
    float d = dot(p, p);
    // chunk by chunk where that is known: SeedGen counts a tile as laid out though it left the chunks near the player to the game
    if (d < uVoxyReach.y * uVoxyReach.y)
        return texelFetch(uVoxyChunks, ivec2(floor((p + uVoxyCam) / 16.0)) & 2047, 0).r > 0.5;
    return d < uVoxyReach.x * uVoxyReach.x && texelFetch(uVoxy, ivec2(floor((p + uVoxyCam) / 128.0)) & 511, 0).r > 0.5;
}
