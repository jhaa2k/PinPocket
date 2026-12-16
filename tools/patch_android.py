#!/usr/bin/env python3
"""Patches the generated Android project: share intent, internet, minSdk."""
import pathlib, re

root = pathlib.Path(__file__).resolve().parent.parent / "android" / "app"
manifest = root / "src" / "main" / "AndroidManifest.xml"
m = manifest.read_text()

if "android.permission.INTERNET" not in m:
    m = m.replace("<application", '<uses-permission android:name="android.permission.INTERNET"/>\n    <application', 1)

m = m.replace('<application', '<application android:requestLegacyExternalStorage="true"', 1)
m = m.replace('android:label="pinsave"', 'android:label="PinPocket"', 1)
m = m.replace('<application', '<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" android:maxSdkVersion="29"/>\n    <application', 1)

m = re.sub(r'android:launchMode="[^"]*"', 'android:launchMode="singleTask"', m)

share = '''<intent-filter>
                <action android:name="android.intent.action.SEND"/>
                <category android:name="android.intent.category.DEFAULT"/>
                <data android:mimeType="text/plain"/>
            </intent-filter>
            '''
if "android.intent.action.SEND" not in m:
    # insert right before the first </activity>
    m = m.replace("</activity>", share + "</activity>", 1)

manifest.write_text(m)

for name in ("build.gradle.kts", "build.gradle"):
    g = root / name
    if g.exists():
        t = g.read_text()
        t = re.sub(r"minSdk\s*=\s*flutter\.minSdkVersion", "minSdk = 24", t)
        t = re.sub(r"minSdkVersion\s+flutter\.minSdkVersion", "minSdkVersion 24", t)
        t = re.sub(r"ndkVersion\s*=\s*flutter\.ndkVersion", 'ndkVersion = "27.0.12077973"', t)
        t = re.sub(r"ndkVersion\s+flutter\.ndkVersion", 'ndkVersion "27.0.12077973"', t)
        g.write_text(t)

print("Android project patched.")
