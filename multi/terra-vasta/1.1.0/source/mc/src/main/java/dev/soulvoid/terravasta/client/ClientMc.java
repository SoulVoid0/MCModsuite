package dev.soulvoid.terravasta.client;

import com.mojang.blaze3d.pipeline.RenderTarget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Client calls whose names or shapes changed between Minecraft versions. */
public final class ClientMc {

    public static RenderTarget mainTarget() {
//#if MC >= 260200
        return Minecraft.getInstance().gameRenderer.mainRenderTarget();
//#else
//$$        return Minecraft.getInstance().getMainRenderTarget();
//#endif
    }

    public static Vec3 cameraPos() {
//#if MC >= 260200
        return Minecraft.getInstance().gameRenderer.mainCamera().position();
//#elseif MC >= 12106
//$$        return Minecraft.getInstance().gameRenderer.getMainCamera().position();
//#else
//$$        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
//#endif
    }

    /** The level has the normal overworld sky (sun, moon, stars). */
    public static boolean overworldSky(final ClientLevel level) {
//#if MC >= 12111
        return level.dimensionType().skybox() == net.minecraft.world.level.dimension.DimensionType.Skybox.OVERWORLD;
//#elseif MC >= 12106
//$$        return level.effects().skyType() == net.minecraft.client.renderer.DimensionSpecialEffects.SkyType.OVERWORLD;
//#else
//$$        return level.effects().skyType() == net.minecraft.client.renderer.DimensionSpecialEffects.SkyType.NORMAL;
//#endif
    }

    /** Sun angle in radians (0 = noon), as the vanilla sky uses it. */
    public static float sunAngle(final ClientLevel level, final float pt) {
//#if MC >= 12111
        return Minecraft.getInstance().gameRenderer
//#if MC >= 260200
            .mainCamera()
//#else
//$$            .getMainCamera()
//#endif
            .attributeProbe()
            .getValue(net.minecraft.world.attribute.EnvironmentAttributes.SUN_ANGLE, pt) * (float) (Math.PI / 180.0);
//#else
//$$        return level.getSunAngle(pt);
//#endif
    }

    /** Moon phase 0..7. */
    public static int moonPhase(final ClientLevel level, final float pt) {
//#if MC >= 12111
        return Minecraft.getInstance().gameRenderer
//#if MC >= 260200
            .mainCamera()
//#else
//$$            .getMainCamera()
//#endif
            .attributeProbe()
            .getValue(net.minecraft.world.attribute.EnvironmentAttributes.MOON_PHASE, pt).index();
//#else
//$$        return level.getMoonPhase();
//#endif
    }

    /** Message above the hotbar. */
    public static void actionBar(final Component msg) {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null)
            return;
//#if MC >= 260100
        mc.player.sendOverlayMessage(msg);
//#else
//$$        mc.player.displayClientMessage(msg, true);
//#endif
    }

    private ClientMc() {}
}
