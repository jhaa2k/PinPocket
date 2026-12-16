#!/usr/bin/env python3
"""Align Java and Kotlin targets for the pinned Android sharing plugin."""
import json
import re
from pathlib import Path
from urllib.parse import unquote, urljoin, urlparse

config = Path(".dart_tool/package_config.json").resolve()
packages = json.loads(config.read_text())["packages"]
plugin = next(p for p in packages if p["name"] == "receive_sharing_intent")
uri = urlparse(urljoin(config.as_uri(), plugin["rootUri"]))
if uri.scheme != "file" or uri.netloc:
    raise SystemExit("Expected a local directory for receive_sharing_intent.")
gradle = Path(unquote(uri.path)) / "android" / "build.gradle"
text = gradle.read_text()
marker = "// PinPocket: align sharing plugin JVM targets"
if marker not in text:
    block = """
    // PinPocket: align sharing plugin JVM targets
    compileOptions {
        sourceCompatibility JavaVersion.VERSION_17
        targetCompatibility JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
"""
    if re.search(r"^\s*(?:compileOptions|kotlinOptions)\s*\{", text, re.M):
        raise SystemExit("The sharing plugin already defines JVM targets; recheck the patch.")
    updated, count = re.subn(r"(?m)^android\s*\{", lambda m: m.group() + block, text, count=1)
    if count != 1:
        raise SystemExit("Could not locate the sharing plugin's Android Gradle block.")
    gradle.write_text(updated)
print("Sharing plugin uses JVM 17 for Java and Kotlin.")
