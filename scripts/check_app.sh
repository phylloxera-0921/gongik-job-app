#!/bin/bash
# 가상 폰에 앱을 깔고, 화면이 뜨는지와 버튼이 눌리는지 확인한다. 화면 사진은 check/에 남긴다
set -euo pipefail

APK=$1
APP=${2:-kr.gongikjob.app.test} # 스토어용 앱은 kr.gongikjob.app
STORE=""
[ "$APP" = kr.gongikjob.app ] && STORE=yes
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
  echo "--- 화면이 남긴 말"
  adb logcat -d | grep -iE 'chromium.*CONSOLE' | tail -15 || true
  adb exec-out screencap -p > check/failed.png
  exit 1
}

# 화면이 바뀌는 중이면 버튼의 위치가 아직 없을 수 있어서, 화면을 다시 읽으며 몇 번 찾는다
tap() {
  local spot
  for _ in $(seq 10); do
    spot=""
    if read_screen; then
      spot=$(python3 - "$1" <<'PY'
import re, sys
import xml.etree.ElementTree as tree
for node in tree.parse("check/screen.xml").iter("node"):
    if sys.argv[1] in (node.get("text"), node.get("content-desc")):
        left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
        if right > left and bottom > top:
            print((left + right) // 2, (top + bottom) // 2)
            break
PY
)
    fi
    if [ -n "$spot" ]; then
      adb shell input tap $spot
      return
    fi
    sleep 2
  done
  echo "::error::'$1'을 누를 수 없어요."
  grep -oE '(text|content-desc)="[^"]+"[^>]*bounds="[^"]+"' check/screen.xml | sed -E 's/" .*bounds=/" bounds=/' | tail -30 || true
  adb exec-out screencap -p > check/failed.png
  exit 1
}

start_app() {
  adb shell am force-stop "$APP"
  adb shell am start -W -n "$APP/kr.gongikjob.app.MainActivity"
}

photo() {
  adb exec-out screencap -p > "check/$1.png"
}

in_front() {
  # 끝까지 읽은 다음 찾는다. 중간에 끊으면 pipefail 때문에 실패로 보인다
  local state
  state=$(adb shell dumpsys activity activities)
  state=$(grep -E 'topResumedActivity|mResumedActivity' <<< "$state" || true)
  [[ "$state" == *"$APP"* ]]
}

back() {
  adb shell input keyevent KEYCODE_BACK
  sleep 1
}

online() {
  local state
  state=$(adb shell dumpsys connectivity)
  [[ "$state" == *VALIDATED* ]]
}

for _ in $(seq 30); do
  online && break
  sleep 2
done
online && echo "가상 폰이 인터넷에 연결됐어요." || echo "::warning::가상 폰의 인터넷 연결을 확인하지 못했어요."

echo "== 공고가 나오는지"
start_app
wait_for "공고문 보기"
photo 1-central

echo "== 지방"
tap "지방"
wait_for "경남·울산·부산"
wait_for "공고 보기"
photo 2-local

if [ -n "$STORE" ]; then
echo "== 광고가 없는지"
tap "중앙"
wait_for "공고문 보기"
package=$(adb shell dumpsys package "$APP")
if grep -qiE 'gms.ads|mobile.sdk|permission.AD_ID' <<< "$package"; then
  echo "::error::스토어용 앱에 광고 도구가 들어 있어요."
  exit 1
fi
echo "광고 도구가 없어요."
else
echo "== 배너 광고"
tap "중앙"
wait_for "공고문 보기"
ads_say() { local said; said=$(adb logcat -d -s Ads:V); [[ "$said" == *"$1"* ]]; }
# 앱 화면이 시작하는 높이. 배너 안에도 웹 화면이 있을 수 있어서 가장 큰 것을 잰다
page_top() {
  read_screen && python3 - <<'PY'
import re
import xml.etree.ElementTree as tree
pages = []
for node in tree.parse("check/screen.xml").iter("node"):
    if node.get("class") == "android.webkit.WebView":
        left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
        pages.append(((right - left) * (bottom - top), top))
print(max(pages)[1])
PY
}
# 광고는 인터넷 사정으로 안 올 수도 있다. 그래도 자리는 있어야 한다
for _ in $(seq 20); do
  ads_say "배너를 받음" && break
  sleep 2
done
ads_say "배너를 받음" && echo "배너를 받았어요." || echo "::warning::배너를 받지 못했어요. 자리만 확인해요."
sleep 3
photo 2-ad
with_banner=$(page_top)
tap "설정"
wait_for "먼저 볼 화면"
sleep 1
photo 2-ad-settings
without_banner=$(page_top)
echo "앱 화면이 시작하는 높이: 공고 $with_banner, 설정 $without_banner"
if [ "$with_banner" -le "$((without_banner + 50))" ]; then
  echo "::error::배너 자리가 공고 화면에 없거나, 설정에서 사라지지 않아요."
  exit 1
fi
tap "채용 시기"
wait_for "다음 달"
sleep 1
photo 2-ad-season
for _ in 1 2; do adb shell input swipe 540 1700 540 900 600; done
sleep 2
photo 2-ad-season-down
season=$(page_top)
arrow=$(python3 - <<'PY'
import re
import xml.etree.ElementTree as tree
for node in tree.parse("check/screen.xml").iter("node"):
    if "다음 달" in (node.get("text"), node.get("content-desc")):
        print(re.findall(r"-?\d+", node.get("bounds"))[1])
        break
PY
)
echo "달력을 내린 뒤: 앱 화면 $season, 달 넘기는 버튼 ${arrow:-안 보임}"
# 배너가 비켜서 화면이 맨 위에서 시작하고, 달 넘기는 줄이 바로 거기에 붙어 있어야 한다
if [ "$season" != "$without_banner" ] || [ -z "$arrow" ] || [ "$arrow" -gt "$((season + 60))" ]; then
  echo "::error::달력에서 배너가 비키지 않거나, 달 넘기는 줄이 따라오지 않아요."
  exit 1
fi
tap "진행 중"
wait_for "공고문 보기"
[ "$(page_top)" = "$with_banner" ] || { echo "::error::공고 화면으로 돌아왔는데 배너 자리가 없어요."; exit 1; }
fi

echo "== 지난 공고와 채용 시기"
tap "채용 시기"
wait_for "다음 달"
photo 3-season
back
wait_for "공고문 보기"

echo "== 설정과 뒤로 버튼"
tap "설정"
wait_for "먼저 볼 화면"
photo 4-settings
tap "앱 정보"
wait_for "개인정보처리방침"
tap "공고 출처"
wait_for "안내"
back
wait_for "개인정보처리방침"
back
wait_for "먼저 볼 화면"
back
wait_for "공고문 보기"
in_front || { echo "::error::뒤로 버튼에 앱이 너무 일찍 닫혔어요."; exit 1; }
back
sleep 2
if in_front; then
  echo "::error::첫 화면에서 뒤로 버튼을 눌러도 앱이 닫히지 않아요."
  exit 1
fi

echo "== 다크 모드"
# 맨 위(시계 줄)와 화면 왼쪽 끝의 밝기를 잰다. 0은 검은색, 255는 흰색
brightness() {
  adb exec-out screencap > check/screen.raw
  python3 - <<'PY'
import struct
data = open("check/screen.raw", "rb").read()
width, height = struct.unpack("<II", data[:8])
start = len(data) - width * height * 4
for y in (4, height // 2):
    spot = start + (y * width + 4) * 4
    print(sum(data[spot:spot + 3]) // 3, end=" ")
PY
  rm check/screen.raw
}
expect() {
  local top middle
  read -r top middle <<< "$(brightness)"
  echo "$1: 맨 위 $top, 가운데 $middle"
  for value in "$top" "$middle"; do
    if { [ "$2" = dark ] && [ "$value" -gt 80 ]; } || { [ "$2" = light ] && [ "$value" -lt 180 ]; }; then
      echo "::error::$1 화면의 밝기가 맞지 않아요."
      photo failed
      exit 1
    fi
  done
}
start_app
wait_for "공고문 보기"
expect "폰이 밝을 때" light
adb shell cmd uimode night yes
sleep 3
wait_for "공고문 보기"
expect "폰이 다크 모드일 때" dark
photo 5-dark
tap "설정"
wait_for "먼저 볼 화면"
tap "끄기"
sleep 1
expect "앱에서 끄기" light
tap "켜기"
adb shell cmd uimode night no
sleep 3
wait_for "공고문 보기"
expect "앱에서 켜기" dark
tap "설정"
wait_for "먼저 볼 화면"
photo 6-dark-settings
tap "아이콘 색 (분홍·하늘)"
sleep 1
expect "아이콘 색, 어둡게" dark
photo 6-mix-dark
tap "자동"
sleep 1
expect "다시 자동" light
tap "진행 중"
wait_for "공고문 보기"
photo 6-mix
tap "설정"
wait_for "먼저 볼 화면"
tap "보라"

echo "== 새 공고 알림"
start_app
wait_for "공고문 보기" # 화면이 준비되기 전에 누르면 안 눌린다
tap "설정"
wait_for "먼저 볼 화면"
tap "새 공고 알림"
tap "Allow" # 휴대폰이 알림을 허용할지 묻는 창
wait_for "알림 받을 공고"
photo 6-alert-settings
if [ -n "$STORE" ]; then
# 스토어용 앱은 안의 기록을 볼 수 없어서, 몇 시간마다 확인하는 예약이 생겼는지만 본다
planned=""
for _ in $(seq 10); do
  planned=$(adb shell dumpsys jobscheduler "$APP" | grep -c "AlertJob" || true)
  [ "${planned:-0}" = 0 ] || break
  sleep 2
done
[ "${planned:-0}" != 0 ] || { echo "::error::새 공고를 확인하는 예약이 없어요."; exit 1; }
echo "새 공고를 확인하는 예약이 있어요."
sleep 6 # 화면에서 고른 것이 저장될 때까지
else
prefs=shared_prefs/alerts.xml
saved=""
for _ in $(seq 20); do
  saved=$(adb shell run-as "$APP" cat "$prefs" || true)
  [[ "$saved" == *known-central* && "$saved" == *known-local* ]] && break
  sleep 2
done
[[ "$saved" == *known-local* ]] || { echo "::error::지금 있는 공고를 적어 두지 않았어요."; exit 1; }
sleep 6 # 화면에서 고른 것이 저장될 때까지

# 적어 둔 공고 번호를 지워서 모두 새 공고인 것처럼 만들고, 확인을 시켜서 알림을 기다린다
# 지방에는 알릴 공고가 없는 날이 많아서, 지방은 계약직도 알리게 바꾼다. 그래도 없으면 지방 확인은 건너뛴다
# make_alert <번호를 지울 곳> <알림 제목> <사진 이름> [open: 예약된 확인 대신 앱을 연다]
make_alert() {
  adb shell input keyevent KEYCODE_HOME
  for _ in $(seq 6); do
    sleep 3
    adb shell am kill "$APP"
    sleep 1
    [ -n "$(adb shell pidof "$APP" || true)" ] || break
  done
  [ -z "$(adb shell pidof "$APP" || true)" ] || echo "::warning::앱이 아직 켜져 있어요."
  adb shell "run-as $APP sed -i -e '/$1/s/ids&quot;:\[[^]]*\]/ids\&quot;:[]/g' -e 's/night&quot;:true/night\&quot;:false/' -e 's/local&quot;:false}/local\&quot;:true}/' $prefs"
  if [ "${4:-}" = open ]; then
    adb shell am start -W -n "$APP/kr.gongikjob.app.MainActivity" > /dev/null
  else
    adb shell cmd jobscheduler run -f "$APP" 1000001
  fi
  shown=""
  for _ in $(seq 20); do
    # 전에 온 알림의 기록이 아니라, 지금 떠 있는 알림이어야 한다
    if ! adb shell cmd notification list | grep -F "|$APP|1|" > /dev/null; then
      sleep 2
      continue
    fi
    shown=$(adb shell dumpsys notification --noredact | grep -oE "\($2 [0-9]+개\)" | head -1 || true)
    [ -z "$shown" ] || break
    sleep 2
  done
  adb shell cmd statusbar expand-notifications
  sleep 3
  photo "$3"
  if [ -z "$shown" ]; then
    echo "::error::'$2' 알림이 오지 않았어요."
    adb shell run-as "$APP" cat "$prefs" | cut -c1-600
    adb logcat -d -s Alerts:V AndroidRuntime:E | tail -20
    exit 1
  fi
  echo "알림이 왔어요: $shown"
}

# 중앙과 지방이 다 있으면 "기계 새 공고", 중앙만 있으면 "중앙 기계 새 공고"
make_alert known- "(중앙 )?기계 새 공고" 6-alert
if [[ "$shown" == *중앙* ]]; then
echo "::warning::지금 지방에는 알릴 공고가 없어서 지방 알림은 확인하지 못했어요."
tap "${shown:1:-1}"
wait_for "공고문 보기"
else
tap "지방 보기"
wait_for "경남·울산·부산"
echo "'지방 보기'를 누르니 지방 공고가 열렸어요."

make_alert known-local "지방 기계 새 공고" 6-alert-local
read_screen || true
title=$(grep -oE '지방 기계 새 공고 [0-9]+개' check/screen.xml | head -1 || true)
[ -n "$title" ] || { echo "::error::알림 창에 지방 알림이 안 보여요."; exit 1; }
tap "$title"
wait_for "경남·울산·부산"
echo "알림을 누르니 지방 공고가 열렸어요."
fi

# 같은 공고를 또 알리지 않는지. 누른 알림은 사라졌으니 다시 생기면 안 된다
adb shell input keyevent KEYCODE_HOME
adb shell cmd jobscheduler run -f "$APP" 1000001
sleep 12
if adb shell cmd notification list | grep -qF "|$APP|1|"; then
  echo "::error::알림이 사라지지 않았거나, 이미 알린 공고를 또 알렸어요."
  exit 1
fi
echo "같은 공고는 다시 알리지 않았어요."

# 앱을 먼저 열어도 새 공고를 알려야 한다
make_alert known- "(중앙 )?기계 새 공고" 6-alert-open open
adb shell cmd statusbar collapse
sleep 1
in_front || { echo "::error::앱이 열리지 않았어요."; exit 1; }
echo "앱을 열었을 때도 알림이 왔어요."
fi

echo "== 인터넷이 끊겼을 때"
adb shell svc wifi disable
adb shell svc data disable
sleep 3
start_app
wait_for "다시 불러오기"
photo 7-offline
adb shell svc wifi enable
adb shell svc data enable
# 다시 연결되는 데 시간이 걸려서, 버튼이 보이면 다시 누른다
for _ in $(seq 10); do
  sleep 4
  read_screen || continue
  grep -q '"공고문 보기"' check/screen.xml && break
  grep -q '"다시 불러오기"' check/screen.xml && tap "다시 불러오기"
done
wait_for "공고문 보기"

echo "== 공고 링크"
tap "공고문 보기"
sleep 5
photo 8-link
if in_front; then
  echo "::error::공고 링크가 브라우저로 열리지 않았어요."
  exit 1
fi

crash=$(adb logcat -d -b crash)
if [[ "$crash" == *"$APP"* ]]; then
  echo "::error::앱이 멈춘 기록이 있어요."
  exit 1
fi
echo "가상 폰 확인을 모두 통과했어요."
