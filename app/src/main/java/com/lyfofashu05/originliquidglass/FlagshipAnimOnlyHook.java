package com.lyfofashu05.originliquidglass;

import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class FlagshipAnimOnlyHook {
    private static final AtomicInteger sAnimHitLogs = new AtomicInteger(0);

    private static final String[] ANIM_CALLER_ALLOW = new String[]{
            "anim", "spring", "transition", "gesture", "quickstep",
            "recents", "apptransition", "dynamicanimation", "interpolator",
            "folder", "drag", "unlock", "keyguard", "aod", "physics"
    };

    private static final String[] BLUR_CALLER_DENY = new String[]{
            "blur", "vblur", "scrim", "material", "gaussian", "kawase"
    };

    public static void install(ClassLoader cl, final String pkg) {
        // 1. Selective FtBuild.getTierLevel() -> Tier 1 ONLY for animation/transition callers
        Class<?> ftBuild = XposedHelpers.findClassIfExists("android.os.FtBuild", cl);
        if (ftBuild != null) {
            try {
                XposedBridge.hookAllMethods(ftBuild, "getTierLevel", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (isAnimationCaller()) {
                            param.setResult(1);
                            if (sAnimHitLogs.getAndIncrement() < 10) {
                                XposedBridge.log(HookEntry.TAG + ": Granted Tier 1 anim in " + pkg);
                            }
                        }
                    }
                });
            } catch (Throwable t) {
                XposedBridge.log(HookEntry.TAG + ": FtBuild hook err: " + t);
            }
        }

        // 2. Force WidgetBasicAnim.isSupportSpringAnim() -> true
        Class<?> widgetAnim = XposedHelpers.findClassIfExists(
                "com.vivo.card.engine.sdk.widget.anim.WidgetBasicAnim", cl);
        if (widgetAnim != null) {
            try {
                XposedBridge.hookAllMethods(widgetAnim, "isSupportSpringAnim",
                        XC_MethodReplacement.returnConstant(true));
            } catch (Throwable ignored) {}
        }
    }

    private static boolean isAnimationCaller() {
        StackTraceElement[] trace = new Throwable().getStackTrace();
        boolean matchedAnim = false;
        int limit = Math.min(trace.length, 9);
        for (int i = 2; i < limit; i++) {
            String frame = (trace[i].getClassName() + "." + trace[i].getMethodName()).toLowerCase();
            for (String deny : BLUR_CALLER_DENY) {
                if (frame.contains(deny)) return false;
            }
            if (!matchedAnim) {
                for (String allow : ANIM_CALLER_ALLOW) {
                    if (frame.contains(allow)) {
                        matchedAnim = true;
                        break;
                    }
                }
            }
        }
        return matchedAnim;
    }
}
