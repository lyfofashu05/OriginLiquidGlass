package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Method;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class WallpaperZoomHook {
    public static void install(ClassLoader cl, final String pkg) {
        Class<?> helper = XposedHelpers.findClassIfExists(
                "com.android.quickstep.VivoLauncherOrWallpaperScaleHelper", cl);
        if (helper == null) return;
        for (Method m : helper.getDeclaredMethods()) {
            if ("cancelRecentWallpaperScaleAnim".equals(m.getName())
                    && (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class)) {
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(false));
                } catch (Throwable ignored) {}
            }
        }
    }
}
