package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class WallpaperZoomHook {
    private static final AtomicInteger sZoomLogs = new AtomicInteger(0);
    private static final AtomicInteger sStartLogs = new AtomicInteger(0);
    private static final float MIN_ACTIVE_ZOOM_OUT = 0.10f;

    public static void install(ClassLoader cl, final String pkg) {
        hookWallpaperManagerZoom(cl, pkg);
        hookLauncherWallpaperHelper(cl, pkg);
        hookGestureWallpaperDiag(cl, pkg);
    }

    private static void hookWallpaperManagerZoom(ClassLoader cl, final String pkg) {
        Class<?> wmCls = XposedHelpers.findClassIfExists("android.app.WallpaperManager", cl);
        if (wmCls == null) return;
        for (Method m : wmCls.getDeclaredMethods()) {
            if (!"setWallpaperZoomOut".equals(m.getName())) continue;
            Class<?>[] pt = m.getParameterTypes();
            if (pt.length == 2 && pt[1] == float.class) {
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            Object arg = param.args[1];
                            if (!(arg instanceof Float)) return;
                            float z = (Float) arg;
                            if (z > 0.001f && z < MIN_ACTIVE_ZOOM_OUT) {
                                param.args[1] = MIN_ACTIVE_ZOOM_OUT;
                                if (sZoomLogs.getAndIncrement() < 12) {
                                    XposedBridge.log(HookEntry.TAG + ": zoomOut " + z + " -> " + MIN_ACTIVE_ZOOM_OUT + " (" + pkg + ")");
                                }
                            }
                        }
                    });
                } catch (Throwable ignored) {}
            }
        }
    }

    private static void hookLauncherWallpaperHelper(ClassLoader cl, final String pkg) {
        Class<?> helper = XposedHelpers.findClassIfExists(
                "com.android.quickstep.VivoLauncherOrWallpaperScaleHelper", cl);
        if (helper == null) return;
        for (Method m : helper.getDeclaredMethods()) {
            if ("cancelRecentWallpaperScaleAnim".equals(m.getName())
                    && (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class)) {
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(false));
                    XposedBridge.log(HookEntry.TAG + ": Blocked cancelRecentWallpaperScaleAnim (" + pkg + ")");
                } catch (Throwable ignored) {}
            }
        }
    }

    private static void hookGestureWallpaperDiag(ClassLoader cl, final String pkg) {
        Class<?> ctrl = XposedHelpers.findClassIfExists(
                "com.android.quickstep.gesture.otheractivity.VivoGestureAnimationController", cl);
        if (ctrl == null) return;
        for (Method m : ctrl.getDeclaredMethods()) {
            if ("startAppToHomeWallpaperScaleAnim".equals(m.getName())) {
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (sStartLogs.getAndIncrement() < 10 && param.args != null && param.args.length >= 2) {
                                XposedBridge.log(HookEntry.TAG + ": startAppToHomeWallpaperScaleAnim start="
                                        + param.args[0] + " target=" + param.args[1] + " (" + pkg + ")");
                            }
                        }
                    });
                } catch (Throwable ignored) {}
            }
        }
    }
}
