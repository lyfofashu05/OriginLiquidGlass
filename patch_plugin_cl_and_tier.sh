#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

cd "$HOME/OriginLiquidGlass"
PKG_PATH="app/src/main/java/com/lyfofashu05/originliquidglass"

# 1. HookEntry.java - Catch SystemUIPlugin's dynamic ClassLoader inside com.android.systemui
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
        if ("com.vivo.systemuiplugin".equals(pkg)) {
            XposedBridge.log(TAG + ": Direct hook com.vivo.systemuiplugin");
            LockscreenGlassClockHook.install(lpparam.classLoader);
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
        } else if ("com.android.systemui".equals(pkg)) {
            XposedBridge.log(TAG + ": Hooking com.android.systemui (+ dynamic SystemUIPlugin watcher)");
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
            watchSystemUIPluginClassLoader();
        } else if ("com.bbk.launcher2".equals(pkg) || "com.android.launcher3".equals(pkg)) {
            XposedBridge.log(TAG + ": Hooking " + pkg + " (Flagship Anim Only)");
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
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

# 2. LockscreenGlassClockHook.java - Apply glass gradient + log actual TimeView child hierarchy once
cat << 'JAVA' > "$PKG_PATH/LockscreenGlassClockHook.java"
package com.lyfofashu05.originliquidglass;

import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.concurrent.atomic.AtomicBoolean;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class LockscreenGlassClockHook {
    private static final int TAG_LAST_HEIGHT = 0x7F0A1701;
    private static final AtomicBoolean sDumpedHierarchy = new AtomicBoolean(false);

    private static final int[] GLASS_COLORS = new int[]{
            0xF5FFFFFF,
            0x8CE8F4FF,
            0x55CFE6FF,
            0xDCFFFFFF
    };
    private static final float[] GLASS_POSITIONS = new float[]{0.0f, 0.30f, 0.70f, 1.0f};

    public static void install(ClassLoader cl) {
        hookTimeView(cl);
        hookTimeColorHelper(cl);
    }

    private static void hookTimeView(ClassLoader cl) {
        Class<?> timeViewCls = XposedHelpers.findClassIfExists(
                "com.vivo.systemuiplugin.keyguard.time.TimeView", cl);
        if (timeViewCls == null) {
            XposedBridge.log(HookEntry.TAG + ": TimeView not found in this ClassLoader");
            return;
        }

        XC_MethodHook applyGlassHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View) {
                    View root = (View) param.thisObject;
                    if (sDumpedHierarchy.compareAndSet(false, true)) {
                        StringBuilder sb = new StringBuilder("TimeView tree: ");
                        dumpTree(root, sb, 0);
                        XposedBridge.log(HookEntry.TAG + ": " + sb);
                    }
                    applyGlassRecursive(root);
                }
            }
        };

        for (String method : new String[]{"updateTimeColor", "setTimeViewColorDirectly", "onLayout", "onFinishInflate", "onAttachedToWindow"}) {
            try {
                XposedBridge.hookAllMethods(timeViewCls, method, applyGlassHook);
            } catch (Throwable ignored) {}
        }
        XposedBridge.log(HookEntry.TAG + ": Lockscreen TimeView Liquid Glass hooks installed!");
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
        }
        tv.setShadowLayer(9f, 0f, 3f, 0x52000000);
        tv.invalidate();
    }
}
JAVA

# 3. FlagshipAnimOnlyHook.java - Denylist ONLY blur callers, grant Tier 1 to all anim/config callers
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
JAVA

git add .
git commit -m "fix: capture dynamic SystemUIPlugin ClassLoader in SystemUI & use blur-only denylist for Tier 1 anims"
git push origin main

./deploy.sh

su -c 'killall com.android.systemui; am force-stop com.bbk.launcher2 2>/dev/null; am force-stop com.android.launcher3 2>/dev/null'
