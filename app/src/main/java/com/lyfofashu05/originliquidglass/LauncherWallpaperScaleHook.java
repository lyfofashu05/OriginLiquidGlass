package com.lyfofashu05.originliquidglass;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.WallpaperManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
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
    private static volatile WeakReference<View> sDrawerBgRef = new WeakReference<>(null);
    private static volatile WeakReference<View> sDrawerContainerRef = new WeakReference<>(null);
    private static volatile WallpaperManager sWallpaperManager = null;

    // Independent state machine so Drawer & Recents never fight each other
    private static float sDrawerZoom = 0.0f;
    private static float sRecentsZoom = 0.0f;
    private static float sLastAppliedZoom = -1.0f;
    private static boolean sDrawerTracking = false;
    private static ValueAnimator sDrawerAnimator = null;
    private static ValueAnimator sRecentsAnimator = null;

    private static final Choreographer.FrameCallback sDrawerFrameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!sDrawerTracking) return;
            View bg = sDrawerBgRef.get();
            if (bg == null || bg.getVisibility() != View.VISIBLE) {
                sDrawerTracking = false;
                animateDrawerZoom(0.0f);
                return;
            }
            float progress = computeDrawerProgress(bg);
            sDrawerZoom = progress;
            applyCombinedZoom();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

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
        if (sLogCount.getAndIncrement() < 80) {
            XposedBridge.log(HookEntry.TAG + ": [L-GOD] " + msg);
        }
    }

    private static float computeDrawerProgress(View bg) {
        float alpha = Math.max(0.0f, Math.min(1.0f, bg.getAlpha()));
        View container = sDrawerContainerRef.get();
        if (container == null) {
            ViewParent p = bg.getParent();
            if (p instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) p;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View child = vg.getChildAt(i);
                    if (child != null && child.getClass().getName().endsWith("DrawerContainerView")) {
                        container = child;
                        sDrawerContainerRef = new WeakReference<>(child);
                        break;
                    }
                }
            }
        }
        if (container != null && container.getHeight() > 0) {
            float ty = Math.max(0.0f, container.getTranslationY());
            float slideProgress = 1.0f - Math.min(1.0f, ty / (float) container.getHeight());
            if (ty > 1.0f) {
                return slideProgress;
            }
        }
        return alpha;
    }

    private static void applyCombinedZoom() {
        View v = sTokenViewRef.get();
        if (v == null || sWallpaperManager == null) return;
        IBinder token = v.getWindowToken();
        if (token == null) return;
        float combined = Math.max(sDrawerZoom, sRecentsZoom) * TARGET_ZOOM_OUT;
        combined = Math.max(0.0f, Math.min(TARGET_ZOOM_OUT, combined));
        if (Math.abs(combined - sLastAppliedZoom) < 0.002f) return;
        sLastAppliedZoom = combined;
        try {
            XposedHelpers.callMethod(sWallpaperManager, "setWallpaperZoomOut", token, combined);
        } catch (Throwable ignored) {}
    }

    private static void animateDrawerZoom(final float target) {
        sMainHandler.post(() -> {
            if (sDrawerAnimator != null) sDrawerAnimator.cancel();
            float start = sDrawerZoom;
            if (Math.abs(target - start) < 0.005f) {
                sDrawerZoom = target;
                applyCombinedZoom();
                return;
            }
            sDrawerAnimator = ValueAnimator.ofFloat(start, target);
            sDrawerAnimator.setDuration(180L);
            sDrawerAnimator.setInterpolator(new DecelerateInterpolator(1.5f));
            sDrawerAnimator.addUpdateListener(anim -> {
                sDrawerZoom = (Float) anim.getAnimatedValue();
                applyCombinedZoom();
            });
            sDrawerAnimator.start();
        });
    }

    private static void animateRecentsZoom(final float target) {
        sMainHandler.post(() -> {
            if (sRecentsAnimator != null) sRecentsAnimator.cancel();
            float start = sRecentsZoom;
            if (Math.abs(target - start) < 0.005f) {
                sRecentsZoom = target;
                applyCombinedZoom();
                return;
            }
            sRecentsAnimator = ValueAnimator.ofFloat(start, target);
            sRecentsAnimator.setDuration(target > start ? 180L : 200L);
            sRecentsAnimator.setInterpolator(new DecelerateInterpolator(1.5f));
            sRecentsAnimator.addUpdateListener(anim -> {
                sRecentsZoom = (Float) anim.getAnimatedValue();
                applyCombinedZoom();
            });
            sRecentsAnimator.start();
        });
    }

    private static void setRecentsZoomRealtime(final float fraction) {
        final float clamped = Math.max(0.0f, Math.min(1.0f, fraction));
        sMainHandler.post(() -> {
            if (sRecentsAnimator != null) sRecentsAnimator.cancel();
            sRecentsZoom = clamped;
            applyCombinedZoom();
        });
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
                    // Safety reset if returning to home screen with drawer closed
                    View bg = sDrawerBgRef.get();
                    if (bg == null || bg.getVisibility() != View.VISIBLE) {
                        sDrawerTracking = false;
                        animateDrawerZoom(0.0f);
                    }
                }
            });
        } catch (Throwable ignored) {}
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
                        sDrawerBgRef = new WeakReference<>(v);
                        sTokenViewRef = new WeakReference<>(v);
                        if (sWallpaperManager == null && v.getContext() != null) {
                            sWallpaperManager = WallpaperManager.getInstance(v.getContext().getApplicationContext());
                        }
                    }
                    int vis = (Integer) param.args[0];
                    if (vis == View.VISIBLE) {
                        if (sDrawerAnimator != null) sDrawerAnimator.cancel();
                        if (!sDrawerTracking) {
                            sDrawerTracking = true;
                            Choreographer.getInstance().postFrameCallback(sDrawerFrameCallback);
                        }
                    } else {
                        sDrawerTracking = false;
                        animateDrawerZoom(0.0f);
                    }
                }
            });
            logOnce("Hooked DrawerBackgroundView.setVisibility (realtime Choreographer)");
        } catch (Throwable ignored) {}
    }

    private static void hookRecentsTriggers(ClassLoader cl, String pkg) {
        hookAllByName(cl, pkg, "com.android.quickstep.OverviewCommandHelper", "onOverviewShown",
                () -> animateRecentsZoom(1.0f));
        hookAllByName(cl, pkg, "com.android.quickstep.recents.plugin.LauncherServer", "onEnterRecentsCompletelyCallback",
                () -> animateRecentsZoom(1.0f));
        hookAllByName(cl, pkg, "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor", "onEnterRecentsAnimEnd",
                () -> animateRecentsZoom(1.0f));

        hookAllByName(cl, pkg, "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor", "finishRecentsAnimationToHome",
                () -> animateRecentsZoom(0.0f));
        hookAllByName(cl, pkg, "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor", "finishRecentsAnimationToApp",
                () -> animateRecentsZoom(0.0f));
        hookAllByName(cl, pkg, "com.android.quickstep.gesture.otheractivity.VivoOtherActivityGestureProcessor", "finishRecentsAnimation",
                () -> animateRecentsZoom(0.0f));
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
                        }
                    } catch (Throwable ignored) {}
                }
            }

            final boolean isGestureProcessor = clsName.endsWith("GestureProcessor");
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
                                if (isGestureProcessor && "applyWallpaperScale".equals(name) && v >= 1.0f) {
                                    // Mirror realtime gesture scale into Recents zoom state
                                    float frac = (v - 1.0f) / 0.15f;
                                    setRecentsZoomRealtime(frac);
                                }
                                if (v > 1.001f && v < MAX_WALLPAPER_SCALE) {
                                    float boosted = Math.min(1.0f + (v - 1.0f) * SCALE_DELTA_MULTIPLIER, MAX_WALLPAPER_SCALE);
                                    param.args[i] = boosted;
                                }
                            }
                        }
                    });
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
