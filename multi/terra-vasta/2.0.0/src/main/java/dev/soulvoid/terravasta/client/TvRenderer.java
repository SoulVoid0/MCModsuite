package dev.soulvoid.terravasta.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

import com.mojang.blaze3d.pipeline.RenderTarget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.client.gl.Gl;
import dev.soulvoid.terravasta.client.gl.GlState;
import dev.soulvoid.terravasta.client.gl.GpuTimer;
import dev.soulvoid.terravasta.client.gl.Program;
import dev.soulvoid.terravasta.client.gl.Targets;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Runs the passes at the right render stages: sky + far terrain, clouds, post effects. */
public final class TvRenderer {

    public static final TvRenderer INSTANCE = new TvRenderer();

    /** Level projection of the current frame, where the render hooks cannot see it (26.x). */
    public static Matrix4f levelProjection;

    private final Targets targets = new Targets();
    private final FarTerrain far = new FarTerrain();
    private final Atmosphere atmo = new Atmosphere();
    private final Clouds cloudGrid = new Clouds();
    private final ChunkMask mask = new ChunkMask();
    private VoxyMask voxy;
    private final FarBiomes biomes = new FarBiomes();
    private final FarBuilds farBuilds = new FarBuilds();
    private Program sky, lod, tree, builds, composite, clouds, cloudUp, keep, water, post;
    private boolean broken;
    private final GpuTimer landTime = new GpuTimer(), cloudTime = new GpuTimer(), waterTime = new GpuTimer(), postTime = new GpuTimer();

    // per frame
    private boolean effects, lodDrawn, cloudsDrawn, waterKept, frameOk;
    private float spooky;
    private Matrix4f proj, view, lodProj;
    private double camX, camY, camZ;
    private float pt;
    private TerrainModel model;
    private float lodFar;
    private boolean zeroToOne;

    public static boolean shaderpack() {
        return Compat.shaderpackInUse();
    }

    /** Our sky / post effects run this frame. */
    public boolean effectsActive() {
        return effects;
    }

    /** Far terrain is drawn (vanilla fog moves out). */
    public boolean lodActive() {
        return lodDrawn;
    }

    public boolean cloudsActive() {
        final Minecraft mc = Minecraft.getInstance();
        return Config.get(Config.CLOUDS, true) && !Compat.otherClouds() && mc.level != null
            && ClientMc.overworldSky(mc.level) && !broken && !shaderpack();
    }

    /** Clouds were drawn in the last frame (diagnostics). */
    public boolean cloudsDrawn() {
        return cloudsDrawn;
    }

    public float spooky() {
        return Config.get(Config.SPOOKY, false) ? Config.get(Config.SPOOKY_DARKNESS, 0.55).floatValue() : 0f;
    }

    public static final int AFTER_SKY = 0, AFTER_WEATHER = 1, AFTER_LEVEL = 2, BEFORE_WATER = 3, AFTER_WATER = 4;

    /** What the render hooks pass in: camera, view rotation, projection and partial tick of this frame. */
    public record Frame(Vec3 cameraPos, boolean underFluid, Matrix4f modelView, Matrix4f proj, float partialTick) {}

    /** Called from the LevelRenderer hooks (mixin), the same on every loader. */
    public void onStage(final int stage, final Frame e) {
        if (broken)
            return;
        final int[] pixelBuffers = GlState.noPixelBuffers();
        GlState.scissorOff();
        GlState.colorMaskAll();
        try {
            final GpuTimer timer = stage == AFTER_SKY ? landTime : stage == AFTER_WEATHER ? cloudTime : stage == AFTER_LEVEL ? postTime : waterTime;
            timer.begin();
            if (stage == AFTER_SKY)
                afterSky(e);
            else if (stage == AFTER_WEATHER)
                afterWeather(e);
            else if (stage == AFTER_LEVEL)
                afterLevel(e);
            else if (stage == BEFORE_WATER)
                beforeWater(e);
            else if (stage == AFTER_WATER)
                afterWater(e);
            timer.end();
        } catch (final RuntimeException ex) {
            broken = true;
            GL11.glDisable(GL32.GL_DEPTH_CLAMP);
            GL11.glDisable(GL30.GL_CLIP_DISTANCE0);
            TerraVasta.LOGGER.error("[Terra Vasta] renderer disabled after an error", ex);
            Gl.restore();
            GlState.restoreMain(ClientMc.mainTarget());
        } finally {
            GlState.restorePixelBuffers(pixelBuffers);
        }
    }

