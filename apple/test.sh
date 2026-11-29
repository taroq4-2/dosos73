#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
family="${1:-iPhone}"
udid=$(xcrun simctl list devices available -j | python3 -c 'import json,sys
rows=json.load(sys.stdin)["devices"]
devices=[(runtime,d) for runtime,ls in rows.items() if ".iOS-" in runtime for d in ls if d["name"].startswith(sys.argv[1])]
print(sorted(devices,key=lambda r:tuple(map(int,r[0].split("iOS-")[1].split("-"))), reverse=True)[0][1]["udid"])' "$family")
xcrun simctl boot "$udid" || true
xcrun simctl bootstatus "$udid" -b
xcodebuild -project DosOS.xcodeproj -scheme DosOS -destination "id=$udid" -parallel-testing-enabled NO -derivedDataPath Build/Derived -resultBundlePath "Build/$family.xcresult" CODE_SIGNING_ALLOWED=NO test
mkdir -p Build/screenshots
deviceapp=Build/Derived/Build/Products/Debug-iphonesimulator/DosOS.app
xcrun simctl install "$udid" "$deviceapp"
for lang in ar en; do
  xcrun simctl terminate "$udid" com.os73.dosos73.apple || true
  xcrun simctl launch "$udid" com.os73.dosos73.apple -AppleLanguages "($lang)" -AppleLocale "$lang"
  sleep 3
  xcrun simctl io "$udid" screenshot "Build/screenshots/$family-$lang.png"
done

