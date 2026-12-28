package com.lyfofashu05.originliquidglass;

import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class LockscreenGlassClockHook {
    private static final int TAG_LAST_HEIGHT = 0x7F0A1701;

    // A17 Liquid Glass vertical refraction gradient: bright specular top -> translucent body -> crisp bottom edge
    private static final int[] GLASS_COLORS = new int[]{
            0xF0FFFFFF, // Top specular highlight
            0x8CE8F4FF, // Translucent upper glass
            0x5AD0E6FF, // Frosted mid-body
            0xD6FFFFFF  // Bottom specular rim
    };
    private static final float[] GLASS_POSITIONS = new float[]{0.0f, 0.32f, 0.72f, 1.0f};

    public static void install(ClassLoader cl) {
        hookTimeView(cl);
        hookTimeColorHelper(cl);
    }

    private static void hookTimeView(ClassLoader cl) {
        Class<?> timeViewCls = XposedHelpers.findClassIfExists(
                "com.vivo.systemuiplugin.keyguard.time.TimeView", cl);
        if (timeViewCls == null) {
            XposedBridge.log(HookEntry.TAG + ": TimeView not found");
            return;
        }

        XC_MethodHook applyGlassHook = new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof View) {
                    applyGlassRecursive((View) param.thisObject);
                }
            }
        };

        for (String method : new String[]{"updateTimeColor", "setTimeViewColorDirectly", "onLayout", "onFinishInflate"}) {
            try {
                XposedBridge.hookAllMethods(timeViewCls, method, applyGlassHook);
            } catch (Throwable ignored) {}
        }
        XposedBridge.log(HookEntry.TAG + ": Lockscreen TimeView Liquid Glass hooks installed");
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
                    param.setResult(0.82f);
                } else if (res instanceof Integer) {
                    int val = (Integer) res;
                    if (val > 0 && val <= 255) param.setResult(210);
                }
            }
        };

        try {
            XposedBridge.hookAllMethods(helperCls, "getBlurGlassAlpha", alphaTuner);
            XposedBridge.hookAllMethods(helperCls, "getReverseGlassAlpha", alphaTuner);
        } catch (Throwable ignored) {}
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
        // Subtle depth shadow for legibility on bright wallpapers (zero blur overhead)
        tv.setShadowLayer(8f, 0f, 3f, 0x48000000);
        tv.invalidate();
    }
}
