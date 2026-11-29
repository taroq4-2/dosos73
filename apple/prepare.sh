#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
archive="$PWD/Vendor/lame-3.100.tar.gz"
echo "ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e  $archive" | shasum -a 256 -c -
root="$PWD/Build"
mkdir -p "$root"
for sdk in iphoneos iphonesimulator; do
  arch=arm64
  if [[ "$sdk" == iphonesimulator ]]; then arch="$(uname -m)"; fi
  dir="$root/$sdk-$arch"
  mkdir -p "$dir"
  if [[ ! -f "$dir/install/lib/libmp3lame.a" ]]; then
    tar -xzf "$archive" -C "$dir"
    (
      cd "$dir/lame-3.100"
      export CC="$(xcrun --sdk "$sdk" -f clang)"
      target="$arch-apple-ios17.0"
      if [[ "$sdk" == iphonesimulator ]]; then target+="-simulator"; fi
      export CFLAGS="-target $target -isysroot $(xcrun --sdk "$sdk" --show-sdk-path) -include stdlib.h -include string.h -include strings.h -include stdint.h -include stdio.h -include math.h -Os"
      export LDFLAGS="$CFLAGS"
      ./configure --host="${arch/arm64/aarch64}-apple-darwin" --prefix="$dir/install" --disable-shared --enable-static --disable-frontend --disable-decoder --disable-nasm
      make -j"$(sysctl -n hw.ncpu)"
      make install
    )
  fi
done
if [[ ! -d "$root/Lame.xcframework" ]]; then
  xcodebuild -create-xcframework -library "$root/iphoneos-arm64/install/lib/libmp3lame.a" -headers "$root/iphoneos-arm64/install/include" -library "$root/iphonesimulator-$(uname -m)/install/lib/libmp3lame.a" -headers "$root/iphonesimulator-$(uname -m)/install/include" -output "$root/Lame.xcframework"
fi
xcodegen generate

