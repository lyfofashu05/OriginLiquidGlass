package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class FlagshipAnimOnlyHook {
    private static final AtomicInteger sTierGrantLogs = new AtomicInteger(0);
    private static final AtomicInteger sFeatLogs = new AtomicInteger(0);

    private static final String[] BLUR_CALLER_DENY = new String[]{
            "blur", "vblur", "scrim", "gaussian", "kawase", "backdrop", "realtimeblur", "vibrancy"
    };

    private static final Set<String> ENABLE_FEATURES = new HashSet<>();
    private static final Set<String> DISABLE_FEATURES = new HashSet<>();
    private static final Map<String, Boolean> PROP_BOOL_OVERRIDES = new HashMap<>();

    static {
        ENABLE_FEATURES.add("vivo.software.asyncanimboost");
        ENABLE_FEATURES.add("vivo.software.baranim");
        ENABLE_FEATURES.add("vivo.software.springlist");
        ENABLE_FEATURES.add("vivo.software.springeffect");
        ENABLE_FEATURES.add("vivo.software.transitionroundcorner");
        ENABLE_FEATURES.add("vivo.support.island");
        ENABLE_FEATURES.add("vivo.recents.platformAnim");
        ENABLE_FEATURES.add("vivo.multiwindow_split_switch_anim");
        ENABLE_FEATURES.add("vivo.multiwindow_splittofull_anim");
        ENABLE_FEATURES.add("vivo.widget.support.start.anim.widget_screenshot");
        ENABLE_FEATURES.add("vivo.preanimation_opt");

        DISABLE_FEATURES.add("vivo.software.no.animation.horizontal.swipe");
        DISABLE_FEATURES.add("vivo.unlock_anim.disable");
        DISABLE_FEATURES.add("vivo.software.disable_island");

        PROP_BOOL_OVERRIDES.put("persist.anim.support.app_transition_os6", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.app_transition_os6_2", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.async_start", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.close_recent", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.floating_enable", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.one_shot", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.one_widget_shot", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.ura_launcher", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.ura_support", true);
        PROP_BOOL_OVERRIDES.put("persist.anim.support.widget_break_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.folder.anim.support.layer.anim", true);
        PROP_BOOL_OVERRIDES.put("persist.folder.layer.anim.overlay.doAnim", true);
        PROP_BOOL_OVERRIDES.put("persist.island.support.deform", true);
        PROP_BOOL_OVERRIDES.put("persist.island.support.shrink", true);
        PROP_BOOL_OVERRIDES.put("persist.use.badget.anim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.recents.platformAnim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.multiwindow_split_switch_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.multiwindow_splittofull_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.bar.anim.color", true);
        PROP_BOOL_OVERRIDES.put("persist.navcolor.animate", true);
        PROP_BOOL_OVERRIDES.put("persist.wm.debug.predictive_back_anim", true);
        PROP_BOOL_OVERRIDES.put("sys.recent.reduced_animation", false);
        PROP_BOOL_OVERRIDES.put("ro.vivo.unlock_anim.disable", false);
        PROP_BOOL_OVERRIDES.put("debug.disable_pickup_anim", false);
    }

    public static void install(ClassLoader cl, final String pkg) {
        hookLauncherGates(cl, pkg);
        hookSystemUIGates(cl, pkg);
        hookFtFeature(cl, pkg);
        hookSystemPropertiesSafe(cl);
        hookFtBuild(cl, pkg);
        hookSpringKit(cl);
    }

    public static void installPluginOnly(ClassLoader cl, final String pkg) {
        hookBool(cl, "com.vivo.systemuiplugin.systemui.qs.utils.QuickSettingsUtils", "isSupportSpring", true, pkg);
        hookBool(cl, "com.vivo.systemuiplugin.common.utils.SystemPropertiesFacade", "supportAtomIsland", true, pkg);
        hookBool(cl, "com.vivo.systemuiplugin.keyguard.time.style.animator.strategy.MatrixStrategy", "isNeedPlayDeformSpringAnim", true, pkg);
        hookBool(cl, "com.vivo.systemuiplugin.keyguard.time.style.animator.strategy.MatrixStrategy", "needPlayDeformSpringAnim", true, pkg);
        hookBool(cl, "com.vivo.springkit.snap.FlingSnapHelper", "isEnableRebound", true, pkg);
    }

    private static void hookBool(ClassLoader cl, String className, String methodName, boolean value, String pkg) {
        Class<?> cls = XposedHelpers.findClassIfExists(className, cl);
        if (cls == null) return;
        for (Method m : cls.getDeclaredMethods()) {
            if (!m.getName().equals(methodName)) continue;
            Class<?> rt = m.getReturnType();
            if (rt == boolean.class || rt == Boolean.class) {
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(value));
                    XposedBridge.log(HookEntry.TAG + ": Hooked " + cls.getSimpleName() + "." + methodName + " -> " + value + " (" + pkg + ")");
                } catch (Throwable ignored) {}
            } else {
                XposedBridge.log(HookEntry.TAG + ": Skipped non-boolean " + cls.getSimpleName() + "." + methodName + " returns " + rt.getSimpleName());
            }
        }
    }

    private static void hookInt(ClassLoader cl, String className, String methodName, int value, String pkg) {
        Class<?> cls = XposedHelpers.findClassIfExists(className, cl);
        if (cls == null) return;
        for (Method m : cls.getDeclaredMethods()) {
            if (!m.getName().equals(methodName)) continue;
            Class<?> rt = m.getReturnType();
            if (rt == int.class || rt == Integer.class) {
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(value));
                    XposedBridge.log(HookEntry.TAG + ": Hooked " + cls.getSimpleName() + "." + methodName + " -> " + value + " (" + pkg + ")");
                } catch (Throwable ignored) {}
            }
        }
    }

    private static void hookLauncherGates(ClassLoader cl, final String pkg) {
        String fu = "com.android.quickstep.utils.FeatureUtils";
        hookInt(cl, fu, "getAnimationGrade", 1, pkg);
        hookBool(cl, fu, "isAnimationGrade1", true, pkg);
        hookBool(cl, fu, "isAnimationGrade2", false, pkg);
        hookBool(cl, fu, "isAnimationGrade3", false, pkg);
        hookBool(cl, fu, "isAnimationGrade3Or4", false, pkg);
        hookBool(cl, fu, "isAnimationGrade4", false, pkg);
        hookBool(cl, fu, "shouldSupportAnimationTrial", true, pkg);

        Class<?> qfm = XposedHelpers.findClassIfExists("com.android.quickstep.perf.QuickstepFeatureManager", cl);
        if (qfm != null) {
            hookBool(cl, qfm.getName(), "isAnimGrade2", false, pkg);
            try {
                XposedBridge.hookAllConstructors(qfm, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        try {
                            int orig = XposedHelpers.getIntField(param.thisObject, "mPlatformAnimLevel");
                            XposedHelpers.setIntField(param.thisObject, "mPlatformAnimLevel", 1);
                            XposedBridge.log(HookEntry.TAG + ": QuickstepFeatureManager mPlatformAnimLevel " + orig + " -> 1");
                        } catch (Throwable ignored) {}
                    }
                });
            } catch (Throwable ignored) {}
        }

        Class<?> recentsAnim = XposedHelpers.findClassIfExists("com.android.quickstep.recents.utils.RecentsOpenAppAnimationUtils", cl);
        if (recentsAnim != null) {
            try { XposedHelpers.setStaticBooleanField(recentsAnim, "reducedAnimation", false); } catch (Throwable ignored) {}
            hookBool(cl, recentsAnim.getName(), "isReducedAnimation", false, pkg);
            hookBool(cl, recentsAnim.getName(), "needReducedAnimation", false, pkg);
        }

        hookBool(cl, "com.android.quickstep.gesture.otheractivity.MultiWindowGestureHandler", "shouldUseNewAnimForSmallWindow", true, pkg);
        hookBool(cl, "com.android.quickstep.sysytemui.VivoIslandController", "supportIIslandInterfaceService", true, pkg);
        hookBool(cl, "com.vivo.card.engine.sdk.widget.anim.WidgetBasicAnim", "isSupportSpringAnim", true, pkg);
    }

    private static void hookSystemUIGates(ClassLoader cl, final String pkg) {
        hookBool(cl, "com.android.systemui.keyguard.util.WindowLeashUtils", "isDisableUnlockAnim", false, pkg);
        hookBool(cl, "com.vivo.keyguard.model.KeyguardWatcher", "isLauncherNoUnlockAnim", false, pkg);
        hookBool(cl, "com.vivo.keyguard.presenter.VivoKeyguardMediator", "isDisableUnlockAnim", false, pkg);
        hookBool(cl, "com.vivo.keyguard.presenter.VivoKeyguardMediator", "isDisableUnlockAnimByBio", false, pkg);
        hookBool(cl, "com.vivo.keyguard.presenter.VivoKeyguardMediator", "isLauncherNoUnlockAnim", false, pkg);
        hookBool(cl, "com.vivo.keyguard.presenter.VivoKeyguardMediator", "checkForbidOneShot", false, pkg);
        hookBool(cl, "com.vivo.framework.pem.VivoStatsImpl", "getWallpaperEnterAnimatorEnable", true, pkg);
    }

    private static void hookFtFeature(ClassLoader cl, final String pkg) {
        Class<?> ftFeature = XposedHelpers.findClassIfExists("android.util.FtFeature", cl);
        if (ftFeature == null) return;
        try {
            XposedBridge.hookAllMethods(ftFeature, "isFeatureSupport", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String)) return;
                    String feat = (String) param.args[0];
                    if (ENABLE_FEATURES.contains(feat)) {
                        param.setResult(true);
                        if (sFeatLogs.getAndIncrement() < 10) {
                            XposedBridge.log(HookEntry.TAG + ": FtFeature TRUE (" + feat + ") in " + pkg);
                        }
                    } else if (DISABLE_FEATURES.contains(feat)) {
                        param.setResult(false);
                    }
                }
            });
        } catch (Throwable ignored) {}
    }

    private static void hookSystemPropertiesSafe(ClassLoader cl) {
        Class<?> sysProps = XposedHelpers.findClassIfExists("android.os.SystemProperties", cl);
        if (sysProps == null) return;
        try {
            XposedBridge.hookAllMethods(sysProps, "getBoolean", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String)) return;
                    Boolean override = PROP_BOOL_OVERRIDES.get((String) param.args[0]);
                    if (override != null) param.setResult(override);
                }
            });
        } catch (Throwable ignored) {}
    }

    private static void hookFtBuild(ClassLoader cl, final String pkg) {
        Class<?> ftBuild = XposedHelpers.findClassIfExists("android.os.FtBuild", cl);
        if (ftBuild == null) return;
        try {
            XposedBridge.hookAllMethods(ftBuild, "getTierLevel", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (hasBlurCaller()) return;
                    param.setResult(1);
                    if (sTierGrantLogs.getAndIncrement() < 8) {
                        XposedBridge.log(HookEntry.TAG + ": Granted Tier 1 in " + pkg);
                    }
                }
            });
            XposedBridge.hookAllMethods(ftBuild, "isFlagshipMachine", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (hasBlurCaller()) return;
                    param.setResult(true);
                }
            });
        } catch (Throwable ignored) {}
    }

    private static void hookSpringKit(ClassLoader cl) {
        hookBool(cl, "com.vivo.multilands.springkit.rebound.Spring", "isEnableSmoothSpringBack", true, "spring");
        hookBool(cl, "com.vivo.multilands.springkit.scorller.ReboundOverScroller", "isEnableSmoothSpringBackX", true, "spring");
        hookBool(cl, "com.vivo.multilands.springkit.scorller.ReboundOverScroller", "isEnableSmoothSpringBackY", true, "spring");
    }

    private static boolean hasBlurCaller() {
        StackTraceElement[] trace = new Throwable().getStackTrace();
        int limit = Math.min(trace.length, 12);
        for (int i = 2; i < limit; i++) {
            String frame = (trace[i].getClassName() + "." + trace[i].getMethodName()).toLowerCase();
            for (String deny : BLUR_CALLER_DENY) {
                if (frame.contains(deny)) return true;
            }
        }
        return false;
    }
}
