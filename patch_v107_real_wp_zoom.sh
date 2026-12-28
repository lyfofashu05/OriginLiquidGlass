#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

cd "$HOME/OriginLiquidGlass"
PKG_PATH="app/src/main/java/com/lyfofashu05/originliquidglass"

sed -i 's/versionCode [0-9]\+/versionCode 7/' app/build.gradle
sed -i "s/versionName '[^']*'/versionName '1.0.7-wp-zoom'/" app/build.gradle

cat << 'JAVA' > "$PKG_PATH/SystemServerWallpaperHook.java"
package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class SystemServerWallpaperHook {
    private static final AtomicInteger sZoomLogs = new AtomicInteger(0);
    private static final AtomicInteger sScaleLogs = new AtomicInteger(0);
    private static final float MIN_ZOOM_OUT = 0.16f;

    public static void install(ClassLoader cl) {
        try {
            Class<?> wc = XposedHelpers.findClassIfExists(
                    "com.android.server.wm.WallpaperController", cl);
            if (wc == null) {
                XposedBridge.log(HookEntry.TAG + ": [1.0.7] WallpaperController null");
                return;
            }
            for (Method m : wc.getDeclaredMethods()) {
                String name = m.getName();
                Class<?>[] pt = m.getParameterTypes();

                if ("setShouldZoomOutWallpaper".equals(name) && pt.length == 2 && pt[1] == boolean.class) {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            param.args[1] = Boolean.TRUE;
                        }
                    });
                } else if ("setWallpaperZoomOut".equals(name) && pt.length == 2 && pt[1] == float.class) {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            Object a = param.args[1];
                            if (!(a instanceof Float)) return;
                            float z = (Float) a;
                            if (z > 0.0005f && z < MIN_ZOOM_OUT) {
                                param.args[1] = MIN_ZOOM_OUT;
                                if (sZoomLogs.getAndIncrement() < 15) {
                                    XposedBridge.log(HookEntry.TAG + ": [1.0.7] WC.zoomOut " + z + " -> " + MIN_ZOOM_OUT);
                                }
                            }
                        }
                    });
                } else if ("zoomOutToScale".equals(name) && pt.length == 1 && pt[0] == float.class
                        && (m.getReturnType() == float.class || m.getReturnType() == Float.class)) {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Object r = param.getResult();
                            if (!(r instanceof Float)) return;
                            float s = (Float) r;
                            if (s > 1.0f && s < 1.18f) {
                                float boosted = Math.min(1.0f + ((s - 1.0f) * 2.0f), 1.22f);
                                param.setResult(boosted);
                                if (sScaleLogs.getAndIncrement() < 10) {
                                    XposedBridge.log(HookEntry.TAG + ": [1.0.7] zoomOutToScale " + s + " -> " + boosted);
                                }
                            }
                        }
                    });
                }
            }
            XposedBridge.log(HookEntry.TAG + ": [1.0.7] WallpaperController hooks installed");
        } catch (Throwable t) {
            XposedBridge.log(HookEntry.TAG + ": [1.0.7] WC hook err: " + t);
        }
    }
}
JAVA

# Keep Launcher hooks clean (no fake startScale boost)
cat << 'JAVA' > "$PKG_PATH/WallpaperZoomHook.java"
package com.lyfofashu05.originliquidglass;

import java.lang.reflect.Method;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class WallpaperZoomHook {
    public static void install(ClassLoader cl, final String pkg) {
        Class<?> helper = XposedHelpers.findClassIfExists(
                "com.android.quickstep.VivoLauncherOrWallpaperScaleHelper", cl);
        if (helper == null) return;
        for (Method m : helper.getDeclaredMethods()) {
            if ("cancelRecentWallpaperScaleAnim".equals(m.getName())
                    && (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class)) {
                try {
                    XposedBridge.hookMethod(m, XC_MethodReplacement.returnConstant(false));
                } catch (Throwable ignored) {}
            }
        }
    }
}
JAVA

git add .
git commit -m "feat: isolated system_server WallpaperController zoom hook (v1.0.7-wp-zoom)"
git push origin main

if [ -x "./deploy.sh" ]; then
  ./deploy.sh
fi
