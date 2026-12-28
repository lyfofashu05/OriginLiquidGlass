#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

cd "$HOME/OriginLiquidGlass"
PKG_PATH="app/src/main/java/com/lyfofashu05/originliquidglass"

# 1. HookEntry.java - Also install FlagshipAnimOnlyHook on the dynamic SystemUIPlugin ClassLoader!
cat << 'JAVA' > "$PKG_PATH/HookEntry.java"
package com.lyfofashu05.originliquidglass;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class HookEntry implements IXposedHookLoadPackage {
    public static final String TAG = "OriginLiquidGlass";
    private static final Set<ClassLoader> sHookedPluginLoaders =
            Collections.newSetFromMap(new WeakHashMap<ClassLoader, Boolean>());

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        String pkg = lpparam.packageName;
        if ("android".equals(pkg)
                || "com.vivo.globalanimation".equals(pkg)
                || "com.android.launcher3".equals(pkg)
                || "com.bbk.launcher2".equals(pkg)) {
            XposedBridge.log(TAG + ": Installing FULL OS Flagship Animations in " + pkg);
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
        } else if ("com.android.systemui".equals(pkg)) {
            XposedBridge.log(TAG + ": Installing FULL OS Flagship Animations in SystemUI (+ Plugin watcher)");
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
            watchSystemUIPluginClassLoader();
        } else if ("com.vivo.systemuiplugin".equals(pkg)) {
            XposedBridge.log(TAG + ": Direct hook com.vivo.systemuiplugin");
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
            LockscreenGlassClockHook.install(lpparam.classLoader);
        }
    }

    private static void watchSystemUIPluginClassLoader() {
        try {
            Class<?> baseDexCl = XposedHelpers.findClass("dalvik.system.BaseDexClassLoader", null);
            XposedBridge.hookAllConstructors(baseDexCl, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0) return;
                    Object first = param.args[0];
                    if (first instanceof String && ((String) first).contains("SystemUIPlugin")) {
                        ClassLoader pluginCl = (ClassLoader) param.thisObject;
                        synchronized (sHookedPluginLoaders) {
                            if (sHookedPluginLoaders.contains(pluginCl)) return;
                            sHookedPluginLoaders.add(pluginCl);
                        }
                        XposedBridge.log(TAG + ": Captured live SystemUIPlugin ClassLoader -> " + first);
                        FlagshipAnimOnlyHook.install(pluginCl, "com.vivo.systemuiplugin(dyn)");
                        LockscreenGlassClockHook.install(pluginCl);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": watchSystemUIPluginClassLoader err: " + t);
        }
    }
}
JAVA

