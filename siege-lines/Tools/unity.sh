#!/usr/bin/env bash
# Runs the newest Unity 6 editor installed by Unity Hub in batch mode against this project.
# Usage:
#   Tools/unity.sh test      # compile + run edit-mode tests  -> Logs/tests.xml
#   Tools/unity.sh playtest  # run play-mode tests (boots the real game, renders a frame) -> Logs/playtests.xml
#   Tools/unity.sh bake      # pre-build the 100 campaign levels into Resources (also done by every build)
#   Tools/unity.sh setup     # create scene, apply player settings
#   Tools/unity.sh apk       # build Builds/Android/SiegeLines-<ver>.apk
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
EDITOR_DIR="${UNITY_EDITOR:-$(ls -d /Applications/Unity/Hub/Editor/6000.* 2>/dev/null | sort -V | tail -1)}"
UNITY="$EDITOR_DIR/Unity.app/Contents/MacOS/Unity"
[ -x "$UNITY" ] || { echo "Unity 6 editor not found. Install it with Unity Hub (with Android Build Support)."; exit 2; }
mkdir -p "$ROOT/Logs"
case "${1:-test}" in
  setup) "$UNITY" -batchmode -quit -nographics -projectPath "$ROOT" -executeMethod SiegeLines.EditorTools.BuildScript.SetupOnly -logFile "$ROOT/Logs/setup.log" ;;
  test)  "$UNITY" -batchmode -nographics -projectPath "$ROOT" -runTests -testPlatform EditMode -testResults "$ROOT/Logs/tests.xml" -logFile "$ROOT/Logs/tests.log" ;;
  bake)  "$UNITY" -batchmode -quit -nographics -projectPath "$ROOT" -executeMethod SiegeLines.EditorTools.LevelBaker.Bake -logFile "$ROOT/Logs/bake.log" ;;
  playtest) "$UNITY" -batchmode -projectPath "$ROOT" -runTests -testPlatform PlayMode -testResults "$ROOT/Logs/playtests.xml" -logFile "$ROOT/Logs/playtests.log" ;;
  apk)   "$UNITY" -batchmode -quit -projectPath "$ROOT" -buildTarget Android -executeMethod SiegeLines.EditorTools.BuildScript.BuildAndroidApk -logFile "$ROOT/Logs/build.log" ;;
  *) echo "unknown command: $1"; exit 1 ;;
esac
