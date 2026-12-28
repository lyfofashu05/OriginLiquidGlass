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
        if ("com.android.launcher3".equals(pkg)
                || "com.bbk.launcher2".equals(pkg)
                || "com.vivo.globalanimation".equals(pkg)) {
            XposedBridge.log(TAG + ": [v1.0.2-safe] Installing Safe Flagship Animations in " + pkg);
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
        } else if ("com.android.systemui".equals(pkg)) {
            XposedBridge.log(TAG + ": [v1.0.2-safe] Installing Safe Flagship Animations in SystemUI");
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
            watchSystemUIPluginClassLoader();
        } else if ("com.vivo.systemuiplugin".equals(pkg)) {
            FlagshipAnimOnlyHook.installPluginOnly(lpparam.classLoader, pkg);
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
                        XposedBridge.log(TAG + ": [v1.0.2-safe] Captured SystemUIPlugin ClassLoader (plugin-only)");
                        FlagshipAnimOnlyHook.installPluginOnly(pluginCl, "com.vivo.systemuiplugin(dyn)");
                        LockscreenGlassClockHook.install(pluginCl);
                    }
                }
            });
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": watchSystemUIPluginClassLoader err: " + t);
        }
    }
}