# 2. FlagshipAnimOnlyHook.java - Complete OS-wide animation unlocker (zero blur lag)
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
        // All animation, spring, transition, island, AOD & system effect FtFeatures (NO heavy blur)
        ENABLE_FEATURES.add("vivo.software.systemeffect");
        ENABLE_FEATURES.add("vivo.software.asyncanimboost");
        ENABLE_FEATURES.add("vivo.software.baranim");
        ENABLE_FEATURES.add("vivo.software.springlist");
        ENABLE_FEATURES.add("vivo.software.springeffect");
        ENABLE_FEATURES.add("vivo.software.transitionroundcorner");
        ENABLE_FEATURES.add("vivo.software.waveeffect");
        ENABLE_FEATURES.add("vivo.software.gloanimation.lighteffectmusic");
        ENABLE_FEATURES.add("vivo.support.island");
        ENABLE_FEATURES.add("vivo.notification.ISLAND_NOTI_SUPPORT");
        ENABLE_FEATURES.add("vivo.keyguard_full_aod.enable");
        ENABLE_FEATURES.add("vivo.launcher_keyguard_aod.anim");
        ENABLE_FEATURES.add("vivo.recents.platformAnim");
        ENABLE_FEATURES.add("vivo.multiwindow_split_switch_anim");
        ENABLE_FEATURES.add("vivo.multiwindow_splittofull_anim");
        ENABLE_FEATURES.add("vivo.widget.support.start.anim.widget_screenshot");
        ENABLE_FEATURES.add("vivo.preanimation_opt");
        ENABLE_FEATURES.add("vivo.animation.custom");
        ENABLE_FEATURES.add("vivo.NotOccludesParentActivity_run_bbklauncherAnim");

        // Disable animation blockers
        DISABLE_FEATURES.add("vivo.software.no.animation.horizontal.swipe");
        DISABLE_FEATURES.add("vivo.unlock_anim.disable");
        DISABLE_FEATURES.add("vivo.software.disable_island");

        // SystemProperties boolean overrides (keep frame_blur / dyblur / background_blur untouched)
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
        PROP_BOOL_OVERRIDES.put("persist.vivo.animation.custom", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.recents.platformAnim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.multiwindow_split_switch_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.multiwindow_splittofull_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.vivo.preanimation_opt", true);
        PROP_BOOL_OVERRIDES.put("persist.bar.anim.color", true);
        PROP_BOOL_OVERRIDES.put("persist.navcolor.animate", true);
        PROP_BOOL_OVERRIDES.put("persist.wm.debug.predictive_back_anim", true);
        PROP_BOOL_OVERRIDES.put("persist.debug.one_shot_anim_settings", true);
        PROP_BOOL_OVERRIDES.put("persist.sys.promotion_supported", true);
        PROP_BOOL_OVERRIDES.put("persist.debug.promotion_supported", true);
        PROP_BOOL_OVERRIDES.put("debug.animboost.shellstartingsurface", true);
        PROP_BOOL_OVERRIDES.put("debug.animboost.shellstartingsurface.enable", true);
        PROP_BOOL_OVERRIDES.put("ro.vivo.launcher_keyguard_aod.anim", true);
        PROP_BOOL_OVERRIDES.put("ro.vivo.keyguard_full_aod.enable", true);

        // Turn OFF low-ram / reduced-anim / unlock-disable flags
        PROP_BOOL_OVERRIDES.put("sys.recent.reduced_animation", false);
        PROP_BOOL_OVERRIDES.put("ro.vivo.unlock_anim.disable", false);
        PROP_BOOL_OVERRIDES.put("ro.vivo.low_ram", false);
        PROP_BOOL_OVERRIDES.put("ro.config.low_ram", false);
        PROP_BOOL_OVERRIDES.put("debug.force_low_ram", false);
        PROP_BOOL_OVERRIDES.put("persist.vivo.opsz.lowram", false);
        PROP_BOOL_OVERRIDES.put("debug.disable_pickup_anim", false);
        PROP_BOOL_OVERRIDES.put("ro.vivo.promotion_disable_default_state", false);
        PROP_BOOL_OVERRIDES.put("persist.debug.qs_close_all_effect", false);
    }

    public static void install(ClassLoader cl, final String pkg) {
        hookLauncherGates(cl, pkg);
        hookSystemUIAndPluginGates(cl, pkg);
        hookFrameworkAndServiceGates(cl, pkg);
        hookFtFeature(cl, pkg);
        hookSystemProperties(cl, pkg);
        hookFtBuild(cl, pkg);
        hookSpringKit(cl);
        hookLowRam(cl);
    }

    private static void hookConst(ClassLoader cl, String className, String methodName, Object value, String pkg) {
        Class<?> cls = XposedHelpers.findClassIfExists(className, cl);
        if (cls == null) return;
        try {
            XposedBridge.hookAllMethods(cls, methodName, XC_MethodReplacement.returnConstant(value));
            XposedBridge.log(HookEntry.TAG + ": Hooked " + cls.getSimpleName() + "." + methodName + " -> " + value + " (" + pkg + ")");
        } catch (Throwable ignored) {}
    }

    private static void hookLauncherGates(ClassLoader cl, final String pkg) {
        String fu = "com.android.quickstep.utils.FeatureUtils";
        hookConst(cl, fu, "getAnimationGrade", 1, pkg);
        hookConst(cl, fu, "isAnimationGrade1", true, pkg);
        hookConst(cl, fu, "isAnimationGrade2", false, pkg);
        hookConst(cl, fu, "isAnimationGrade3", false, pkg);
        hookConst(cl, fu, "isAnimationGrade3Or4", false, pkg);
        hookConst(cl, fu, "isAnimationGrade4", false, pkg);
        hookConst(cl, fu, "shouldSupportAnimationTrial", true, pkg);

        Class<?> qfm = XposedHelpers.findClassIfExists("com.android.quickstep.perf.QuickstepFeatureManager", cl);
        if (qfm != null) {
            try {
                XposedBridge.hookAllMethods(qfm, "isAnimGrade2", XC_MethodReplacement.returnConstant(false));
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
            try {
                XposedHelpers.setStaticBooleanField(recentsAnim, "reducedAnimation", false);
            } catch (Throwable ignored) {}
            hookConst(cl, recentsAnim.getName(), "isReducedAnimation", false, pkg);
            hookConst(cl, recentsAnim.getName(), "needReducedAnimation", false, pkg);
        }

        hookConst(cl, "com.android.quickstep.gesture.otheractivity.MultiWindowGestureHandler", "shouldUseNewAnimForSmallWindow", true, pkg);
        hookConst(cl, "com.android.quickstep.sysytemui.VivoIslandController", "supportIIslandInterfaceService", true, pkg);
        hookConst(cl, "com.vivo.card.engine.sdk.widget.anim.WidgetBasicAnim", "isSupportSpringAnim", true, pkg);
    }

    private static void hookSystemUIAndPluginGates(ClassLoader cl, final String pkg) {
        // SystemUI unlock, keyguard & multiwindow transition gates
        hookConst(cl, "com.android.systemui.keyguard.util.WindowLeashUtils", "isDisableUnlockAnim", false, pkg);
        hookConst(cl, "com.vivo.keyguard.model.KeyguardWatcher", "isLauncherNoUnlockAnim", false, pkg);
        hookConst(cl, "com.vivo.keyguard.presenter.VivoKeyguardMediator", "isDisableUnlockAnim", false, pkg);
        hookConst(cl, "com.vivo.keyguard.presenter.VivoKeyguardMediator", "isDisableUnlockAnimByBio", false, pkg);
        hookConst(cl, "com.vivo.keyguard.presenter.VivoKeyguardMediator", "isLauncherNoUnlockAnim", false, pkg);
        hookConst(cl, "com.vivo.keyguard.presenter.VivoKeyguardMediator", "checkForbidOneShot", false, pkg);
        hookConst(cl, "com.vivo.fastrenderengine.utils.DeviceUtils", "isSupportSystemEffect", true, pkg);

        // SystemUIPlugin QS spring, Control Center, Island, WaveEffect & OS5/6 AOD animations
        hookConst(cl, "com.vivo.systemuiplugin.systemui.qs.utils.QuickSettingsUtils", "isSupportSpring", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.common.utils.SystemPropertiesFacade", "supportAtomIsland", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.common.utils.SystemPropertiesFacade", "isIslandTextVibrancyEffectDisableDevices", false, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.keyguard.util.PluginPropertiesFacade", "isWaveEffectSupported", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.keyguard.time.style.animator.TimeAnimatorRepo", "isSupportOs5AodAnimation", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.keyguard.time.style.animator.strategy.MatrixStrategy", "isNeedPlayDeformSpringAnim", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.keyguard.time.style.animator.strategy.MatrixStrategy", "needPlayDeformSpringAnim", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.keyguard.wallpaper.WallpaperTypeRepo", "isSupportOs5AodAnimation", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.keyguard.wallpaper.WallpaperTypeRepo", "isDefaultSupportOs5AodAnimation", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.keyguard.wallpaper.WallpaperTypeRepo", "getSupportOs5AodAnimation", true, pkg);
        hookConst(cl, "com.vivo.systemuiplugin.keyguard.appwidget.KeyguardWidgetViewModel", "supportFullAodType", true, pkg);
        hookConst(cl, "com.vivo.springkit.snap.FlingSnapHelper", "isEnableRebound", true, pkg);
    }

    private static void hookFrameworkAndServiceGates(ClassLoader cl, final String pkg) {
        // Wallpaper enter animation, OneShot perf level, Unlock animator & Island
        hookConst(cl, "com.vivo.framework.pem.VivoStatsImpl", "getWallpaperEnterAnimatorEnable", true, pkg);
        hookConst(cl, "android.view.VivoViewRootImplImpl", "supportFullAod", true, pkg);
        hookConst(cl, "com.vivo.vdragdrop.util.SystemUtils", "islandDisable", false, pkg);
        hookConst(cl, "com.vivoframework.originui.fastrenderengine.com.vivo.fastrenderengine.utils.DeviceUtils", "isSupportSystemEffect", true, pkg);
        hookConst(cl, "com.vivo.services.rrm.OneShotAnimSettings", "isTargetPerfLevel", true, pkg);
        hookConst(cl, "com.android.server.wm.VivoWmsImpl", "useUnlockAnimator", true, pkg);
        hookConst(cl, "com.android.server.wm.SnapshotWindow", "useUnlockAnimator", true, pkg);
        hookConst(cl, "com.android.server.display.VivoColorFadeImpl", "isColorFadeUnlockAnim", true, pkg);
        hookConst(cl, "com.android.server.policy.VivoRatioControllerUtilsImpl", "getIsTierProduct", true, pkg);
        hookConst(cl, "com.android.server.net.watchlist.vivonetevolve.common.MemInfo", "isLowRam4", false, pkg);
        hookConst(cl, "com.android.server.net.watchlist.vivonetevolve.common.MemInfo", "isLowRam6", false, pkg);
        hookConst(cl, "com.android.server.net.watchlist.vivonetevolve.common.MemInfo", "isLowRam4Or6", false, pkg);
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
                        if (hasBlurCaller()) return;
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
                        if (hasBlurCaller()) return;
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

    private static void hookFtBuild(ClassLoader cl, final String pkg) {
        Class<?> ftBuild = XposedHelpers.findClassIfExists("android.os.FtBuild", cl);
        if (ftBuild == null) return;

        try {
            XposedBridge.hookAllMethods(ftBuild, "getTierLevel", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (hasBlurCaller()) {
                        if (sTierBlockLogs.getAndIncrement() < 10) {
                            XposedBridge.log(HookEntry.TAG + ": Kept Tier 3 for blur in " + pkg);
                        }
                        return;
                    }
                    param.setResult(1);
                    if (sTierGrantLogs.getAndIncrement() < 10) {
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
        } catch (Throwable t) {
            XposedBridge.log(HookEntry.TAG + ": FtBuild hook err: " + t);
        }
    }

    private static void hookSpringKit(ClassLoader cl) {
        Class<?> springCls = XposedHelpers.findClassIfExists("com.vivo.multilands.springkit.rebound.Spring", cl);
        if (springCls != null) {
            try {
                XposedBridge.hookAllMethods(springCls, "isEnableSmoothSpringBack", XC_MethodReplacement.returnConstant(true));
            } catch (Throwable ignored) {}
        }
        Class<?> scrollerCls = XposedHelpers.findClassIfExists("com.vivo.multilands.springkit.scorller.ReboundOverScroller", cl);
        if (scrollerCls != null) {
            try {
                XposedBridge.hookAllMethods(scrollerCls, "isEnableSmoothSpringBackX", XC_MethodReplacement.returnConstant(true));
                XposedBridge.hookAllMethods(scrollerCls, "isEnableSmoothSpringBackY", XC_MethodReplacement.returnConstant(true));
            } catch (Throwable ignored) {}
        }
    }

    private static void hookLowRam(ClassLoader cl) {
        Class<?> amCls = XposedHelpers.findClassIfExists("android.app.ActivityManager", cl);
        if (amCls != null) {
            try {
                XposedBridge.hookAllMethods(amCls, "isLowRamDevice", XC_MethodReplacement.returnConstant(false));
                XposedBridge.hookAllMethods(amCls, "isLowRamDeviceStatic", XC_MethodReplacement.returnConstant(false));
            } catch (Throwable ignored) {}
        }
    }

    private static boolean hasBlurCaller() {
        StackTraceElement[] trace = new Throwable().getStackTrace();
        int limit = Math.min(trace.length, 14);
        for (int i = 2; i < limit; i++) {
            String frame = (trace[i].getClassName() + "." + trace[i].getMethodName()).toLowerCase();
            for (String deny : BLUR_CALLER_DENY) {
                if (frame.contains(deny)) return true;
            }
        }
        return false;
    }
}
JAVA

git add .
git commit -m "feat: full OS-wide flagship animations (FtBuild.isFlagshipMachine, SystemUIPlugin QS/AOD/Island, WallpaperEnterAnimator, lowram off)"
git push origin main

./deploy.sh
