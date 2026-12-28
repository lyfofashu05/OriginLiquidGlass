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
