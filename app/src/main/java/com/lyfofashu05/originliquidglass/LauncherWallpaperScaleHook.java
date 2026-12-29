package com.lyfofashu05.originliquidglass;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.WallpaperManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.lang.ref.WeakReference;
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

    // Native WallpaperManager zoom target for Drawer & Recents (0.0f = normal, 1.0f = max)
    private static final float TARGET_ZOOM_OUT = 0.85f;
    private static final Handler sMainHandler = new Handler(Looper.getMainLooper());
    private static volatile WeakReference<View> sTokenViewRef = new WeakReference<>(null);
    private static volatile WallpaperManager sWallpaperManager = null;
    private static ValueAnimator sZoomAnimator = null;
    private static float sCurrentZoom = 0.0f;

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
        hookLauncherTokenCapture(pkg);
        hookDrawerVisibility(cl, pkg);
        hookRecentsTriggers(cl, pkg);
    }

    private static boolean once(String key) {
        synchronized (sHookedKeys) {
            return sHookedKeys.add(key);
        }
    }

    private static void logOnce(String msg) {
        if (sLogCount.getAndIncrement() < 150) {
            XposedBridge.log(HookEntry.TAG + ": [L-GOD] " + msg);
        }
    }

    private static void hookLauncherTokenCapture(String pkg) {
        if (!once(pkg + "#activity_onResume")) return;
        try {
            XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Activity act = (Activity) param.thisObject;
                    if (act == null || act.getWindow() == null) return;
                    View decor = act.getWindow().getDecorView();
                    if (decor != null) {
                        sTokenViewRef = new WeakReference<>(decor);
                        if (sWallpaperManager == null) {
                            sWallpaperManager = WallpaperManager.getInstance(act.getApplicationContext());
                        }
                    }
                }
            });
        } catch (Throwable ignored) {}
    }

    private static void animateWallpaperZoom(final float targetZoom, final String reason) {
        sMainHandler.post(() -> {
            View v = sTokenViewRef.get();
            if (v == null || sWallpaperManager == null) {
                logOnce("ZoomAnim skipped (" + reason + "): tokenView or WM null");
                return;
            }
            final IBinder token = v.getWindowToken();
            if (token == null) {
                logOnce("ZoomAnim skipped (" + reason + "): windowToken null");
                return;
            }
            if (Math.abs(targetZoom - sCurrentZoom) < 0.01f) return;

            if (sZoomAnimator != null) {
                sZoomAnimator.cancel();
            }
            final float start = sCurrentZoom;
            sZoomAnimator = ValueAnimator.ofFloat(start, targetZoom);
            sZoomAnimator.setDuration(targetZoom > start ? 260L : 240L);
            sZoomAnimator.setInterpolator(new DecelerateInterpolator(1.6f));
            sZoomAnimator.addUpdateListener(anim -> {
                float val = (Float) anim.getAnimatedValue();
                sCurrentZoom = val;
                try {
                    XposedHelpers.callMethod(sWallpaperManager, "setWallpaperZoomOut", token, val);
                } catch (Throwable ignored) {}
            });
            sZoomAnimator.start();
            logOnce("ZoomAnim " + reason + ": " + start + " -> " + targetZoom);
        });
    }

    private static void hookDrawerVisibility(ClassLoader cl, String pkg) {
        Class<?> cls = XposedHelpers.findClassIfExists("com.bbk.launcher2.ui.allapps.DrawerBackgroundView", cl);
        if (cls == null) return;
        if (!once(pkg + "#drawer_setVisibility")) return;
        try {
            XposedHelpers.findAndHookMethod(cls, "setVisibility", int.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    View v = (View) param.thisObject;
                    if (v != null) {
                        sTokenViewRef = new WeakReference<>(v);
                        if (sWallpaperManager == null && v.getContext() != null) {
                            sWallpaperManager = WallpaperManager.getInstance(v.getContext().getApplicationContext());
                        }
                    }
                    int vis = (Integer) param.args[0];
                    if (vis == View.VISIBLE) {
                        animateWallpaperZoom(TARGET_ZOOM_OUT, "Drawer OPEN");
                    } else {
                        animateWallpaperZoom(0.0f, "Drawer CLOSE");
                    }
                }
            });
            logOnce("Hooked DrawerBackgroundView.setVisibility");
        } catch (Throwable ignored) {}
    }

    private static void hookRecentsTriggers(ClassLoader cl, String pkg) {
        hookAllByName(cl, pkg, "com.android.quickstep.OverviewCommandHelper", "onOverviewShown",
                () -> animateWallpaperZoom(TARGET_ZOOM_OUT, "OverviewShown"));
        hookAllByName(cl, pkg, "com.android.quickstep.recents.plugin.LauncherServer", "onEnterRecentsCompletelyCallback",
                () -> animateWallpaperZoom(TARGET_ZOOM_OUT, "EnterRecentsComplete"));
        hookAllByName(cl, pkg, "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor", "onEnterRecentsAnimEnd",
                () -> animateWallpaperZoom(TARGET_ZOOM_OUT, "EnterRecentsAnimEnd"));

        hookAllByName(cl, pkg, "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor", "finishRecentsAnimationToHome",
                () -> animateWallpaperZoom(0.0f, "ExitRecentsToHome"));
        hookAllByName(cl, pkg, "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor", "finishRecentsAnimationToApp",
                () -> animateWallpaperZoom(0.0f, "ExitRecentsToApp"));
        hookAllByName(cl, pkg, "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor", "finishRecentsAnimation",
                () -> animateWallpaperZoom(0.0f, "FinishRecents"));
    }

    private static void hookAllByName(ClassLoader cl, String pkg, String clsName, String methodName, Runnable action) {
        Class<?> cls = XposedHelpers.findClassIfExists(clsName, cl);
        if (cls == null) return;
        for (Method m : cls.getDeclaredMethods()) {
            if (!methodName.equals(m.getName())) continue;
            String key = pkg + "#rec#" + clsName + "#" + m.toGenericString();
            if (!once(key)) continue;
            try {
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        action.run();
                    }
                });
                logOnce("Hooked Recents -> " + cls.getSimpleName() + "." + methodName);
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

    private static boolean matchesAny(String name, String[] candidates) {
        for (String c : candidates) {
            if (c.equals(name)) return true;
        }
        return false;
    }
}