    /** How many tiles of land are left to Voxy right now. */
    public int voxyTiles() {
        return voxy == null ? 0 : voxy.drawn();
    }

    /** How many chunks Voxy has round here. */
    public int voxyChunks() {
        return voxy == null ? 0 : voxy.land.chunks();
    }

    private void compile() {
        if (sky != null)
            return;
        sky = new Program("sky", "fullscreen.vsh", "sky.fsh");
        voxy = new VoxyMask();
        final String variant = voxy.on() ? "VOXY" : "";
        lod = new Program("lod", "lod.vsh", "lod.fsh", variant);
        tree = new Program("tree", "tree.vsh", "lod.fsh", variant);
        builds = new Program("builds", "builds.vsh", "lod.fsh", variant);
        composite = new Program("composite", "fullscreen.vsh", "composite.fsh");
        clouds = new Program("clouds", "fullscreen.vsh", "clouds.fsh");
        cloudUp = new Program("cloudup", "fullscreen.vsh", "cloudup.fsh");
        keep = new Program("keep", "fullscreen.vsh", "keep.fsh");
        water = new Program("water", "fullscreen.vsh", "water.fsh");
        post = new Program("post", "fullscreen.vsh", "post.fsh");
    }

    private void afterSky(final Frame e) {
        final Minecraft mc = Minecraft.getInstance();
        final ClientLevel level = mc.level;
        frameOk = false;
        effects = lodDrawn = cloudsDrawn = waterKept = false;
        VoxyDepth.begin(0);
        if (level == null || !ClientMc.overworldSky(level))
            return;
        final RenderTarget main = ClientMc.mainTarget();
        if (!GlState.available(main))
            return;
        GlState.scissorOff();
        final boolean pack = shaderpack();
        compile();
        targets.ensure(main);
        frameOk = true;
        proj = new Matrix4f(e.proj());
        view = new Matrix4f(e.modelView());
        final Vec3 cam = e.cameraPos();
        camX = cam.x;
        camY = cam.y;
        camZ = cam.z;
        pt = e.partialTick();
        spooky = spooky();
        atmo.update(level, pt, spooky, ClientWeather.active()
            ? Math.max(ClientWeather.rain(pt), ClientWeather.overcast(pt) * 0.6f) : level.getRainLevel(pt));
        effects = Config.get(Config.SHADERS, true) && !pack;
        model = TvClientState.model(level.dimension().location());
        zeroToOne = GlState.zeroToOne();

        final int distance = Config.get(Config.LOD_DISTANCE, 65536);
        lodFar = distance * 1.6f + 4000f;
        lodProj = lodProjection(proj, lodFar, zeroToOne);

        VoxyDepth.begin(targets.clearVoxyDist());
        VoxyTint.frame(model, camX, camZ, Config.get(Config.LOD_ENABLED, true) && !far.ready());

        // clear our LOD target (depth 1 = nothing) so later passes can always sample it
        targets.bind(targets.lodFbo);
        GlState.depthMask(true);
        GlState.colorMaskAll();
        GL11.glClearColor(0f, 0f, 0f, 0f);
        GL11.glClearDepth(1.0);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

        // sky
        if (effects && Config.get(Config.CUSTOM_SKY, true) && !e.underFluid()) {
            targets.bind(targets.mainColorFbo);
            GlState.depthTest(false);
            GlState.blend(false);
            sky.use();
            sky.m4("uInvProj", new Matrix4f(proj).invert()).m4("uInvView", new Matrix4f(view).invert());
            sky.f3("uSun", atmo.sun.x, atmo.sun.y, atmo.sun.z).f3("uMoon", atmo.moon.x, atmo.moon.y, atmo.moon.z);
            sky.f("uRain", atmo.rain).f("uMoonPhase", atmo.moonPhase).f("uStars", atmo.stars * (1f - spooky * 0.5f)).f("uSpookyS", spooky);
            Gl.fullscreen();
        }

        // far terrain
        // under water nothing past the water fog can be seen (client.Underwater): no far terrain
        final boolean lodOn = Config.get(Config.LOD_ENABLED, true) && model != null && (!pack || Config.get(Config.LOD_WITH_SHADERPACK, false))
            && !e.underFluid();
        if (lodOn) {
            far.configure(model, Config.get(Config.LOD_DETAIL, 128), distance);
            far.update(camX, camZ, far.ready() ? 1 : FarTerrain.MAX_RINGS);
            biomes.frame(model, level.dimension(), far.tex, far.rings);
            for (int L = 0; L < far.rings; L++)
                biomes.request(L, far.originX[L], far.originZ[L], far.cell[L]);
            targets.bind(targets.lodFbo);
            GlState.depthTest(true);
            GlState.depthFunc(GL11.GL_LESS);
            GlState.depthMask(true);
            GlState.blend(false);
            GlState.cull(false);
            lod.use();
            Gl.bindArray(4, far.heightArray);
            Gl.bindArray(5, far.colorArray);
            lod.i("uColors", 5);
            far.ringUniforms(lod, camX, camZ, 4);
            commonUniforms(lod);
            final Matrix4f projView = new Matrix4f(lodProj).mul(view);
            final org.joml.FrustumIntersection inView = new org.joml.FrustumIntersection(projView);
            GL11.glEnable(GL32.GL_DEPTH_CLAMP); // depth.glsl
            GL11.glEnable(GL30.GL_CLIP_DISTANCE0);
            lod.m4("uProjView", projView).f("uSea", model.settings.seaLevel()).i("uPlanet", model.geo() == null ? 0 : 1);
            Gl.bindEmptyVao();
            mask.update(mc, level, camX, camZ);
            voxy.update(level, camX, camZ);
            voxy.land.update(level, model, camX, camZ);
            if (voxy.on()) {
                Gl.bind2D(10, voxy.texture());
                Gl.bind2D(11, voxy.land.texture());
            }
            voxy.uniforms(lod, camX, camZ);
            Gl.bind2D(6, mask.texture());
            lod.i("uMask", 6).f2("uMaskRel", (float) (mask.originCX * 16.0 - camX), (float) (mask.originCZ * 16.0 - camZ))
                // vanilla draws sections at most render distance above / below the camera: fill in under that
                .f("uVanillaFloor", (float) (((int) Math.floor(camY) >> 4) - Minecraft.getInstance().options.getEffectiveRenderDistance()) * 16f);
            Gl.bindArray(7, biomes.biomeTex);
            Gl.bind2D(8, biomes.paletteTex);
            lod.i("uTreeRings", biomes.active() && Config.get(Config.LOD_TREES, true) ? FarBiomes.TREE_RINGS : 0);
            far.draw(lod, biomes, inView, camX, camY, camZ, 0);
            if (voxy.on()) {
                targets.copyGround();
                // and the water over it: where only a part of a sea is loaded, Voxy's water ends in walls down to its floor
                targets.bind(targets.groundFbo);
                far.draw(lod, biomes, inView, camX, camY, camZ, 1);
                targets.bind(targets.lodFbo);
                VoxyDepth.ground(targets.groundDepth, projView, lodFar);
            }
            if (biomes.active() && (Config.get(Config.LOD_TREES, true) || Config.get(Config.LOD_STRUCTURES, true))) {
                tree.use();
                commonUniforms(tree);
                far.ringUniforms(tree, camX, camZ, 4);
                Gl.bindArray(9, biomes.treeTex);
                tree.i("uTrees", 9).i("uPalette", 8).i("uMask", 6)
                    .f2("uMaskRel", (float) (mask.originCX * 16.0 - camX), (float) (mask.originCZ * 16.0 - camZ));
                tree.m4("uProjView", projView);
                voxy.uniforms(tree, camX, camZ);
                far.drawTrees(tree, biomes, inView, camX, camY, camZ);
                lod.use();
            }
            // what players have built, finer than the terrain around it
            if (Config.get(Config.LOD_BUILDS, true)) {
                builds.use();
                commonUniforms(builds);
                far.ringUniforms(builds, camX, camZ, 4);
                builds.i("uMask", 6).f2("uMaskRel", (float) (mask.originCX * 16.0 - camX), (float) (mask.originCZ * 16.0 - camZ));
                builds.m4("uProjView", projView);
                voxy.uniforms(builds, camX, camZ);
                farBuilds.draw(builds, level.dimension().location(), camX, camY, camZ,
                    Minecraft.getInstance().options.getEffectiveRenderDistance(), distance, inView);
                lod.use();
            }
            // water surfaces over the sea floor
            GlState.blend(true);
            GlState.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            far.draw(lod, biomes, inView, camX, camY, camZ, 1);
            GL11.glDisable(GL32.GL_DEPTH_CLAMP);
            GL11.glDisable(GL30.GL_CLIP_DISTANCE0);
            GlState.blend(false);
            GlState.cull(true);
            // put it under the vanilla terrain
            targets.bind(targets.mainColorFbo);
            GlState.depthTest(false);
            composite.use();
            Gl.bind2D(0, targets.lodColor);
            Gl.bind2D(1, targets.lodDepth);
            composite.i("uSrc", 0).i("uSrcDepth", 1);
            Gl.fullscreen();
            lodDrawn = true;
        }
        finish(main);
    }

