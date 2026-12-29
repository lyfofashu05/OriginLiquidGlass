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

    // Proportional curve boost: 1.15 -> 1.27, smoothly decays to 1.00
    private static final float SCALE_DELTA_MULTIPLIER = 1.8f;
    private static final float MAX_WALLPAPER_SCALE = 1.30f;
    // Drawer open max scale (progress 1.0 = closed -> 1.00f, progress 0.0 = open -> 1.18f)
    private static final float DRAWER_MAX_SCALE = 1.18f;

    private static volatile Object sScaleHelperInstance = null;
    private static volatile Method sSetWallpaperScaleMethod = null;

    private static final String[] SCALE_HELPER_CLASSES = {
            "com.android.quickstep.VivoLauncherOrWallpaperScaleHelper",
            "com.android.quickstep.gesture.otheractivity.VivoGestureAnimationController",
            "com.android.quickstep.gesture.launcher.LauncherGestureProcessor",
            "com.vivo.systemuiplugin.keyguard.legacy.keyguard.wallpaper.MultiWallpaperMigrator"
    };

    private static final String[] TRUE_GATE_CLASSES = {
            "android.util.FtDeviceInfo",
            "com.vivo.framework.FtDeviceInfo",
            "com.android.quickstep.VivoLauncherHelper$4"
    };

    private static final String[] TRUE_GATE_METHODS = {
            "isFlagshipMachine",
            "isSupportMultiWallpaper",
            "isMultiWallpaperFeatured",
            "isEnableMultiWallpaperSet",
            "supportWallpaperScale",
            "supportLauncherScale"
    };

    private static final String[] QFM_CANDIDATES = {
            "com.android.quickstep.QuickstepFeatureManager",
            "com.android.quickstep.util.QuickstepFeatureManager",
            "com.android.launcher3.QuickstepFeatureManager",
            "com.bbk.launcher2.QuickstepFeatureManager"
    };

    private static final String[] DRAWER_CONTROLLER_CANDIDATES = {
            "com.android.launcher3.allapps.AllAppsTransitionController",
            "com.bbk.launcher2.allapps.AllAppsTransitionController",
            "com.bbk.launcher2.drawer.DrawerTransitionController"
    };

    public static void install(ClassLoader cl, String pkg) {
        if (cl == null) return;
        hookTrueGates(cl, pkg);
        hookGdcSupportGate(cl, pkg);
        hookQfmDisableScale(cl, pkg);
        hookScaleHelpers(cl, pkg);
        hookDrawerProgress(cl, pkg);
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

    private static void hookTrueGates(ClassLoader cl, String pkg) {
        for (String clsName : TRUE_GATE_CLASSES) {
            Class<?> cls = XposedHelpers.findClassIfExists(clsName, cl);
            if (cls == null) continue;
            for (Method m : cls.getDeclaredMethods()) {
                if (!matchesAny(m.getName(), TRUE_GATE_METHODS)) continue;
                Class<?> rt = m.getReturnType();
                if (rt != boolean.class && rt != Boolean.class) continue;
                String key = pkg + "#gate#" + clsName + "#" + m.toGenericString();
                if (!once(key)) continue;
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(Boolean.TRUE));
                    logOnce("Gate TRUE -> " + clsName + "." + m.getName() + " in " + pkg);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static void hookGdcSupportGate(ClassLoader cl, String pkg) {
        Class<?> gdc = XposedHelpers.findClassIfExists("n1.gdc", cl);
        if (gdc == null) return;
        for (Method m : gdc.getDeclaredMethods()) {
            if (!"h".equals(m.getName())) continue;
            if (m.getParameterTypes().length != 0) continue;
            if (m.getReturnType() != boolean.class && m.getReturnType() != Boolean.class) continue;
            String key = pkg + "#gdc#h";
            if (!once(key)) continue;
            try {
                XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(Boolean.TRUE));
                logOnce("Gate TRUE -> n1.gdc.h() in " + pkg);
            } catch (Throwable ignored) {}
        }
    }

    private static void hookQfmDisableScale(ClassLoader cl, String pkg) {
        for (String clsName : QFM_CANDIDATES) {
            Class<?> qfm = XposedHelpers.findClassIfExists(clsName, cl);
            if (qfm == null) continue;
            for (Method m : qfm.getDeclaredMethods()) {
                String n = m.getName().toLowerCase();
                if (!n.contains("disablescale") && !n.contains("wallpaperscale")) continue;
                Class<?> rt = m.getReturnType();
                if (rt != boolean.class && rt != Boolean.class) continue;
                String key = pkg + "#qfm#" + clsName + "#" + m.toGenericString();
                if (!once(key)) continue;
                boolean val = !n.contains("disable");
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(val));
                    logOnce("QFM " + clsName + "." + m.getName() + " -> " + val);
                } catch (Throwable ignored) {}
            }
            String ctorKey = pkg + "#qfm_ctor#" + clsName;
            if (once(ctorKey)) {
                try {
                    XposedBridge.hookAllConstructors(qfm, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            clearDisableScaleFields(param.thisObject);
                        }
                    });
                } catch (Throwable ignored) {}
            }
            clearDisableScaleFields(null, qfm);
        }
    }

    private static void clearDisableScaleFields(Object instance) {
        if (instance != null) clearDisableScaleFields(instance, instance.getClass());
    }

    private static void clearDisableScaleFields(Object instance, Class<?> cls) {
        for (Field f : cls.getDeclaredFields()) {
            if (f.getType() != boolean.class && f.getType() != Boolean.class) continue;
            String n = f.getName().toLowerCase();
            if (!n.contains("disablescale")) continue;
            try {
                f.setAccessible(true);
                f.setBoolean(instance, false);
                logOnce("Cleared " + cls.getSimpleName() + "." + f.getName() + " = false");
            } catch (Throwable ignored) {}
        }
    }

    private static void hookScaleHelpers(ClassLoader cl, String pkg) {
        for (String clsName : SCALE_HELPER_CLASSES) {
            Class<?> cls = XposedHelpers.findClassIfExists(clsName, cl);
            if (cls == null) continue;

            // Boost static WALLPAPER_PREPARE_SCALE if present (Recents prepare scale)
            for (Field f : cls.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == float.class
                        && "WALLPAPER_PREPARE_SCALE".equals(f.getName())) {
                    try {
                        f.setAccessible(true);
                        float cur = f.getFloat(null);
                        if (cur > 1.0f && cur < 1.22f) {
                            f.setFloat(null, 1.22f);
                            logOnce("Boosted " + cls.getSimpleName() + ".WALLPAPER_PREPARE_SCALE " + cur + " -> 1.22");
                        }
                    } catch (Throwable ignored) {}
                }
            }

            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                if (name.startsWith("lambda$")) continue;

                // Capture VivoLauncherOrWallpaperScaleHelper.setWallpaperScale(float) for drawer driving
                if (clsName.endsWith("VivoLauncherOrWallpaperScaleHelper")
                        && "setWallpaperScale".equals(name)
                        && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0] == float.class) {
                    m.setAccessible(true);
                    sSetWallpaperScaleMethod = m;
                }

                if (!name.contains("WallpaperScale") && !name.contains("WallpaperZoom")
                        && !"performWallpaperToNormalScaleAnim".equals(name)) {
                    continue;
                }
                String key = pkg + "#scale#" + clsName + "#" + m.toGenericString();
                if (!once(key)) continue;
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.thisObject != null && clsName.endsWith("VivoLauncherOrWallpaperScaleHelper")) {
                                sScaleHelperInstance = param.thisObject;
                            }
                            if (param.args == null) return;
                            for (int i = 0; i < param.args.length; i++) {
                                if (!(param.args[i] instanceof Float)) continue;
                                float v = (Float) param.args[i];
                                if (v > 1.001f && v < MAX_WALLPAPER_SCALE) {
                                    float boosted = Math.min(1.0f + (v - 1.0f) * SCALE_DELTA_MULTIPLIER, MAX_WALLPAPER_SCALE);
                                    param.args[i] = boosted;
                                    logOnce(cls.getSimpleName() + "." + name + " " + v + " -> " + boosted);
                                }
                            }
                        }
                    });
                    logOnce("Hooked " + clsName + "." + name + " in " + pkg);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static void hookDrawerProgress(ClassLoader cl, String pkg) {
        for (String clsName : DRAWER_CONTROLLER_CANDIDATES) {
            Class<?> cls = XposedHelpers.findClassIfExists(clsName, cl);
            if (cls == null) continue;
            for (Method m : cls.getDeclaredMethods()) {
                if (!"setProgress".equals(m.getName())) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length != 1 || p[0] != float.class) continue;
                String key = pkg + "#drawer#" + clsName + "#setProgress";
                if (!once(key)) continue;
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object helper = resolveScaleHelper(cl);
                            Method setScale = sSetWallpaperScaleMethod;
                            if (helper == null || setScale == null) return;
                            float progress = (Float) param.args[0];
                            // In Launcher3 AllApps: 1.0 = closed (home), 0.0 = fully open
                            float clamped = Math.max(0.0f, Math.min(1.0f, progress));
                            float openFraction = 1.0f - clamped;
                            float targetScale = 1.0f + openFraction * (DRAWER_MAX_SCALE - 1.0f);
                            try {
                                setScale.invoke(helper, targetScale);
                            } catch (Throwable ignored) {}
                        }
                    });
                    logOnce("Hooked Drawer progress -> " + clsName + ".setProgress in " + pkg);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static Object resolveScaleHelper(ClassLoader cl) {
        if (sScaleHelperInstance != null) return sScaleHelperInstance;
        try {
            Class<?> cls = XposedHelpers.findClassIfExists(
                    "com.android.quickstep.VivoLauncherOrWallpaperScaleHelper", cl);
            if (cls == null) return null;
            Field f = cls.getDeclaredField("sVivoLauncherOrWallpaperScaleHelper");
            f.setAccessible(true);
            Object inst = f.get(null);
            if (inst != null) sScaleHelperInstance = inst;
            return inst;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean matchesAny(String name, String[] candidates) {
        for (String c : candidates) {
            if (c.equals(name)) return true;
        }
        return false;
    }
}
