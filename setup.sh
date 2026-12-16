#!/usr/bin/env bash
# One-shot setup: generates the Android project and patches it.
set -euo pipefail
cd "$(dirname "$0")"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cp -r pubspec.yaml lib analysis_options.yaml "$tmp"/
flutter create . --project-name pinsave --org com.pinsave --platforms=android --no-pub
cp -r "$tmp"/pubspec.yaml "$tmp"/analysis_options.yaml .
rm -rf lib && cp -r "$tmp"/lib .
rm -f test/widget_test.dart
python3 tools/patch_android.py
flutter pub get
python3 tools/align_sharing_jvm.py
echo "Done. Connect a phone and run: flutter run   |   or build: flutter build apk --release"
