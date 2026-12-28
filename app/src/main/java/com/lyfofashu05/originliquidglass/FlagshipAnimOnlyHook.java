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
                        String[] callers = findRealCallersAfterFtBuild();
                        String topCaller = callers[0];
                        for (String c : callers) {
                            if (c != null && isBlurCaller(c)) {
                                if (sBlockLogs.getAndIncrement() < 10) {
                                    XposedBridge.log(HookEntry.TAG + ": Kept Tier 3 for blur in " + pkg + " <- " + c);
                                }
                                return;
                            }
                        }
                        param.setResult(1);
                        if (sGrantLogs.getAndIncrement() < 12) {
                            XposedBridge.log(HookEntry.TAG + ": Granted Tier 1 in " + pkg + " <- " + topCaller);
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

    private static String[] findRealCallersAfterFtBuild() {
        StackTraceElement[] trace = new Throwable().getStackTrace();
        int ftIdx = -1;
        for (int i = 0; i < trace.length; i++) {
            if ("android.os.FtBuild".equals(trace[i].getClassName())) {
                ftIdx = i;
                break;
            }
        }
        String[] result = new String[]{"unknown", null, null, null};
        int start = (ftIdx >= 0) ? (ftIdx + 1) : 4;
        int filled = 0;
        for (int i = start; i < trace.length && filled < result.length; i++) {
            String cn = trace[i].getClassName();
            if (cn.contains("XC_MethodHook") || cn.contains("LSPHooker") || cn.contains("HookBridge")
                    || cn.startsWith("java.lang.reflect") || cn.startsWith("com.lyfofashu05")) {
                continue;
            }
            result[filled++] = cn + "." + trace[i].getMethodName();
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
