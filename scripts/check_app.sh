#!/bin/bash
# 가상 폰에 앱을 깔고, 화면이 뜨는지와 버튼이 눌리는지 확인한다. 화면 사진은 check/에 남긴다
set -euo pipefail

APK=$1
APP=io.github.phylloxera0921.gongikjob.test
IMAGE="system-images;android-36;google_apis;x86_64"
SDK=${ANDROID_HOME:?}
export PATH="$SDK/cmdline-tools/latest/bin:$SDK/emulator:$SDK/platform-tools:$PATH"
# 가상 폰을 만드는 프로그램과 켜는 프로그램이 같은 폴더를 보게 한다
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p check "$ANDROID_AVD_HOME"

sudo chmod 666 /dev/kvm
sdkmanager --install emulator platform-tools "$IMAGE" < <(yes 2>/dev/null) > check/sdk.txt || { tail -5 check/sdk.txt; exit 1; }
echo no | avdmanager create avd --force -n phone -k "$IMAGE" -d pixel_6 > /dev/null
sed -i '/^disk.dataPartition.size/d' "$ANDROID_AVD_HOME/phone.avd/config.ini"
echo "disk.dataPartition.size=2G" >> "$ANDROID_AVD_HOME/phone.avd/config.ini" # 컴퓨터의 남은 공간이 적어도 켜지게
emulator -accel-check || true
emulator -avd phone -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect > check/emulator.txt 2>&1 &
EMULATOR=$!

# 끝날 때 기록을 남기고 가상 폰을 끈다. 실패했으면 가상 폰이 남긴 말도 보여준다
finish() {
  local code=$?
  if [ "$code" != 0 ]; then
    echo "--- 가상 폰 기록"
    tail -40 check/emulator.txt
  fi
  timeout 20 adb logcat -d > check/log.txt 2>/dev/null || true
  kill "$EMULATOR" 2>/dev/null || true
}
trap finish EXIT

SECONDS=0
until [ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
  if ! kill -0 "$EMULATOR" 2>/dev/null; then
    echo "::error::가상 폰이 켜지다가 꺼졌어요."
    exit 1
  fi
  if [ "$SECONDS" -gt 300 ]; then
    echo "::error::가상 폰이 5분 안에 켜지지 않았어요."
    exit 1
  fi
  sleep 3
done
echo "가상 폰이 ${SECONDS}초 만에 켜졌어요."
adb shell input keyevent 82
adb install -r "$APK"

# 화면에 있는 글자와 위치를 읽는다
read_screen() {
  adb shell uiautomator dump /sdcard/screen.xml > /dev/null 2>&1 && adb pull /sdcard/screen.xml check/screen.xml > /dev/null 2>&1
}

wait_for() {
  for _ in $(seq 30); do
    if read_screen && grep -q "\"$1\"" check/screen.xml; then
      echo "확인: $1"
      return
    fi
    sleep 2
  done
  echo "::error::화면에 '$1'이 나오지 않았어요."
  grep -oE '(text|content-desc)="[^"]+"' check/screen.xml | head -40 || true
  adb exec-out screencap -p > check/failed.png
  exit 1
}

tap() {
  local spot
  spot=$(python3 - "$1" <<'PY'
import re, sys
import xml.etree.ElementTree as tree
for node in tree.parse("check/screen.xml").iter("node"):
    if sys.argv[1] in (node.get("text"), node.get("content-desc")):
        left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
        if right > left and bottom > top:
            print((left + right) // 2, (top + bottom) // 2)
            break
PY
)
  [ -n "$spot" ] || { echo "::error::'$1'을 누를 수 없어요."; exit 1; }
  adb shell input tap $spot
}

adb shell am start -W -n "$APP/io.github.phylloxera0921.gongikjob.MainActivity"
wait_for "공고 보기"
adb exec-out screencap -p > check/central.png

tap "지방"
wait_for "경남·울산·부산"
adb exec-out screencap -p > check/local.png

tap "중앙"
sleep 2
wait_for "공고 보기"
tap "공고 보기"
sleep 5
adb exec-out screencap -p > check/link.png
front=$(adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity')
echo "링크를 누른 뒤 맨 앞 화면: $front"
if [[ "$front" == *"$APP"* ]]; then
  echo "::error::공고 링크가 브라우저로 열리지 않았어요."
  exit 1
fi

if adb logcat -d -b crash | grep -q "$APP"; then
  echo "::error::앱이 멈춘 기록이 있어요."
  exit 1
fi
echo "가상 폰 확인을 모두 통과했어요."
