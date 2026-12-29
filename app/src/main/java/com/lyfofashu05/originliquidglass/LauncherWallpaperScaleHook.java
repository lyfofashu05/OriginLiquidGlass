package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class LauncherWallpaperScaleHook {
    private static final AtomicInteger sLogCount = new AtomicInteger(0);
    private static final Set<String> sHookedKeys = new HashSet<>();

    // App open/close proportional curve boost: 1.15 -> 1.27
    private static final float SCALE_DELTA_MULTIPLIER = 1.8f;
    private static final float MAX_WALLPAPER_SCALE = 1.30f;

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
            "com.android.quickstep.VivoLauncherHelper$4",
            "com.bbk.launcher2.ui.allapps.controller.CardStoreHostStateMain",
            "com.android.quickstep.gesture.launcher.LauncherGestureProcessor"
    };

    private static final String[] TRUE_GATE_METHODS = {
            "isFlagshipMachine",
            "isSupportMultiWallpaper",
            "isMultiWallpaperFeatured",
            "isEnableMultiWallpaperSet",
            "supportWallpaperScale",
            "supportLauncherScale",
            "isSupportBlurWorkSpaceDrawer",
            "enterExitRealTimeBlurEnable"
    };

    private static final String[] QFM_CANDIDATES = {
            "com.android.quickstep.perf.QuickstepFeatureManager",
            "com.android.quickstep.QuickstepFeatureManager"
    };

    public static void install(ClassLoader cl, String pkg) {
        if (cl == null) return;
        hookTrueGates(cl, pkg);
        hookDynamicBlurMasterSwitch(cl, pkg);
        hookEnvironmentBlurGate(cl, pkg);
        hookQfmFlagshipGates(cl, pkg);
        hookScaleHelpers(cl, pkg);
        hookBlurViewDiagnostics(cl, pkg);
    }

    private static boolean once(String key) {
        synchronized (sHookedKeys) {
            return sHookedKeys.add(key);
        }
    }

    private static void logOnce(String msg) {
        if (sLogCount.getAndIncrement() < 160) {
            XposedBridge.log(HookEntry.TAG + ": [L-GOD] " + msg);
        }
    }

    private static void forceConstantsDynamicBlur(ClassLoader cl) {
        Class<?> constants = XposedHelpers.findClassIfExists(
                "com.bbk.launcher2.launcherCommon.config.Constants", cl);
        if (constants != null) {
            try {
                XposedHelpers.setStaticBooleanField(constants, "gdb", true);
            } catch (Throwable ignored) {}
        }
    }

    private static void hookDynamicBlurMasterSwitch(final ClassLoader cl, final String pkg) {
        // 1. Force Constants.gdb (SUPPORT_DYNAMIC_BLUR) = true immediately if class exists
        Class<?> constants = XposedHelpers.findClassIfExists(
                "com.bbk.launcher2.launcherCommon.config.Constants", cl);
        if (constants != null && once(pkg + "#const_gdb")) {
            try {
                XposedHelpers.setStaticBooleanField(constants, "gdb", true);
                logOnce("Forced Constants.gdb (SUPPORT_DYNAMIC_BLUR) -> true");
            } catch (Throwable t) {
                logOnce("Constants.gdb write failed: " + t.getMessage());
            }
        }

        // 2. Force LauncherEnvironmentManagerMain Ma/nb/ma/mb -> true (used by n1.gdc.B0)
        Class<?> lemMain = XposedHelpers.findClassIfExists(
                "com.bbk.launcher2.environment.LauncherEnvironmentManagerMain", cl);
        if (lemMain != null) {
            for (Method m : lemMain.getDeclaredMethods()) {
                String n = m.getName();
                if (!"Ma".equals(n) && !"nb".equals(n) && !"ma".equals(n) && !"mb".equals(n)) continue;
                if (m.getParameterTypes().length != 0) continue;
                if (m.getReturnType() != boolean.class && m.getReturnType() != Boolean.class) continue;
                if (!once(pkg + "#lemMain#" + n)) continue;
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(Boolean.TRUE));
                    logOnce("LEM Gate TRUE -> LauncherEnvironmentManagerMain." + n + "()");
                } catch (Throwable ignored) {}
            }
        }

        // 3. Force n1.gdc gates (m0, s0, h, i, gdu, gdy, n0) -> true & lock B0() output
        Class<?> gdc = XposedHelpers.findClassIfExists("n1.gdc", cl);
        if (gdc != null) {
            for (Method m : gdc.getDeclaredMethods()) {
                String n = m.getName();
                Class<?> rt = m.getReturnType();
                int pc = m.getParameterTypes().length;

                boolean isBoolGate = (rt == boolean.class || rt == Boolean.class) && (
                        (pc == 1 && ("m0".equals(n) || "s0".equals(n)))
                        || (pc == 0 && ("h".equals(n) || "i".equals(n)
                                || "gdu".equals(n) || "gdy".equals(n) || "n0".equals(n)))
                );
                if (isBoolGate && once(pkg + "#gdc#" + n + "#" + pc)) {
                    try {
                        XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(Boolean.TRUE));
                        logOnce("Gate TRUE -> n1.gdc." + n + "() in " + pkg);
                    } catch (Throwable ignored) {}
                } else if ("B0".equals(n) && pc == 0 && once(pkg + "#gdc#B0")) {
                    try {
                        XposedBridge.hookMethod(m, new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                Object self = param.thisObject;
                                if (self != null) {
                                    try { XposedHelpers.setBooleanField(self, "r", true); } catch (Throwable ignored) {}
                                    try { XposedHelpers.setBooleanField(self, "q", true); } catch (Throwable ignored) {}
                                }
                                forceConstantsDynamicBlur(cl);
                                Object c2e = "err";
                                try {
                                    Class<?> c2 = XposedHelpers.findClassIfExists("c2.gdb", cl);
                                    if (c2 != null) {
                                        Object inst = XposedHelpers.callStaticMethod(c2, "gdt");
                                        if (inst != null) {
                                            XposedHelpers.callMethod(inst, "o", Boolean.TRUE);
                                            c2e = XposedHelpers.callMethod(inst, "e");
                                        }
                                    }
                                } catch (Throwable t) {
                                    c2e = "err:" + t.getMessage();
                                }
                                logOnce("B0() locked q=true, r=true, Constants.gdb=true, c2.gdb.e()=" + c2e);
                            }
                        });
                        logOnce("Hooked n1.gdc.B0() afterHook");
                    } catch (Throwable ignored) {}
                }
            }
        }
    }

    private static void hookBlurViewDiagnostics(ClassLoader cl, String pkg) {
        Class<?> tbv = XposedHelpers.findClassIfExists("com.android.quickstep.views.TransitionBlurView", cl);
        if (tbv != null) {
            for (Method m : tbv.getDeclaredMethods()) {
                String n = m.getName();
                if (!"init".equals(n) && !"prepareBlurView".equals(n) && !"changeBlurViewIfNeeded".equals(n)) continue;
                if (!once(pkg + "#tbv#" + m.toGenericString())) continue;
                try {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object bv = null;
                            try { bv = XposedHelpers.getObjectField(param.thisObject, "mBlurView"); } catch (Throwable ignored) {}
                            logOnce("TBV." + n + " -> mBlurView=" + (bv == null ? "null" : bv.getClass().getName()));
                        }
                    });
                } catch (Throwable ignored) {}
            }
        }

        Class<?> dbv = XposedHelpers.findClassIfExists("com.bbk.launcher2.ui.allapps.DrawerBlurView", cl);
        if (dbv != null && once(pkg + "#dbv#show")) {
            try {
                XposedHelpers.findAndHookMethod(dbv, "show", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        Object newApi = "?";
                        try { newApi = XposedHelpers.getBooleanField(param.thisObject, "gdb"); } catch (Throwable ignored) {}
                        logOnce("DrawerBlurView.show() mSupportNewBlurApi=" + newApi);
                    }
                });
            } catch (Throwable ignored) {}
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

    private static void hookEnvironmentBlurGate(ClassLoader cl, String pkg) {
        Class<?> envMgr = XposedHelpers.findClassIfExists(
                "com.bbk.launcher2.environment.LauncherEnvironmentManager", cl);
        if (envMgr != null && once(pkg + "#env_direct_n3")) {
            try {
                XposedHelpers.findAndHookMethod(envMgr, "n3",
                        XC_MethodReplacement.returnConstant(Boolean.TRUE));
                logOnce("Env Gate TRUE -> LauncherEnvironmentManager.n3()");
            } catch (Throwable ignored) {}
        }

        Class<?> envHolder = XposedHelpers.findClassIfExists("b2.gdb", cl);
        if (envHolder == null) return;
        for (Method m : envHolder.getDeclaredMethods()) {
            if (!"gdb".equals(m.getName()) || m.getParameterTypes().length != 0) continue;
            if (!m.getReturnType().getName().endsWith("IEnvironment")) continue;
            String key = pkg + "#b2_gdb_env";
            if (!once(key)) continue;
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        Object env = param.getResult();
                        if (env == null) return;
                        Class<?> implCls = env.getClass();
                        String implKey = pkg + "#env_n3#" + implCls.getName();
                        if (!once(implKey)) return;
                        try {
                            XposedHelpers.findAndHookMethod(implCls, "n3",
                                    XC_MethodReplacement.returnConstant(Boolean.TRUE));
                            logOnce("Env Gate TRUE -> " + implCls.getName() + ".n3()");
                        } catch (Throwable ignored) {}
                    }
                });
            } catch (Throwable ignored) {}
        }
    }

    private static void hookQfmFlagshipGates(ClassLoader cl, String pkg) {
        for (String clsName : QFM_CANDIDATES) {
            Class<?> qfm = XposedHelpers.findClassIfExists(clsName, cl);
            if (qfm == null) continue;

            for (Method m : qfm.getDeclaredMethods()) {
                String name = m.getName();
                String low = name.toLowerCase();
                Class<?> rt = m.getReturnType();

                if (rt == boolean.class || rt == Boolean.class) {
                    Boolean forced = null;
                    if ("isAnim2Support".equals(name) || "isAnimGrade2".equals(name)
                            || "isWindowG2Corner".equals(name)) {
                        forced = Boolean.TRUE;
                    } else if ("isDisableLauncherScale".equals(name)
                            || "isIsForbidRecentSpring".equals(name)
                            || low.contains("disablescale")) {
                        forced = Boolean.FALSE;
                    } else if (low.contains("wallpaperscale")) {
                        forced = Boolean.TRUE;
                    }
                    if (forced != null) {
                        String key = pkg + "#qfm_bool#" + clsName + "#" + m.toGenericString();
                        if (once(key)) {
                            try {
                                XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(forced));
                                logOnce("QFM " + clsName + "." + name + " -> " + forced);
                            } catch (Throwable ignored) {}
                        }
                    }
                } else if (low.startsWith("init")) {
                    String key = pkg + "#qfm_init#" + clsName + "#" + m.toGenericString();
                    if (once(key)) {
                        try {
                            XposedBridge.hookMethod(m, new XC_MethodHook() {
                                @Override
                                protected void afterHookedMethod(MethodHookParam param) {
                                    clearDisableScaleFields(param.thisObject, qfm);
                                }
                            });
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
            if (!n.contains("disablescale") && !n.contains("forbidrecentspring")) continue;
            try {
                boolean isStatic = Modifier.isStatic(f.getModifiers());
                if (!isStatic && instance == null) continue;
                f.setAccessible(true);
                f.setBoolean(isStatic ? null : instance, false);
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
                            if (param.args == null) return;
                            for (int i = 0; i < param.args.length; i++) {
                                if (!(param.args[i] instanceof Float)) continue;
                                float v = (Float) param.args[i];
                                if (v > 1.001f && v < MAX_WALLPAPER_SCALE) {
                                    float boosted = Math.min(1.0f + (v - 1.0f) * SCALE_DELTA_MULTIPLIER, MAX_WALLPAPER_SCALE);
                                    param.args[i] = boosted;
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