    /**
     * Our far-plane projection with the same view bobbing / hurt tilt as vanilla's. Vanilla's projection is
     * P * B (P a plain perspective, B the bobbing rotation + translation), so B's rows come straight out of it:
     * row 0 = proj row 0 / P.m00, row 1 = proj row 1 / P.m11, row 2 = -proj row 3; P.m00 and P.m11 are the
     * lengths of those rows because B's rotation rows are unit vectors.
     */
    static Matrix4f lodProjection(final Matrix4f proj, final float far, final boolean zeroToOne) {
        final float m00 = (float) Math.sqrt(proj.m00() * proj.m00() + proj.m10() * proj.m10() + proj.m20() * proj.m20());
        final float m11 = (float) Math.sqrt(proj.m01() * proj.m01() + proj.m11() * proj.m11() + proj.m21() * proj.m21());
        final Matrix4f bob = new Matrix4f(
            proj.m00() / m00, proj.m01() / m11, -proj.m03(), 0f,
            proj.m10() / m00, proj.m11() / m11, -proj.m13(), 0f,
            proj.m20() / m00, proj.m21() / m11, -proj.m23(), 0f,
            proj.m30() / m00, proj.m31() / m11, -proj.m33(), 1f);
        return new Matrix4f().perspective((float) (2.0 * Math.atan(1.0 / m11)), m11 / m00, 8f, far, zeroToOne).mul(bob);
    }

