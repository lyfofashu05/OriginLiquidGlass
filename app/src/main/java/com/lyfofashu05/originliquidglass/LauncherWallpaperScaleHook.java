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

    // App open/close proportional curve boost: 1.15 -> 1.27
    private static final float SCALE_DELTA_MULTIPLIER = 1.8f;
    private static final float MAX_WALLPAPER_SCALE = 1.30f;
    // Drawer max zoom
    private static final float DRAWER_MAX_SCALE = 1.18f;

    private static volatile Object sScaleHelperInstance = null;
    private static volatile Method sSetWallpaperScaleMethod = null;
    private static volatile float sLastDrawerScale = 1.0f;
    private static final ThreadLocal<Boolean> sInSelfScaleCall =
            ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static final String[] SCALE_HELPER_CLASSES = {
            "com.android.quickstep.VivoLauncherOrWallpaperScaleHelper",
            "com.android.quickstep.gesture.otheractivity.VivoGestureAnimationController",
            "com.android.quickstep.gesture.launcher.LauncherGestureProcessor",
            "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor",
            "com.android.quickstep.gesture.otheractivity.VivoRemoteAnimationGestureProcessor",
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
            "com.android.quickstep.perf.QuickstepFeatureManager",
            "com.android.quickstep.QuickstepFeatureManager"
    };

    public static void install(ClassLoader cl, String pkg) {
        if (cl == null) return;
        hookTrueGates(cl, pkg);
        hookGdcSupportGate(cl, pkg);
        hookQfmDisableScale(cl, pkg);
        hookScaleHelpers(cl, pkg);
        hookDrawerBlurView(cl, pkg);
    }

    private static boolean once(String key) {
        synchronized (sHookedKeys) {
            return sHookedKeys.add(key);
        }
    }

    private static void logOnce(String msg) {
        if (sLogCount.getAndIncrement() < 120) {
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
                Class<?> rt = m.getReturnType();

                if ((rt == boolean.class || rt == Boolean.class)
                        && (n.contains("disablescale") || n.contains("wallpaperscale"))) {
                    String key = pkg + "#qfm_bool#" + clsName + "#" + m.toGenericString();
                    if (once(key)) {
                        boolean val = !n.contains("disable");
                        try {
                            XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(val));
                            logOnce("QFM " + clsName + "." + m.getName() + " -> " + val);
                        } catch (Throwable ignored) {}
                    }
                } else if (n.startsWith("init")) {
                    String key = pkg + "#qfm_init#" + clsName + "#" + m.toGenericString();
                    if (once(key)) {
                        try {
                            XposedBridge.hookMethod(m, new XC_MethodHook() {
                                @Override
                                protected void afterHookedMethod(MethodHookParam param) {
                                    clearDisableScaleFields(param.thisObject, qfm);
                                }
                            });
                            logOnce("Hooked QFM init -> " + clsName + "." + m.getName());
                        } catch (Throwable ignored) {}
                    }
                }
            }

            if (once(pkg + "#qfm_ctor#" + clsName)) {
                try {
                    XposedBridge.hookAllConstructors(qfm, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            clearDisableScaleFields(param.thisObject, qfm);
                        }
                    });
                } catch (Throwable ignored) {}
            }
            clearDisableScaleFields(null, qfm);
        }
    }

    private static void clearDisableScaleFields(Object instance, Class<?> cls) {
        for (Field f : cls.getDeclaredFields()) {
            if (f.getType() != boolean.class && f.getType() != Boolean.class) continue;
            String n = f.getName().toLowerCase();
            if (!n.contains("disablescale")) continue;
            try {
                boolean isStatic = Modifier.isStatic(f.getModifiers());
                if (!isStatic && instance == null) continue;
                f.setAccessible(true);
                f.setBoolean(isStatic ? null : instance, false);
                logOnce("Cleared " + cls.getSimpleName() + "." + f.getName() + " = false");
            } catch (Throwable ignored) {}
        }
    }

    private static void hookScaleHelpers(ClassLoader cl, String pkg) {
        for (String clsName : SCALE_HELPER_CLASSES) {
            Class<?> cls = XposedHelpers.findClassIfExists(clsName, cl);
            if (cls == null) continue;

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
                            if (Boolean.TRUE.equals(sInSelfScaleCall.get())) return;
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

    private static void hookDrawerBlurView(ClassLoader cl, String pkg) {
        Class<?> cls = XposedHelpers.findClassIfExists("com.bbk.launcher2.ui.allapps.DrawerBlurView", cl);
        if (cls == null) return;

        if (once(pkg + "#drawer_setClarity")) {
            try {
                XposedHelpers.findAndHookMethod(cls, "setClarity", float.class, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        float clarity = (Float) param.args[0];
                        // Normalize clarity (0..1) -> scale (1.00 .. DRAWER_MAX_SCALE)
                        float clamped = Math.max(0.0f, Math.min(1.0f, clarity));
                        applyDrawerScale(cl, clamped, "setClarity(" + clarity + ")");
                    }
                });
                logOnce("Hooked DrawerBlurView.setClarity");
            } catch (Throwable ignored) {}
        }

        if (once(pkg + "#drawer_hide")) {
            try {
                XposedHelpers.findAndHookMethod(cls, "hide", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        applyDrawerScale(cl, 0.0f, "hide()");
                    }
                });
                logOnce("Hooked DrawerBlurView.hide");
            } catch (Throwable ignored) {}
        }
    }

    private static void applyDrawerScale(ClassLoader cl, float fraction, String src) {
        Object helper = resolveScaleHelper(cl);
        Method setScale = sSetWallpaperScaleMethod;
        if (helper == null || setScale == null) return;
        float target = 1.0f + fraction * (DRAWER_MAX_SCALE - 1.0f);
        if (Math.abs(target - sLastDrawerScale) < 0.002f) return;
        sLastDrawerScale = target;
        sInSelfScaleCall.set(Boolean.TRUE);
        try {
            setScale.invoke(helper, target);
            logOnce("Drawer " + src + " -> scale " + target);
        } catch (Throwable ignored) {
        } finally {
            sInSelfScaleCall.set(Boolean.FALSE);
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
