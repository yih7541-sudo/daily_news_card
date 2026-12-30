#!/bin/bash
# 사용법: ANDROID_JAR=android.jar SIGNER=uber-apk-signer-1.3.0.jar ./build.sh
# 필요: JDK, aapt2, dalvik-exchange(dx), zipalign  (우분투: apt install aapt dalvik-exchange zipalign)
# 업데이트 설치가 되려면 매번 같은 uber-apk-signer 1.3.0 내장 키로 서명하고 versionCode를 올린다.
set -e
cd "$(dirname "$0")"
B=$(mktemp -d)
mkdir -p "$B/assets" "$B/gen" "$B/cls"
cp ../index.html "$B/assets/"
aapt2 compile --dir res -o "$B/res.zip"
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml -A "$B/assets" --java "$B/gen" -o "$B/a.apk" "$B/res.zip"
javac -Xlint:-options -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -encoding UTF-8 -d "$B/cls" $(find src "$B/gen" -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output="$B/classes.dex" "$B/cls"
(cd "$B" && zip -q a.apk classes.dex)
java -jar "$SIGNER" -a "$B/a.apk" -o "$B/out" --allowResign
cp "$B"/out/*.apk ../daily-news.apk
