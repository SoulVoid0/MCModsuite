package dev.soulvoid.terravasta.client;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;

import dev.soulvoid.terravasta.Config;
import dev.soulvoid.terravasta.TerraVasta;
import dev.soulvoid.terravasta.client.gl.Gl;
import dev.soulvoid.terravasta.client.gl.Program;
import dev.soulvoid.terravasta.client.gl.Targets;
import dev.soulvoid.terravasta.core.terrain.TerrainModel;
import dev.soulvoid.terravasta.core.weather.WeatherField;
import dev.soulvoid.terravasta.net.TvClientState;
import dev.soulvoid.terravasta.weather.LocalWeather;

/** Runs the passes at the right render stages: sky + far terrain, clouds, post effects. */
public final class TvRenderer {

    public static final TvRenderer INSTANCE = new TvRenderer();

    private final Targets targets = new Targets();
    private final FarTerrain far = new FarTerrain();
    private final Atmosphere atmo = new Atmosphere();
    private Program sky, lod, composite, clouds, post;
    private boolean broken;

    // per frame
    private boolean effects, lodDrawn, cloudsDrawn, frameOk;
    private float spooky;
    private Matrix4f proj, view, lodProj;
    private double camX, camY, camZ;
    private float pt;
    private TerrainModel model;
    private float lodFar;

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
            && mc.level.effects().skyType() == DimensionSpecialEffects.SkyType.NORMAL && !broken && !shaderpack();
    }

    /** Clouds were drawn in the last frame (diagnostics). */
    public boolean cloudsDrawn() {
        return cloudsDrawn;
    }

    public float spooky() {
        return Config.get(Config.SPOOKY, false) ? Config.get(Config.SPOOKY_DARKNESS, 0.55).floatValue() : 0f;
    }

    public static final int AFTER_SKY = 0, AFTER_WEATHER = 1, AFTER_LEVEL = 2;

    /** What the render hooks pass in: camera, view rotation, projection and partial tick of this frame. */
    public record Frame(net.minecraft.client.Camera camera, Matrix4f modelView, Matrix4f proj, float partialTick) {}

    /** Called from the LevelRenderer hooks (mixin), the same on every loader. */
    public void onStage(final int stage, final Frame e) {
        if (broken)
            return;
        try {
            if (stage == AFTER_SKY)
                afterSky(e);
            else if (stage == AFTER_WEATHER)
                afterWeather(e);
            else if (stage == AFTER_LEVEL)
                afterLevel(e);
        } catch (final RuntimeException ex) {
            broken = true;
            TerraVasta.LOGGER.error("[Terra Vasta] renderer disabled after an error", ex);
            Gl.restore();
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }
    }

    private void compile() {
        if (sky != null)
            return;
        sky = new Program("sky", "fullscreen.vsh", "sky.fsh");
        lod = new Program("lod", "lod.vsh", "lod.fsh");
        composite = new Program("composite", "fullscreen.vsh", "composite.fsh");
        clouds = new Program("clouds", "clouds.vsh", "clouds.fsh");
        post = new Program("post", "fullscreen.vsh", "post.fsh");
    }

    private void afterSky(final Frame e) {
        final Minecraft mc = Minecraft.getInstance();
        final ClientLevel level = mc.level;
        frameOk = false;
        effects = lodDrawn = cloudsDrawn = false;
        if (level == null || level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL)
            return;
        final boolean pack = shaderpack();
        compile();
        final RenderTarget main = mc.getMainRenderTarget();
        targets.ensure(main);
        frameOk = true;
        proj = new Matrix4f(e.proj());
        view = new Matrix4f(e.modelView());
        final Vec3 cam = e.camera().getPosition();
        camX = cam.x;
        camY = cam.y;
        camZ = cam.z;
        pt = e.partialTick();
        spooky = spooky();
        atmo.update(level, pt, spooky, ClientWeather.active()
            ? Math.max(ClientWeather.rain(pt), ClientWeather.overcast(pt) * 0.6f) : level.getRainLevel(pt));
        effects = Config.get(Config.SHADERS, true) && !pack;
        model = TvClientState.model(level.dimension().location());

        final int distance = Config.get(Config.LOD_DISTANCE, 32768);
        lodFar = distance * 1.6f + 4000f;
        final float m00 = proj.m00(), m11 = proj.m11();
        lodProj = new Matrix4f().perspective((float) (2.0 * Math.atan(1.0 / m11)), m11 / m00, 8f, lodFar);

        // clear our LOD target (depth 1 = nothing) so later passes can always sample it
        targets.bind(targets.lodFbo);
        RenderSystem.depthMask(true);
        RenderSystem.colorMask(true, true, true, true);
        GL11.glClearColor(0f, 0f, 0f, 0f);
        GL11.glClearDepth(1.0);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

        // sky
        if (effects && Config.get(Config.CUSTOM_SKY, true) && e.camera().getFluidInCamera() == FogType.NONE) {
            targets.bind(targets.mainColorFbo);
            RenderSystem.disableDepthTest();
            RenderSystem.disableBlend();
            sky.use();
            sky.m4("uInvProj", new Matrix4f(proj).invert()).m4("uInvView", new Matrix4f(view).invert());
            sky.f3("uSun", atmo.sun.x, atmo.sun.y, atmo.sun.z).f3("uMoon", atmo.moon.x, atmo.moon.y, atmo.moon.z);
            sky.f("uRain", atmo.rain).f("uMoonPhase", atmo.moonPhase).f("uStars", atmo.stars * (1f - spooky * 0.5f)).f("uSpookyS", spooky);
            Gl.fullscreen();
        }

        // far terrain
        final boolean lodOn = Config.get(Config.LOD_ENABLED, true) && model != null && (!pack || Config.get(Config.LOD_WITH_SHADERPACK, false));
        if (lodOn) {
            far.configure(model, Config.get(Config.LOD_DETAIL, 128), distance);
            far.update(camX, camZ, far.ready() ? 2 : FarTerrain.MAX_RINGS);
            targets.bind(targets.lodFbo);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LESS);
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.disableCull();
            lod.use();
            Gl.bindArray(4, far.heightArray);
            Gl.bindArray(5, far.colorArray);
            lod.i("uColors", 5);
            far.ringUniforms(lod, camX, camZ, 4);
            commonUniforms(lod);
            lod.m4("uProj", lodProj).m4("uView", view).f("uSea", model.settings.seaLevel());
            lod.f3("uAmbient", atmo.ambient.x, atmo.ambient.y, atmo.ambient.z);
            Gl.bindEmptyVao();
            final float inner = Math.max(0f, mc.options.getEffectiveRenderDistance() * 16f - 24f);
            far.draw(lod, camX, camY, camZ, inner);
            RenderSystem.enableCull();
            // put it under the vanilla terrain
            targets.bind(targets.mainColorFbo);
            RenderSystem.disableDepthTest();
            composite.use();
            Gl.bind2D(0, targets.lodColor);
            Gl.bind2D(1, targets.lodDepth);
            composite.i("uSrc", 0).i("uSrcDepth", 1);
            Gl.fullscreen();
            lodDrawn = true;
        }
        finish(main);
    }

    private void commonUniforms(final Program p) {
        p.f("uCamY", (float) camY);
        p.f3("uSunDir", atmo.light.x, atmo.light.y, atmo.light.z);
        p.f3("uSunColor", atmo.sunColor.x, atmo.sunColor.y, atmo.sunColor.z);
        p.f3("uFogColor", atmo.fog.x, atmo.fog.y, atmo.fog.z);
        p.f("uHaze", atmo.haze).f("uFar", lodFar).f("uDay", atmo.day).f("uSpooky", spooky);
    }

    private void afterWeather(final Frame e) {
        if (!frameOk || !cloudsActive())
            return;
        final Minecraft mc = Minecraft.getInstance();
        final ClientLevel level = mc.level;
        final RenderTarget main = mc.getMainRenderTarget();
        // weather field: Terra Vasta seed, or a fixed one in other worlds (global weather only)
        WeatherField f = LocalWeather.field(level);
        final boolean local = f != null;
        if (f == null)
            f = new WeatherField(model != null ? model.s : 0x5eed1234);
        targets.bind(targets.cloudFbo);
        GL30.glClearBufferfv(GL11.GL_COLOR, 1, new float[] {0f, 0f, 0f, 0f});
        RenderSystem.depthMask(true); // vanilla leaves depth writes off here, and a masked clear does nothing
        GL11.glClearDepth(1.0);
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LESS);
        RenderSystem.depthMask(true);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        GL30.glDisablei(GL11.GL_BLEND, 1);
        RenderSystem.disableCull();
        clouds.use();
        Gl.bindArray(4, far.n > 0 ? far.heightArray : 0);
        far.ringUniforms(clouds, camX, camZ, 4);
        commonUniforms(clouds);
        Clouds.weatherUniforms(clouds, f, level.getGameTime(), pt, dev.soulvoid.terravasta.weather.LocalWeather.globalRain(level), dev.soulvoid.terravasta.weather.LocalWeather.globalThunder(level),
            local && Config.showers());
        clouds.f("uBase", Config.get(Config.CLOUD_HEIGHT, 1100)).f("uCamYc", (float) camY)
            .f("uSeaC", model != null ? model.settings.seaLevel() : level.getSeaLevel());
        clouds.m4("uProj", lodProj).m4("uView", view);
        Gl.bind2D(0, main.getDepthTextureId());
        Gl.bind2D(1, targets.lodDepth);
        clouds.i("uSceneDepth", 0).i("uLodDepthTex", 1).m4("uVanillaInvProj", new Matrix4f(proj).invert())
            .f2("uScreen", targets.width, targets.height).f3("uAmbient", atmo.ambient.x, atmo.ambient.y, atmo.ambient.z)
            .f("uMaxDist", Math.min(Config.get(Config.LOD_DISTANCE, 32768), 36000));
        Gl.bindEmptyVao();
        Clouds.draw(clouds, camX, camZ, Math.min(Config.get(Config.LOD_DISTANCE, 32768), 36000));
        GL30.glEnablei(GL11.GL_BLEND, 1);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        cloudsDrawn = true;
        finish(main);
    }

    private void afterLevel(final Frame e) {
        if (!frameOk || !effects)
            return;
        final Minecraft mc = Minecraft.getInstance();
        final RenderTarget main = mc.getMainRenderTarget();
        if (!cloudsDrawn) {
            targets.bind(targets.cloudFbo);
            GL30.glClearBufferfv(GL11.GL_COLOR, 1, new float[] {0f, 0f, 0f, 0f});
        }
        targets.copyMainColor(main);
        targets.bind(targets.mainColorFbo);
        RenderSystem.disableDepthTest();
        RenderSystem.disableBlend();
        post.use();
        Gl.bind2D(0, targets.copyColor);
        Gl.bind2D(1, main.getDepthTextureId());
        Gl.bind2D(2, targets.lodDepth);
        Gl.bind2D(3, targets.cloudDist);
        Gl.bindArray(4, far.n > 0 ? far.heightArray : 0);
        post.i("uScene", 0).i("uSceneDepth", 1).i("uLodDepthTex", 2).i("uCloudDist", 3);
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
        final boolean fluid = e.camera().getFluidInCamera() != FogType.NONE;
        post.f("uRays", Config.get(Config.GODRAYS, true) ? 0.55f * atmo.day * (1f - atmo.rain * 0.8f) : 0f);
        post.f("uShadows", Config.get(Config.SHADOWS, true) ? Config.get(Config.SHADOW_STRENGTH, 0.45).floatValue() * (1f - atmo.rain * 0.6f) : 0f);
        post.f("uHazeVanilla", lodDrawn ? 1f : 0f).f("uUnderFluid", fluid ? 1f : 0f);
        Gl.fullscreen();
        finish(main);
    }

    private void finish(final RenderTarget main) {
        Gl.restore();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        main.bindWrite(true);
    }

    public FarTerrain far() {
        return far;
    }

    public void reset() {
        far.invalidate();
    }

    @SuppressWarnings("unused")
    private static final Vector3f UNUSED = new Vector3f();
}
