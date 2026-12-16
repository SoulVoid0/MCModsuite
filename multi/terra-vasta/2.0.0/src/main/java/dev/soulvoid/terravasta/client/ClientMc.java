package dev.soulvoid.terravasta.client;

import com.mojang.blaze3d.pipeline.RenderTarget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Client calls whose names or shapes changed between Minecraft versions. */
public final class ClientMc {

    public static RenderTarget mainTarget() {



        return Minecraft.getInstance().getMainRenderTarget();

    }

    public static Vec3 cameraPos() {





        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();

    }

    /** The level has the normal overworld sky (sun, moon, stars). */
    public static boolean overworldSky(final ClientLevel level) {





        return level.effects().skyType() == net.minecraft.client.renderer.DimensionSpecialEffects.SkyType.NORMAL;

    }

    /** Sun angle in radians (0 = noon), as the vanilla sky uses it. */
    public static float sunAngle(final ClientLevel level, final float pt) {










        return level.getSunAngle(pt);

    }

    /** Moon phase 0..7. */
    public static int moonPhase(final ClientLevel level, final float pt) {










        return level.getMoonPhase();

    }

    /** Message above the hotbar. */
    public static void actionBar(final Component msg) {
        final Minecraft mc = Minecraft.getInstance();
        if (mc.player == null)
            return;



        mc.player.displayClientMessage(msg, true);

    }

    private ClientMc() {}
}
