package com.lyfofashu05.originliquidglass;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class HookEntry implements IXposedHookLoadPackage {
    public static final String TAG = "OriginLiquidGlass";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        String pkg = lpparam.packageName;
        if ("com.vivo.systemuiplugin".equals(pkg)) {
            XposedBridge.log(TAG + ": Hooking SystemUIPlugin (Clock + Anim)");
            LockscreenGlassClockHook.install(lpparam.classLoader);
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
        } else if ("com.android.systemui".equals(pkg)
                || "com.bbk.launcher2".equals(pkg)
                || "com.android.launcher3".equals(pkg)) {
            XposedBridge.log(TAG + ": Hooking " + pkg + " (Flagship Anim Only)");
            FlagshipAnimOnlyHook.install(lpparam.classLoader, pkg);
        }
    }
}
