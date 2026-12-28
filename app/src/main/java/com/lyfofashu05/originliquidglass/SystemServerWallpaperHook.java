package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class SystemServerWallpaperHook {
    private static final AtomicInteger sLogs = new AtomicInteger(0);
    private static final float MIN_ACTIVE_ZOOM = 0.12f;

    public static void install(ClassLoader cl) {
        Class<?> wc = XposedHelpers.findClassIfExists(
                "com.android.server.wm.WallpaperController", cl);
        if (wc == null) {
            XposedBridge.log(HookEntry.TAG + ": WallpaperController not found in system_server");
            return;
        }

        for (Method m : wc.getDeclaredMethods()) {
            String name = m.getName();
            Class<?>[] pt = m.getParameterTypes();

            if ("setShouldZoomOutWallpaper".equals(name)
                    && pt.length == 2 && pt[1] == boolean.class) {
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            param.args[1] = Boolean.TRUE;
                        }
                    });
                    XposedBridge.log(HookEntry.TAG + ": Hooked WC.setShouldZoomOutWallpaper -> true");
                } catch (Throwable ignored) {}
            } else if ("setWallpaperZoomOut".equals(name)
                    && pt.length == 2 && pt[1] == float.class) {
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            Object arg = param.args[1];
                            if (!(arg instanceof Float)) return;
                            float z = (Float) arg;
                            if (z > 0.001f && z < MIN_ACTIVE_ZOOM) {
                                param.args[1] = MIN_ACTIVE_ZOOM;
                                if (sLogs.getAndIncrement() < 15) {
                                    XposedBridge.log(HookEntry.TAG + ": WC.zoomOut " + z + " -> " + MIN_ACTIVE_ZOOM);
                                }
                            }
                        }
                    });
                    XposedBridge.log(HookEntry.TAG + ": Hooked WC.setWallpaperZoomOut");
                } catch (Throwable ignored) {}
            } else if ("zoomOutToScale".equals(name)
                    && pt.length == 1 && pt[0] == float.class
                    && (m.getReturnType() == float.class || m.getReturnType() == Float.class)) {
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object res = param.getResult();
                            if (!(res instanceof Float)) return;
                            float scale = (Float) res;
                            // Slightly widen zoom range for smoother OneUI/ColorOS feel
                            if (scale > 1.0f && scale < 1.12f) {
                                float boosted = 1.0f + ((scale - 1.0f) * 1.6f);
                                param.setResult(Math.min(boosted, 1.16f));
                            }
                        }
                    });
                    XposedBridge.log(HookEntry.TAG + ": Hooked WC.zoomOutToScale");
                } catch (Throwable ignored) {}
            }
        }
    }
}
