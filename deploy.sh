#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

cd "$(dirname "$0")"
HEAD_SHA=$(git rev-parse HEAD)
REPO_SLUG=$(git remote get-url origin | sed -E 's#.*github\.com[:/]([^/]+/[^/.]+)(\.git)?$#\1#')

echo "Waiting for workflow run for exact commit $HEAD_SHA..."
RUN_ID=""
for i in $(seq 1 30); do
    RUN_ID=$(gh run list -R "$REPO_SLUG" --commit "$HEAD_SHA" --limit 1 --json databaseId --jq '.[0].databaseId // empty')
    [ -n "$RUN_ID" ] && break
    sleep 3
done

if [ -z "$RUN_ID" ]; then
    echo "ERROR: Workflow run not found for commit $HEAD_SHA"
    exit 1
fi

echo "Watching Run ID: $RUN_ID"
gh run watch -R "$REPO_SLUG" "$RUN_ID" --exit-status

DL_DIR="$HOME/origin_liquid_glass_dl"
rm -rf "$DL_DIR" && mkdir -p "$DL_DIR"
gh run download -R "$REPO_SLUG" "$RUN_ID" -D "$DL_DIR"
APK=$(find "$DL_DIR" -name "*.apk" | head -n 1)

echo "Installing fresh APK (SHA-256: $(sha256sum "$APK" | awk '{print $1}'))..."
su -c "
cp -f '$APK' /data/local/tmp/OriginLiquidGlass.apk
pm install -r /data/local/tmp/OriginLiquidGlass.apk
rm -f /data/local/tmp/OriginLiquidGlass.apk
"
echo "Installed! Enable OriginLiquidGlass in LSPosed (check SystemUIPlugin, SystemUI, Launcher), then restart SystemUI/Launcher."
