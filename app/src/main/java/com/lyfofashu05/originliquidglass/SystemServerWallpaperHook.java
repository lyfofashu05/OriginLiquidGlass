package com.lyfofashu05.originliquidglass;

import android.os.IBinder;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class SystemServerWallpaperHook {
    private static final AtomicInteger sSessionLogs = new AtomicInteger(0);
    private static final AtomicInteger sComputeLogs = new AtomicInteger(0);
    private static final AtomicInteger sWcLogs = new AtomicInteger(0);

    // Only boost active non-zero zoom requests so 0.0 resets don't wedge wallpaper state
    private static final float MIN_ACTIVE_ZOOM = 0.14f;
    private static final float MAX_ZOOM_CAP = 0.35f;

    public static void install(ClassLoader cl) {
        hookSessionZoom(cl);
        hookWallpaperController(cl);
    }

    private static void hookSessionZoom(ClassLoader cl) {
        Class<?> sessionCls = XposedHelpers.findClassIfExists("com.android.server.wm.Session", cl);
        if (sessionCls == null) {
            XposedBridge.log(HookEntry.TAG + ": [1.0.10] Session class not found");
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(
                    sessionCls,
                    "setWallpaperZoomOut",
                    IBinder.class,
                    float.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            float z = (Float) param.args[1];
                            if (sSessionLogs.getAndIncrement() < 25) {
                                XposedBridge.log(HookEntry.TAG + ": [1.0.10] Session.setWallpaperZoomOut in=" + z);
                            }
                            if (z > 0.001f && z < MIN_ACTIVE_ZOOM) {
                                float out = Math.min(MIN_ACTIVE_ZOOM, MAX_ZOOM_CAP);
                                param.args[1] = out;
                                if (sSessionLogs.get() <= 25) {
                                    XposedBridge.log(HookEntry.TAG + ": [1.0.10] Session.setWallpaperZoomOut out=" + out);
                                }
                            }
                        }
                    });
            XposedBridge.log(HookEntry.TAG + ": [1.0.10] Hooked Session.setWallpaperZoomOut");
        } catch (Throwable t) {
            XposedBridge.log(HookEntry.TAG + ": [1.0.10] Session hook err: " + t);
        }
    }

    private static void hookWallpaperController(ClassLoader cl) {
        final Class<?> wc = XposedHelpers.findClassIfExists(
                "com.android.server.wm.WallpaperController", cl);
        if (wc == null) {
            XposedBridge.log(HookEntry.TAG + ": [1.0.10] WallpaperController not found");
            return;
        }

        final Field fLastZoom = XposedHelpers.findFieldIfExists(wc, "mLastWallpaperZoomOut");
        if (fLastZoom != null) {
            try {
                fLastZoom.setAccessible(true);
            } catch (Throwable ignored) {}
        }

        for (Method m : wc.getDeclaredMethods()) {
            String name = m.getName();
            Class<?>[] pt = m.getParameterTypes();

            if ("setWallpaperZoomOut".equals(name) && pt.length == 2 && pt[1] == float.class) {
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            float z = (Float) param.args[1];
                            if (z > 0.001f && z < MIN_ACTIVE_ZOOM) {
                                param.args[1] = MIN_ACTIVE_ZOOM;
                                if (sWcLogs.getAndIncrement() < 20) {
                                    XposedBridge.log(HookEntry.TAG + ": [1.0.10] WC.setWallpaperZoomOut " + z + " -> " + MIN_ACTIVE_ZOOM);
                                }
                            }
                        }
                    });
                } catch (Throwable ignored) {}
            } else if ("computeLastWallpaperZoomOut".equals(name) && pt.length == 0) {
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            if (fLastZoom == null) return;
                            try {
                                float val = fLastZoom.getFloat(param.thisObject);
                                if (sComputeLogs.getAndIncrement() < 20) {
                                    XposedBridge.log(HookEntry.TAG + ": [1.0.10] computeLastWallpaperZoomOut mLast=" + val);
                                }
                            } catch (Throwable ignored) {}
                        }
                    });
                } catch (Throwable ignored) {}
            } else if ("zoomOutToScale".equals(name) && pt.length == 1 && pt[0] == float.class
                    && (m.getReturnType() == float.class || m.getReturnType() == Float.class)) {
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object r = param.getResult();
                            if (!(r instanceof Float)) return;
                            float s = (Float) r;
                            if (s > 1.0f && s < 1.18f) {
                                float boosted = Math.min(1.0f + ((s - 1.0f) * 1.8f), 1.18f);
                                param.setResult(boosted);
                            }
                        }
                    });
                } catch (Throwable ignored) {}
            }
        }
        XposedBridge.log(HookEntry.TAG + ": [1.0.10] WallpaperController hooks installed");
    }
}
