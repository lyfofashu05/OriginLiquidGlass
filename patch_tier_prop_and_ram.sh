#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

cd "$HOME/OriginLiquidGlass"
TARGET="app/src/main/java/com/lyfofashu05/originliquidglass/FlagshipAnimOnlyHook.java"

python3 - "$TARGET" << 'PYEOF'
import sys
path = sys.argv[1]
src = open(path, "r", encoding="utf-8").read()

# 1. Add ro.system.vivo.tierlevel override inside getInt and get (with blur denylist)
old_getint = '''                    Boolean override = PROP_BOOL_OVERRIDES.get(key);
                    if (override != null) {
                        param.setResult(override ? 1 : 0);
                    }'''
new_getint = '''                    if ("ro.system.vivo.tierlevel".equals(key)) {
                        for (String c : findRealCallers()) {
                            if (c != null && isBlurCaller(c)) return;
                        }
                        param.setResult(1);
                        return;
                    }
                    Boolean override = PROP_BOOL_OVERRIDES.get(key);
                    if (override != null) {
                        param.setResult(override ? 1 : 0);
                    }'''

old_getstr = '''                    Boolean override = PROP_BOOL_OVERRIDES.get(key);
                    if (override != null) {
                        param.setResult(override ? "true" : "false");
                    }'''
new_getstr = '''                    if ("ro.system.vivo.tierlevel".equals(key)) {
                        for (String c : findRealCallers()) {
                            if (c != null && isBlurCaller(c)) return;
                        }
                        param.setResult("1");
                        return;
                    }
                    Boolean override = PROP_BOOL_OVERRIDES.get(key);
                    if (override != null) {
                        param.setResult(override ? "true" : "false");
                    }'''

assert old_getint in src and old_getstr in src, "Pattern mismatch in FlagshipAnimOnlyHook.java"
src = src.replace(old_getint, new_getint, 1).replace(old_getstr, new_getstr, 1)

# 2. Force ActivityManager.isLowRamDevice() -> false
old_install = '        hookSpringKit(cl, pkg);'
new_install = '''        hookSpringKit(cl, pkg);
        Class<?> amCls = XposedHelpers.findClassIfExists("android.app.ActivityManager", cl);
        if (amCls != null) {
            try {
                XposedBridge.hookAllMethods(amCls, "isLowRamDevice",
                        XC_MethodReplacement.returnConstant(false));
            } catch (Throwable ignored) {}
        }'''

assert old_install in src, "Install pattern mismatch"
src = src.replace(old_install, new_install, 1)

open(path, "w", encoding="utf-8").write(src)
print("Patched FlagshipAnimOnlyHook.java successfully")
PYEOF

git add .
git commit -m "fix: spoof ro.system.vivo.tierlevel prop (blur-safe) & disable isLowRamDevice"
git push origin main

./deploy.sh

su -c 'killall com.android.systemui 2>/dev/null; am force-stop com.android.launcher3 2>/dev/null'
