#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

cd "$HOME/OriginLiquidGlass"
PKG_PATH="app/src/main/java/com/lyfofashu05/originliquidglass"

cat << 'JAVA' > "$PKG_PATH/FlagshipAnimOnlyHook.java"
package com.lyfofashu05.originliquidglass;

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
    private static final AtomicInteger sTierBlockLogs = new AtomicInteger(0);
    private static final AtomicInteger sFeatLogs = new AtomicInteger(0);
    private static final AtomicInteger sPropLogs = new AtomicInteger(0);

    private static final String[] BLUR_CALLER_DENY = new String[]{
            "blur", "vblur", "scrim", "gaussian", "kawase", "backdrop", "realtimeblur", "vibrancy"
    };

    private static final Set<String> ENABLE_FEATURES = new HashSet<>();
    private static final Set<String> DISABLE_FEATURES = new HashSet<>();
    private static final Map<String, Boolean> PROP_BOOL_OVERRIDES = new HashMap<>();

    static {
        ENABLE_FEATURES.add("vivo.software.systemeffect");
        ENABLE_FEATURES.add("vivo.software.asyncanimboost");
        ENABLE_FEATURES.add("vivo.software.baranim");
        ENABLE_FEATURES.add("vivo.software.springlist");
        ENABLE_FEATURES.add("vivo.software.waveeffect");
        ENABLE_FEATURES.add("vivo.support.island");
        ENABLE_FEATURES.add("vivo.keyguard_full_aod.enable");
        ENABLE_FEATURES.add("vivo.launcher_keyguard_aod.anim");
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
        PROP_BOOL_OVERRIDES.put("persist.use.badget.anim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.recents.platformAnim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.multiwindow_split_switch_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.multiwindow_splittofull_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.preanimation_opt", true);
        PROP_BOOL_OVERRIDES.put("persist.bar.anim.color", true);
        PROP_BOOL_OVERRIDES.put("persist.navcolor.animate", true);
        PROP_BOOL_OVERRIDES.put("persist.wm.debug.predictive_back_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.debug.one_shot_anim_settings", true);
        PROP_BOOL_OVERRIDES.put("debug.animboost.shellstartingsurface", true);
        PROP_BOOL_OVERRIDES.put("ro.vivo.launcher_keyguard_aod.anim", true);

        PROP_BOOL_OVERRIDES.put("sys.recent.reduced_animation", false);
        PROP_BOOL_OVERRIDES.put("ro.vivo.unlock_anim.disable", false);
        PROP_BOOL_OVERRIDES.put("debug.disable_pickup_anim", false);
    }

    public static void install(ClassLoader cl, final String pkg) {
        hookLauncherAnimationGates(cl, pkg);
        hookSystemUIAnimationGates(cl, pkg);
        hookFtFeature(cl, pkg);
        hookSystemProperties(cl, pkg);
        hookFtBuildTier(cl, pkg);
        hookSpringKit(cl, pkg);
        hookLowRam(cl);
    }

    private static void hookLauncherAnimationGates(ClassLoader cl, final String pkg) {
        Class<?> featureUtils = XposedHelpers.findClassIfExists(
                "com.android.quickstep.utils.FeatureUtils", cl);
        if (featureUtils != null) {
            try {
                XposedBridge.hookAllMethods(featureUtils, "getAnimationGrade",
                        XC_MethodReplacement.returnConstant(1));
                XposedBridge.hookAllMethods(featureUtils, "isAnimationGrade1",
                        XC_MethodReplacement.returnConstant(true));
                XposedBridge.hookAllMethods(featureUtils, "isAnimationGrade2",
                        XC_MethodReplacement.returnConstant(false));
                XposedBridge.hookAllMethods(featureUtils, "isAnimationGrade3",
                        XC_MethodReplacement.returnConstant(false));
                XposedBridge.hookAllMethods(featureUtils, "isAnimationGrade3Or4",
                        XC_MethodReplacement.returnConstant(false));
                XposedBridge.hookAllMethods(featureUtils, "isAnimationGrade4",
                        XC_MethodReplacement.returnConstant(false));
                XposedBridge.hookAllMethods(featureUtils, "shouldSupportAnimationTrial",
                        XC_MethodReplacement.returnConstant(true));
                XposedBridge.log(HookEntry.TAG + ": Forced FeatureUtils AnimationGrade -> 1 in " + pkg);
            } catch (Throwable t) {
                XposedBridge.log(HookEntry.TAG + ": FeatureUtils hook err: " + t);
            }
        }

        Class<?> qfm = XposedHelpers.findClassIfExists(
                "com.android.quickstep.perf.QuickstepFeatureManager", cl);
        if (qfm != null) {
            try {
                XposedBridge.hookAllMethods(qfm, "isAnimGrade2",
                        XC_MethodReplacement.returnConstant(false));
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
                XposedBridge.log(HookEntry.TAG + ": Hooked QuickstepFeatureManager in " + pkg);
            } catch (Throwable t) {
                XposedBridge.log(HookEntry.TAG + ": QuickstepFeatureManager err: " + t);
            }
        }

        Class<?> recentsAnim = XposedHelpers.findClassIfExists(
                "com.android.quickstep.recents.utils.RecentsOpenAppAnimationUtils", cl);
        if (recentsAnim != null) {
            try {
                XposedBridge.hookAllMethods(recentsAnim, "isReducedAnimation",
                        XC_MethodReplacement.returnConstant(false));
                XposedBridge.hookAllMethods(recentsAnim, "needReducedAnimation",
                        XC_MethodReplacement.returnConstant(false));
                XposedBridge.log(HookEntry.TAG + ": Disabled RecentsOpenAppAnimationUtils reduced anim in " + pkg);
            } catch (Throwable ignored) {}
        }

        Class<?> mwHandler = XposedHelpers.findClassIfExists(
                "com.android.quickstep.gesture.otheractivity.MultiWindowGestureHandler", cl);
        if (mwHandler != null) {
            try {
                XposedBridge.hookAllMethods(mwHandler, "shouldUseNewAnimForSmallWindow",
                        XC_MethodReplacement.returnConstant(true));
            } catch (Throwable ignored) {}
        }

        Class<?> widgetAnim = XposedHelpers.findClassIfExists(
                "com.vivo.card.engine.sdk.widget.anim.WidgetBasicAnim", cl);
        if (widgetAnim != null) {
            try {
                XposedBridge.hookAllMethods(widgetAnim, "isSupportSpringAnim",
                        XC_MethodReplacement.returnConstant(true));
            } catch (Throwable ignored) {}
        }
    }

    private static void hookSystemUIAnimationGates(ClassLoader cl, final String pkg) {
        Class<?> leashUtils = XposedHelpers.findClassIfExists(
                "com.android.systemui.keyguard.util.WindowLeashUtils", cl);
        if (leashUtils != null) {
            try {
                XposedBridge.hookAllMethods(leashUtils, "isDisableUnlockAnim",
                        XC_MethodReplacement.returnConstant(false));
                XposedBridge.log(HookEntry.TAG + ": Forced WindowLeashUtils.isDisableUnlockAnim -> false in " + pkg);
            } catch (Throwable ignored) {}
        }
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
                        if (sFeatLogs.getAndIncrement() < 15) {
                            XposedBridge.log(HookEntry.TAG + ": FtFeature TRUE (" + feat + ") in " + pkg);
                        }
                    } else if (DISABLE_FEATURES.contains(feat)) {
                        param.setResult(false);
                        if (sFeatLogs.getAndIncrement() < 15) {
                            XposedBridge.log(HookEntry.TAG + ": FtFeature FALSE (" + feat + ") in " + pkg);
                        }
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(HookEntry.TAG + ": FtFeature hook err: " + t);
        }
    }

    private static void hookSystemProperties(ClassLoader cl, final String pkg) {
        Class<?> sysProps = XposedHelpers.findClassIfExists("android.os.SystemProperties", cl);
        if (sysProps == null) return;

        try {
            XposedBridge.hookAllMethods(sysProps, "getBoolean", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String)) return;
                    String key = (String) param.args[0];
                    Boolean override = PROP_BOOL_OVERRIDES.get(key);
                    if (override != null) {
                        param.setResult(override);
                        if (sPropLogs.getAndIncrement() < 20) {
                            XposedBridge.log(HookEntry.TAG + ": PropBool " + key + "=" + override + " in " + pkg);
                        }
                    }
                }
            });

            XposedBridge.hookAllMethods(sysProps, "getInt", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String)) return;
                    String key = (String) param.args[0];
                    if ("ro.system.vivo.tierlevel".equals(key)) {
                        for (String c : findRealCallers()) {
                            if (c != null && isBlurCaller(c)) return;
                        }
                        param.setResult(1);
                        return;
                    }
                    Boolean override = PROP_BOOL_OVERRIDES.get(key);
                    if (override != null) {
                        param.setResult(override ? 1 : 0);
                    }
                }
            });

            XposedBridge.hookAllMethods(sysProps, "get", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String)) return;
                    String key = (String) param.args[0];
                    if ("ro.system.vivo.tierlevel".equals(key)) {
                        for (String c : findRealCallers()) {
                            if (c != null && isBlurCaller(c)) return;
                        }
                        param.setResult("1");
                        return;
                    }
                    Boolean override = PROP_BOOL_OVERRIDES.get(key);
                    if (override != null) {
                        param.setResult(override ? "true" : "false");
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(HookEntry.TAG + ": SystemProperties hook err: " + t);
        }
    }

    private static void hookFtBuildTier(ClassLoader cl, final String pkg) {
        Class<?> ftBuild = XposedHelpers.findClassIfExists("android.os.FtBuild", cl);
        if (ftBuild == null) return;

        try {
            XposedBridge.hookAllMethods(ftBuild, "getTierLevel", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    String[] callers = findRealCallers();
                    for (String c : callers) {
                        if (c != null && isBlurCaller(c)) {
                            if (sTierBlockLogs.getAndIncrement() < 10) {
                                XposedBridge.log(HookEntry.TAG + ": Kept Tier 3 for blur in " + pkg + " <- " + c);
                            }
                            return;
                        }
                    }
                    param.setResult(1);
                    if (sTierGrantLogs.getAndIncrement() < 12) {
                        XposedBridge.log(HookEntry.TAG + ": Granted Tier 1 in " + pkg + " <- " + callers[0]);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(HookEntry.TAG + ": FtBuild hook err: " + t);
        }
    }

    private static void hookSpringKit(ClassLoader cl, final String pkg) {
        Class<?> springCls = XposedHelpers.findClassIfExists(
                "com.vivo.multilands.springkit.rebound.Spring", cl);
        if (springCls != null) {
            try {
                XposedBridge.hookAllMethods(springCls, "isEnableSmoothSpringBack",
                        XC_MethodReplacement.returnConstant(true));
            } catch (Throwable ignored) {}
        }

        Class<?> scrollerCls = XposedHelpers.findClassIfExists(
                "com.vivo.multilands.springkit.scorller.ReboundOverScroller", cl);
        if (scrollerCls != null) {
            try {
                XposedBridge.hookAllMethods(scrollerCls, "isEnableSmoothSpringBackX",
                        XC_MethodReplacement.returnConstant(true));
                XposedBridge.hookAllMethods(scrollerCls, "isEnableSmoothSpringBackY",
                        XC_MethodReplacement.returnConstant(true));
            } catch (Throwable ignored) {}
        }
    }

    private static void hookLowRam(ClassLoader cl) {
        Class<?> amCls = XposedHelpers.findClassIfExists("android.app.ActivityManager", cl);
        if (amCls != null) {
            try {
                XposedBridge.hookAllMethods(amCls, "isLowRamDevice",
                        XC_MethodReplacement.returnConstant(false));
                XposedBridge.hookAllMethods(amCls, "isLowRamDeviceStatic",
                        XC_MethodReplacement.returnConstant(false));
            } catch (Throwable ignored) {}
        }
    }

    private static String[] findRealCallers() {
        StackTraceElement[] trace = new Throwable().getStackTrace();
        String[] result = new String[]{"unknown", null, null, null};
        int filled = 0;
        for (int i = 2; i < trace.length && filled < result.length; i++) {
            String cn = trace[i].getClassName();
            if (cn.equals("android.os.FtBuild") || cn.startsWith("com.lyfofashu05")) continue;
            if (cn.startsWith("com.vivo.") || cn.startsWith("com.android.")
                    || cn.startsWith("com.bbk.") || cn.startsWith("apptransition.")
                    || cn.startsWith("android.") || cn.startsWith("vivo.")) {
                result[filled++] = cn + "." + trace[i].getMethodName();
            }
        }
        return result;
    }

    private static boolean isBlurCaller(String caller) {
        String lower = caller.toLowerCase();
        for (String deny : BLUR_CALLER_DENY) {
            if (lower.contains(deny)) return true;
        }
        return false;
    }
}
JAVA

git add .
git commit -m "feat: hook QuickstepFeatureManager, RecentsOpenAppAnimationUtils, WindowLeashUtils & isLowRamDeviceStatic"
git push origin main

./deploy.sh
