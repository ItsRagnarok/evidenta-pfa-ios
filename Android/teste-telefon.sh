#!/bin/bash
# Rulează testele pe telefonul sau emulatorul conectat și aduce capturile în telefon/.
A=ro.evidentapfa.app
adb install -r app/build/outputs/apk/debug/app-debug.apk && adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 1
adb shell am instrument -w $A.test/androidx.test.runner.AndroidJUnitRunner | tee rezultat.txt
mkdir -p telefon && adb pull /sdcard/Android/data/$A/files telefon/ || true
grep -q '^OK (' rezultat.txt || exit 1
# Varianta de lansare, comprimată, folosită ca de un om.
adb uninstall $A; adb install app/build/outputs/apk/release/app-release.apk || exit 1
python3 proba-lansare.py
