package dev.soulvoid.terravasta.client;

import java.lang.reflect.Method;

import net.neoforged.fml.ModList;

/** Other mods that take over parts of the rendering. */
public final class Compat {

    private static Object irisApi;
    private static Method irisInUse;
    private static boolean irisChecked;

    /** An Iris / Oculus shaderpack is active: our shader effects step aside. */
    public static boolean shaderpackInUse() {
        if (!irisChecked) {
            irisChecked = true;
            for (final String cls : new String[] {"net.irisshaders.iris.api.v0.IrisApi", "net.coderbot.iris.api.v0.IrisApi"}) {
                try {
                    final Class<?> c = Class.forName(cls);
                    irisApi = c.getMethod("getInstance").invoke(null);
                    irisInUse = c.getMethod("isShaderPackInUse");
                    break;
                } catch (final ReflectiveOperationException | LinkageError ignored) {
                }
            }
        }
        if (irisInUse == null)
            return false;
        try {
            return (Boolean) irisInUse.invoke(irisApi);
        } catch (final ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /** Another mod draws the clouds (Simple Clouds, Project Atmosphere, PMWeather). */
    public static boolean otherClouds() {
        final ModList m = ModList.get();
        return m.isLoaded("simpleclouds") || m.isLoaded("projectatmosphere") || m.isLoaded("pmweather");
    }

    public static boolean voxy() {
        return ModList.get().isLoaded("voxy");
    }

    private Compat() {}
}
