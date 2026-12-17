set -eu
adb shell settings put global enable_freeform_support 1
adb shell settings put global force_resizable_activities 1
adb reboot
adb wait-for-device
until adb shell getprop sys.boot_completed | tr -d '\r' | grep -qx 1; do sleep 2; done
adb shell input keyevent 82
adb shell wm size 768x1024
adb shell wm density 160
adb shell settings put system system_locales cs-CZ
adb install -g app/build/outputs/apk/release/app-release.apk
# Jednoduché spustitelné testovací aktivity zastupují externí aplikace.
buildtools="$ANDROID_HOME/build-tools/35.0.0"
mkdir -p "$RUNNER_TEMP/bar-fixture"
cd "$RUNNER_TEMP/bar-fixture"
for pkg in com.google.android.apps.youtube.music cz.seznam.mapy com.openai.chatgpt; do
  cat > AndroidManifest.xml <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$pkg"><uses-sdk android:minSdkVersion="29" android:targetSdkVersion="29"/>
<application android:hasCode="false" android:resizeableActivity="true" android:label="Fixture"><activity android:name="android.app.Activity" android:exported="true">
<intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
</activity></application></manifest>
XML
  "$buildtools/aapt2" link -I "$ANDROID_HOME/platforms/android-35/android.jar" --manifest AndroidManifest.xml -o fixture.apk
  "$buildtools/apksigner" sign --ks "$GITHUB_WORKSPACE/keystore/dash407.jks" --ks-pass pass:dash407 fixture.apk
  adb install -r fixture.apk
done
cd "$GITHUB_WORKSPACE"
python3 .github/bar-test/check.py
