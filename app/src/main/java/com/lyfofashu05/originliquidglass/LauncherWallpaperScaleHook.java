package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class LauncherWallpaperScaleHook {
    private static final AtomicInteger sLogCount = new AtomicInteger(0);
    private static final Set<String> sHookedKeys =
            Collections.newSetFromMap(new WeakHashMap<>());

    // Aggressive flagship-like scale targets derived from the DEX dumps
    private static final float MIN_ACTIVE_ZOOM = 0.18f;
    private static final float TARGET_WALLPAPER_SCALE = 1.22f;
    private static final float MAX_WALLPAPER_SCALE = 1.30f;

    private static final String[] SCALE_HELPER_CLASSES = {
            "com.android.quickstep.VivoLauncherOrWallpaperScaleHelper",
            "com.android.quickstep.gesture.otheractivity.VivoGestureAnimationController",
            "com.vivo.systemuiplugin.keyguard.legacy.keyguard.wallpaper.MultiWallpaperMigrator"
    };

    private static final String[] GATE_CLASSES = {
            "android.util.FtDeviceInfo",
            "com.vivo.framework.FtDeviceInfo"
    };

    private static final String[] BOOLEAN_GATE_METHODS = {
            "isFlagshipMachine",
            "isSupportMultiWallpaper",
            "isMultiWallpaperFeatured",
            "isEnableMultiWallpaperSet",
            "supportWallpaperScale"
    };

    public static void install(ClassLoader cl, String pkg) {
        if (cl == null) return;
        hookFlagshipAndMultiWallpaperGates(cl, pkg);
        hookScaleHelpers(cl, pkg);
        hookDynamicScaleMethods(cl, pkg);
    }

    private static boolean once(String key) {
        synchronized (sHookedKeys) {
            return sHookedKeys.add(key);
        }
    }

    private static void logOnce(String msg) {
        if (sLogCount.getAndIncrement() < 80) {
            XposedBridge.log(HookEntry.TAG + ": [L-GOD] " + msg);
        }
    }

    private static void hookFlagshipAndMultiWallpaperGates(ClassLoader cl, String pkg) {
        for (String clsName : GATE_CLASSES) {
            Class<?> cls = XposedHelpers.findClassIfExists(clsName, cl);
            if (cls == null) continue;
            for (Method m : cls.getDeclaredMethods()) {
                if (!matchesAny(m.getName(), BOOLEAN_GATE_METHODS)) continue;
                Class<?> rt = m.getReturnType();
                if (rt != boolean.class && rt != Boolean.class) continue;
                String key = pkg + "#" + clsName + "#" + m.toGenericString();
                if (!once(key)) continue;
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(Boolean.TRUE));
                    logOnce("Gate TRUE -> " + clsName + "." + m.getName() + " in " + pkg);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static void hookScaleHelpers(ClassLoader cl, String pkg) {
        for (String clsName : SCALE_HELPER_CLASSES) {
            Class<?> cls = XposedHelpers.findClassIfExists(clsName, cl);
            if (cls == null) continue;

            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                String key = pkg + "#" + clsName + "#" + m.toGenericString();
                if (!once(key)) continue;

                if ("cancelRecentWallpaperScaleAnim".equals(name)
                        && (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class)) {
                    try {
                        XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(Boolean.FALSE));
                        logOnce("Blocked cancelRecentWallpaperScaleAnim in " + clsName);
                    } catch (Throwable ignored) {}
                    continue;
                }

                if (name.contains("WallpaperScale") || name.contains("WallpaperZoom")
                        || "setWallpaperZoomOut".equals(name)) {
                    try {
                        XposedBridge.hookMethod(m, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                boostFloatArgs(param, name, pkg);
                            }

                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                boostFloatResult(param, name, pkg);
                                if (param.thisObject != null) {
                                    boostScaleFields(param.thisObject, pkg);
                                }
                            }
                        });
                        logOnce("Hooked " + clsName + "." + name + " in " + pkg);
                    } catch (Throwable ignored) {}
                }
            }
        }
    }

    private static void hookDynamicScaleMethods(ClassLoader cl, String pkg) {
        // Catch launcher/quickstep/wallpaper classes that surfaced in dumpsys/dex
        String[] prefixes = {
                "com.android.quickstep.",
                "com.bbk.launcher2.",
                "com.android.systemui.wallpapers."
        };
        for (String prefix : prefixes) {
            // Best-effort reflection over known helper entry points without scanning full ART boot image
            if (prefix.equals("com.android.quickstep.")) {
                hookIfPresent(cl, pkg, "com.android.quickstep.RecentsAnimationController");
                hookIfPresent(cl, pkg, "com.android.quickstep.TaskAnimationManager");
            }
        }
    }

    private static void hookIfPresent(ClassLoader cl, String pkg, String clsName) {
        Class<?> cls = XposedHelpers.findClassIfExists(clsName, cl);
        if (cls == null) return;
        for (Method m : cls.getDeclaredMethods()) {
            String n = m.getName();
            if (!n.toLowerCase().contains("wallpaper") && !n.toLowerCase().contains("zoom")) continue;
            String key = pkg + "#" + clsName + "#" + m.toGenericString();
            if (!once(key)) continue;
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        boostFloatArgs(param, n, pkg);
                    }
                });
            } catch (Throwable ignored) {}
        }
    }

    private static void boostFloatArgs(XC_MethodHook.MethodHookParam param, String name, String pkg) {
        if (param.args == null) return;
        for (int i = 0; i < param.args.length; i++) {
            Object a = param.args[i];
            if (!(a instanceof Float)) continue;
            float v = (Float) a;
            if (name.toLowerCase().contains("zoom")) {
                if (v > 0.001f && v < MIN_ACTIVE_ZOOM) {
                    param.args[i] = MIN_ACTIVE_ZOOM;
                    logOnce(pkg + "." + name + " zoom " + v + " -> " + MIN_ACTIVE_ZOOM);
                }
            } else {
                if (v > 1.001f && v < TARGET_WALLPAPER_SCALE) {
                    float out = Math.min(TARGET_WALLPAPER_SCALE, MAX_WALLPAPER_SCALE);
                    param.args[i] = out;
                    logOnce(pkg + "." + name + " scale " + v + " -> " + out);
                }
            }
        }
    }

    private static void boostFloatResult(XC_MethodHook.MethodHookParam param, String name, String pkg) {
        Object r = param.getResult();
        if (!(r instanceof Float)) return;
        float v = (Float) r;
        if (name.toLowerCase().contains("zoom")) {
            if (v > 0.001f && v < MIN_ACTIVE_ZOOM) {
                param.setResult(MIN_ACTIVE_ZOOM);
            }
        } else if (v > 1.001f && v < TARGET_WALLPAPER_SCALE) {
            param.setResult(TARGET_WALLPAPER_SCALE);
            logOnce(pkg + "." + name + " ret " + v + " -> " + TARGET_WALLPAPER_SCALE);
        }
    }

    private static void boostScaleFields(Object target, String pkg) {
        Class<?> c = target.getClass();
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType() != float.class) continue;
                String fn = f.getName();
                if (!fn.contains("WallpaperScale") && !fn.contains("WallpaperZoom")) continue;
                try {
                    f.setAccessible(true);
                    float cur = f.getFloat(target);
                    if (fn.contains("Zoom") && cur > 0.001f && cur < MIN_ACTIVE_ZOOM) {
                        f.setFloat(target, MIN_ACTIVE_ZOOM);
                    } else if (fn.contains("Scale") && cur > 1.001f && cur < TARGET_WALLPAPER_SCALE) {
                        f.setFloat(target, TARGET_WALLPAPER_SCALE);
                    }
                } catch (Throwable ignored) {}
            }
            c = c.getSuperclass();
        }
    }

    private static boolean matchesAny(String name, String[] candidates) {
        for (String c : candidates) {
            if (c.equals(name)) return true;
        }
        return false;
    }
}
