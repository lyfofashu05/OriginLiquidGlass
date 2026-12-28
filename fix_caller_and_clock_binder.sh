#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

cd "$HOME/OriginLiquidGlass"
PKG_PATH="app/src/main/java/com/lyfofashu05/originliquidglass"

# 1. FlagshipAnimOnlyHook.java - Read real caller frames AFTER android.os.FtBuild (immune to LSPosed obfuscation)
cat << 'JAVA' > "$PKG_PATH/FlagshipAnimOnlyHook.java"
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
JAVA

# 2. LockscreenGlassClockHook.java - Hook TimeView + TimeViewBinder + TimeContainerViewBinder
cat << 'JAVA' > "$PKG_PATH/LockscreenGlassClockHook.java"
package com.lyfofashu05.originliquidglass;

import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class LockscreenGlassClockHook {
    private static final int TAG_LAST_HEIGHT = 0x7F0A1701;
    private static final AtomicInteger sTreeDumpCount = new AtomicInteger(0);
    private static final AtomicInteger sStyledCount = new AtomicInteger(0);

    private static final int[] GLASS_COLORS = new int[]{
            0xF8FFFFFF, // Bright specular top rim
            0x8CE6F3FF, // Upper frosted glass
            0x52CBE3FF, // Translucent body
            0xE0FFFFFF  // Crisp lower rim
    };
    private static final float[] GLASS_POSITIONS = new float[]{0.0f, 0.28f, 0.72f, 1.0f};

    public static void install(ClassLoader cl) {
        hookTimeView(cl);
        hookBinders(cl);
        hookTimeColorHelper(cl);
    }

    private static void hookTimeView(ClassLoader cl) {
        Class<?> timeViewCls = XposedHelpers.findClassIfExists(
                "com.vivo.systemuiplugin.keyguard.time.TimeView", cl);
        if (timeViewCls == null) {
            XposedBridge.log(HookEntry.TAG + ": TimeView not found");
            return;
        }

        XC_MethodHook hook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View) {
                    inspectAndApply((View) param.thisObject, "TimeView." + param.method.getName());
                } else if (param.thisObject != null && sTreeDumpCount.getAndIncrement() < 3) {
                    XposedBridge.log(HookEntry.TAG + ": TimeView is NOT a View: " + param.thisObject.getClass().getName());
                }
            }
        };

        try { XposedBridge.hookAllConstructors(timeViewCls, hook); } catch (Throwable ignored) {}
        for (String m : new String[]{"updateTimeColor", "setTimeViewColorDirectly", "updateTimeFontTypeface", "onLayout", "onAttachedToWindow", "onDraw"}) {
            try { XposedBridge.hookAllMethods(timeViewCls, m, hook); } catch (Throwable ignored) {}
        }
        XposedBridge.log(HookEntry.TAG + ": TimeView hooks installed (super=" + timeViewCls.getSuperclass().getSimpleName() + ")");
    }

    private static void hookBinders(ClassLoader cl) {
        String[] binderClasses = new String[]{
                "com.vivo.systemuiplugin.keyguard.time.TimeViewBinder",
                "com.vivo.systemuiplugin.keyguard.time.TimeContainerViewBinder"
        };
        XC_MethodHook binderHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.args == null) return;
                for (Object arg : param.args) {
                    if (arg instanceof View) {
                        inspectAndApply((View) arg, param.method.getDeclaringClass().getSimpleName() + "." + param.method.getName());
                    }
                }
            }
        };
        for (String cn : binderClasses) {
            Class<?> c = XposedHelpers.findClassIfExists(cn, cl);
            if (c == null) continue;
            for (String m : new String[]{"bind", "bindTime", "bindTimeTick"}) {
                try { XposedBridge.hookAllMethods(c, m, binderHook); } catch (Throwable ignored) {}
            }
            XposedBridge.log(HookEntry.TAG + ": Hooked binder " + c.getSimpleName());
        }
    }

    private static void hookTimeColorHelper(ClassLoader cl) {
        Class<?> helperCls = XposedHelpers.findClassIfExists(
                "com.vivo.systemuiplugin.keyguard.time.TimeColorHelper", cl);
        if (helperCls == null) return;

        XC_MethodHook alphaTuner = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object res = param.getResult();
                if (res instanceof Float) {
                    param.setResult(0.80f);
                } else if (res instanceof Integer) {
                    int val = (Integer) res;
                    if (val > 0 && val <= 255) param.setResult(204);
                }
            }
        };

        try {
            XposedBridge.hookAllMethods(helperCls, "getBlurGlassAlpha", alphaTuner);
            XposedBridge.hookAllMethods(helperCls, "getReverseGlassAlpha", alphaTuner);
        } catch (Throwable ignored) {}
    }

    private static void inspectAndApply(View root, String source) {
        if (root == null) return;
        if (sTreeDumpCount.getAndIncrement() < 4) {
            StringBuilder sb = new StringBuilder("Tree(").append(source).append("): ");
            dumpTree(root, sb, 0);
            XposedBridge.log(HookEntry.TAG + ": " + sb);
        }
        applyGlassRecursive(root);
    }

    private static void dumpTree(View v, StringBuilder sb, int depth) {
        if (v == null || depth > 4) return;
        sb.append("[").append(depth).append(":").append(v.getClass().getSimpleName());
        if (v instanceof TextView) {
            sb.append("(TV:'").append(((TextView) v).getText()).append("')");
        }
        sb.append("] ");
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                dumpTree(vg.getChildAt(i), sb, depth + 1);
            }
        }
    }

    private static void applyGlassRecursive(View root) {
        if (root == null) return;
        if (root instanceof TextView) {
            styleTextViewAsLiquidGlass((TextView) root);
        } else if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                applyGlassRecursive(vg.getChildAt(i));
            }
        }
    }

    private static void styleTextViewAsLiquidGlass(TextView tv) {
        int h = tv.getHeight();
        if (h <= 0) {
            h = Math.round(tv.getTextSize() * 1.15f);
        }
        if (h <= 0) return;

        Object prev = tv.getTag(TAG_LAST_HEIGHT);
        TextPaint paint = tv.getPaint();
        if (!(prev instanceof Integer) || (Integer) prev != h || paint.getShader() == null) {
            LinearGradient shader = new LinearGradient(
                    0f, 0f, 0f, (float) h,
                    GLASS_COLORS, GLASS_POSITIONS, Shader.TileMode.CLAMP
            );
            paint.setShader(shader);
            tv.setTag(TAG_LAST_HEIGHT, h);
            if (sStyledCount.getAndIncrement() < 6) {
                XposedBridge.log(HookEntry.TAG + ": Applied Liquid Glass shader to " + tv.getClass().getSimpleName() + " text='" + tv.getText() + "' h=" + h);
            }
        }
        tv.setShadowLayer(9f, 0f, 3f, 0x52000000);
        tv.invalidate();
    }
}
JAVA

git add .
git commit -m "fix: read real callers after FtBuild & hook TimeViewBinder/TimeContainerViewBinder for lockscreen clock"
git push origin main

./deploy.sh

su -c 'killall com.android.systemui; am force-stop com.bbk.launcher2 2>/dev/null; am force-stop com.android.launcher3 2>/dev/null'
