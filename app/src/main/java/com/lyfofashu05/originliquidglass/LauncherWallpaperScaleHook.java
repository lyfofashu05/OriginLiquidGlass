package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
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

    private static final float SCALE_DELTA_MULTIPLIER = 1.8f;
    private static final float MAX_WALLPAPER_SCALE = 1.30f;

    private static final String[] SCALE_HELPER_CLASSES = {
            "com.android.quickstep.VivoLauncherOrWallpaperScaleHelper",
            "com.android.quickstep.gesture.otheractivity.VivoGestureAnimationController",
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
            "supportWallpaperScale"
    };

    private static final String[] QFM_CANDIDATES = {
            "com.android.quickstep.QuickstepFeatureManager",
            "com.android.quickstep.util.QuickstepFeatureManager",
            "com.android.launcher3.QuickstepFeatureManager",
            "com.bbk.launcher2.QuickstepFeatureManager"
    };

    public static void install(ClassLoader cl, String pkg) {
        if (cl == null) return;
        hookTrueGates(cl, pkg);
        hookGdcSupportGate(cl, pkg);
        hookQfmDisableScale(cl, pkg);
        hookScaleHelpers(cl, pkg);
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
            for (Method m : cls.getDeclaredMethods()) {
                String name = m.getName();
                if (name.startsWith("lambda$")) continue;
                if (!name.contains("WallpaperScale") && !name.contains("WallpaperZoom")) continue;
                String key = pkg + "#scale#" + clsName + "#" + m.toGenericString();
                if (!once(key)) continue;
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.args == null) return;
                            for (int i = 0; i < param.args.length; i++) {
                                if (!(param.args[i] instanceof Float)) continue;
                                float v = (Float) param.args[i];
                                if (v > 1.001f && v < MAX_WALLPAPER_SCALE) {
                                    float boosted = Math.min(1.0f + (v - 1.0f) * SCALE_DELTA_MULTIPLIER, MAX_WALLPAPER_SCALE);
                                    param.args[i] = boosted;
                                    logOnce(name + " " + v + " -> " + boosted);
                                }
                            }
                        }
                    });
                    logOnce("Hooked " + clsName + "." + name + " in " + pkg);
                } catch (Throwable ignored) {}
            }
        }
    }

    private static boolean matchesAny(String name, String[] candidates) {
        for (String c : candidates) {
            if (c.equals(name)) return true;
        }
        return false;
    }
}