    private void commonUniforms(final Program p) {
        p.f("uCamY", (float) camY);
        p.f("uTopY", model != null ? model.settings.seaLevel() + model.settings.mountainHeight() * 1.25f + 400f : 2100f);
        p.f2("uDepthMode", GlState.reversedDepth() ? 1f : 0f, zeroToOne ? 1f : 0f);
        p.f3("uSunDir", atmo.light.x, atmo.light.y, atmo.light.z);
        p.f3("uSunColor", atmo.sunColor.x, atmo.sunColor.y, atmo.sunColor.z);
        p.f3("uFogColor", atmo.fog.x, atmo.fog.y, atmo.fog.z);
        p.f3("uLight", FarLight.r(), FarLight.g(), FarLight.b());
        // only what the post pass also does to the chunks near by
        p.f("uShadows", effects && Config.get(Config.SHADOWS, true)
            ? Config.get(Config.SHADOW_STRENGTH, 0.45).floatValue() * (1f - atmo.rain * 0.6f) : 0f);
        p.f("uHaze", atmo.haze).f("uFar", lodFar).f("uDay", atmo.day).f("uSpooky", spooky);
    }

    private void afterWeather(final Frame e) {
        if (!frameOk || !cloudsActive() || e.underFluid())
            return;
        final Minecraft mc = Minecraft.getInstance();
        final ClientLevel level = mc.level;
        final RenderTarget main = ClientMc.mainTarget();
        GlState.scissorOff();
        // weather field: Terra Vasta seed, or a fixed one in other worlds (global weather only)
        WeatherField f = LocalWeather.field(level);
        final boolean local = f != null;
        if (f == null)
            f = new WeatherField(model != null ? model.s : 0x5eed1234);
        final float rainG = dev.soulvoid.terravasta.weather.LocalWeather.globalRain(level);
        final float thunderG = dev.soulvoid.terravasta.weather.LocalWeather.globalThunder(level);
        cloudGrid.update(f, ClientWeather.clock(pt), rainG, thunderG, local && Config.showers(), camX, camZ);

        // clouds march at half resolution (the most expensive pass), then get scaled up onto the frame
        targets.bindHalf(targets.cloudHalfFbo);
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, new float[] {0f, 0f, 0f, 0f});
        GL30.glClearBufferfv(GL11.GL_COLOR, 1, new float[] {0f, 0f, 0f, 0f});
        GlState.depthTest(false);
        GlState.depthMask(false);
        GlState.blend(false);
        clouds.use();
        commonUniforms(clouds);
        cloudGrid.gridUniforms(clouds, 4, camX, camZ);
        Gl.bind2D(0, GlState.depthId(main));
        Gl.bind2D(1, targets.lodDepth);
        final int maxDist = Math.min(Config.get(Config.LOD_DISTANCE, 65536), 60000);
        voxyDistance(clouds);
        clouds.i("uSceneDepth", 0).i("uLodDepthTex", 1)
            .m4("uVanillaInvProj", new Matrix4f(proj).invert())
            .m4("uInvProj", new Matrix4f(lodProj).invert()).m4("uInvView", new Matrix4f(view).invert())
            .f("uBaseRel", (float) (Config.get(Config.CLOUD_HEIGHT, 1100) - camY))
            .f3("uAmbient", atmo.ambient.x, atmo.ambient.y, atmo.ambient.z)
            .f("uMaxDist", maxDist)
            .ui("uVoxSeed", f.seed() * 31 + 7);
        Gl.fullscreen();
        targets.bind(targets.mainColorFbo);
        GlState.blend(true);
        GlState.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        cloudUp.use();
        Gl.bind2D(0, targets.cloudHalfColor);
        cloudUp.i("uSrc", 0);
        Gl.fullscreen();
        GlState.blend(false);
        GlState.depthMask(true);
        GlState.depthTest(true);
        cloudsDrawn = true;
        finish(main);
    }

    /** For tv_voxyDist in the shaders. */
    private void voxyDistance(final Program p) {
        if (VoxyDepth.wrote())
            org.lwjgl.opengl.GL42.glMemoryBarrier(org.lwjgl.opengl.GL42.GL_TEXTURE_FETCH_BARRIER_BIT); // Voxy's last step wrote it as an image
        Gl.bind2D(5, targets.voxyDist);
        p.i("uVoxyDist", 5);
    }

    /** The game draws its water next: keep what lies under it. */
    private void beforeWater(final Frame e) {
        if (!frameOk || !effects || model == null || e.underFluid())
            return;
        final RenderTarget main = ClientMc.mainTarget();
        targets.bind(targets.bedFbo());
        GlState.depthTest(false);
        GlState.depthMask(false);
        GlState.blend(false);
        keep.use();
        Gl.bind2D(0, GlState.colorId(main));
        Gl.bind2D(1, GlState.depthId(main));
        keep.i("uSrc", 0).i("uSrcDepth", 1);
        Gl.fullscreen();
        waterKept = true;
        finish(main);
    }

    /** Where the game draws its water with Fabulous graphics: a layer of its own, laid over the picture later. Null otherwise. */
    private RenderTarget waterLayer() {
        final Minecraft mc = Minecraft.getInstance();
        final RenderTarget own = Minecraft.useShaderTransparency() ? mc.levelRenderer.getTranslucentTarget() : null;
        return own != null && own.width == targets.width && own.height == targets.height ? own : null;
    }

    /** The game has drawn its water: the deeper it is, the less of its floor shows (water.fsh). */
    private void afterWater(final Frame e) {
        if (!waterKept)
            return;
        waterKept = false;
        final RenderTarget main = ClientMc.mainTarget();
        final RenderTarget own = waterLayer(), drawn = own == null ? main : own;
        final int into = own == null ? targets.mainColorFbo : own.frameBufferId;
        targets.copyColor(into);
        targets.bind(into);
        GlState.depthTest(false);
        GlState.depthMask(false);
        GlState.blend(false);
        water.use();
        commonUniforms(water);
        Gl.bind2D(0, targets.copyColor);
        Gl.bind2D(1, GlState.depthId(drawn));
        Gl.bind2D(2, targets.bedColor);
        Gl.bind2D(3, targets.bedDepth);
        water.i("uAfter", 0).i("uAfterDepth", 1).i("uBefore", 2).i("uBeforeDepth", 3).i("uLayer", own == null ? 0 : 1)
            .m4("uInvProj", new Matrix4f(proj).invert()).m4("uInvView", new Matrix4f(view).invert())
            .f2("uPixel", 1f / targets.width, 1f / targets.height)
            .f("uPixelAngle", 2f / (targets.height * (float) Math.sqrt(proj.m01() * proj.m01() + proj.m11() * proj.m11() + proj.m21() * proj.m21())));
        Gl.fullscreen();
        finish(main);
    }

    private void afterLevel(final Frame e) {
        if (!frameOk || !effects)
            return;
        final Minecraft mc = Minecraft.getInstance();
        final RenderTarget main = ClientMc.mainTarget();
        GlState.scissorOff();
        if (!cloudsDrawn) {
            targets.bindHalf(targets.cloudHalfFbo);
            GL30.glClearBufferfv(GL11.GL_COLOR, 1, new float[] {0f, 0f, 0f, 0f});
        }
        targets.copyMainColor(main);
        targets.bind(targets.mainColorFbo);
        GlState.depthTest(false);
        GlState.blend(false);
        post.use();
        Gl.bind2D(0, targets.copyColor);
        Gl.bind2D(1, GlState.depthId(main));
        Gl.bind2D(2, targets.lodDepth);
        Gl.bind2D(3, targets.cloudHalfDist);
        Gl.bindArray(4, far.n > 0 ? far.heightArray : 0);
        post.i("uScene", 0).i("uSceneDepth", 1).i("uLodDepthTex", 2).i("uCloudDist", 3).i("uCloudColor", 6);
        Gl.bind2D(6, targets.cloudHalfColor);
        final RenderTarget own = waterLayer();
        Gl.bind2D(9, GlState.depthId(own == null ? main : own));
        post.i("uWaterDepth", 9);
        voxyDistance(post);
        far.ringUniforms(post, camX, camZ, 4);
        if (model == null || !lodDrawn)
            post.i("uRings", 0);
        commonUniforms(post);
        final Matrix4f invProj = new Matrix4f(proj).invert();
        final Matrix4f invView = new Matrix4f(view).invert();
        post.m4("uInvProj", invProj).m4("uInvView", invView).m4("uProjView", new Matrix4f(proj).mul(view));
        post.f2("uScreen", targets.width, targets.height);
        // sun on screen
        final Vector4f s = new Vector4f(atmo.sun.x * 1000f, atmo.sun.y * 1000f, atmo.sun.z * 1000f, 1f);
        new Matrix4f(proj).mul(view).transform(s);
        final boolean front = s.w > 0f;
        post.f3("uSunScreen", front ? s.x / s.w * 0.5f + 0.5f : 0f, front ? s.y / s.w * 0.5f + 0.5f : 0f, front && atmo.sun.y > -0.05f ? 1f : 0f);
        final boolean fluid = e.underFluid();
        post.f("uRays", Config.get(Config.GODRAYS, true) ? 0.55f * atmo.day * (1f - atmo.rain * 0.8f) : 0f);
        post.f("uHazeVanilla", lodDrawn ? 1f : 0f).f("uUnderFluid", fluid ? 1f : 0f);
        post.f("uDeepGrey", fluid ? deepGrey(e) : 0f);
        Gl.fullscreen();
        finish(main);
    }

    /** How much colour the dark deep sea takes away (0 = none); light where the player is brings some of it back. */
    private static float deepGrey(final Frame e) {
        if (!Config.get(Config.DEEP_GREY, true))
            return 0f;
        final Minecraft mc = Minecraft.getInstance();
        final boolean water = mc.gameRenderer.getMainCamera().getFluidInCamera() == net.minecraft.world.level.material.FogType.WATER;
        final float light = Underwater.light(water);
        if (light < 0f || mc.level == null)
            return 0f;
        // full colour down to where a quarter of the daylight is left, all grey in the dark
        final float dark = 1f - (float) Math.sqrt(Math.max(0f, Math.min(1f, light * 4f)));
        if (dark <= 0f)
            return 0f;
        final net.minecraft.core.BlockPos p = net.minecraft.core.BlockPos.containing(e.cameraPos());
        final int lamp = Math.max(mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, p), DynamicLights.levelAt(p));
        return dark * (1f - 0.7f * lamp / 15f);
    }

    private void finish(final RenderTarget main) {
        Gl.restore();
        GlState.depthTest(true);
        GlState.depthMask(true);
        GlState.depthFunc(GL11.GL_LEQUAL);
        GlState.restoreMain(main);
    }

    /** Time per frame of the mod's passes since the last call (diagnostics, see {@link GpuTimer}). */
    public String times() {
        return "sky and far land " + landTime.take() + ", water " + waterTime.take() + ", clouds " + cloudTime.take() + ", post " + postTime.take();
    }

    public FarTerrain far() {
        return far;
    }

    public void reset() {
        far.invalidate();
        biomes.shutdown();
        farBuilds.free();
    }

    /** Built-block cubes drawn in the far terrain last frame (diagnostics). */
    public int farBuildsDrawn() {
        return farBuilds.drawnLast();
    }

    @SuppressWarnings("unused")
    private static final Vector3f UNUSED = new Vector3f();
}
