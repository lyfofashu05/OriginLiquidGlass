package com.lyfofashu05.originliquidglass;

import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class FlagshipAnimOnlyHook {
    private static final AtomicInteger sGrantLogs = new AtomicInteger(0);
    private static final AtomicInteger sBlockLogs = new AtomicInteger(0);

    private static final String[] BLUR_CALLER_DENY = new String[]{
            "blur", "vblur", "scrim", "gaussian", "kawase", "backdrop", "realtimeblur"
    };

    public static void install(ClassLoader cl, final String pkg) {
        Class<?> ftBuild = XposedHelpers.findClassIfExists("android.os.FtBuild", cl);
        if (ftBuild != null) {
            try {
                XposedBridge.hookAllMethods(ftBuild, "getTierLevel", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        String caller = findRelevantCaller();
                        if (caller != null && isBlurCaller(caller)) {
                            if (sBlockLogs.getAndIncrement() < 8) {
                                XposedBridge.log(HookEntry.TAG + ": Kept stock Tier 3 for blur caller in " + pkg + " <- " + caller);
                            }
                            return;
                        }
                        param.setResult(1);
                        if (sGrantLogs.getAndIncrement() < 12) {
                            XposedBridge.log(HookEntry.TAG + ": Granted Tier 1 in " + pkg + " <- " + caller);
                        }
                    }
                });
            } catch (Throwable t) {
                XposedBridge.log(HookEntry.TAG + ": FtBuild hook err: " + t);
            }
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

    private static String findRelevantCaller() {
        StackTraceElement[] trace = new Throwable().getStackTrace();
        int limit = Math.min(trace.length, 10);
        for (int i = 3; i < limit; i++) {
            String cn = trace[i].getClassName();
            if (cn.contains("xposed") || cn.contains("LSPHooker") || cn.equals("android.os.FtBuild") || cn.startsWith("com.lyfofashu05")) {
                continue;
            }
            return cn + "." + trace[i].getMethodName();
        }
        return "unknown";
    }

    private static boolean isBlurCaller(String caller) {
        String lower = caller.toLowerCase();
        for (String deny : BLUR_CALLER_DENY) {
            if (lower.contains(deny)) return true;
        }
        return false;
    }
}
