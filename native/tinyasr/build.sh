#!/usr/bin/env bash
# Builds libtinyasr.so, the engine of offline voice search, into mobile/src/stmobile/jniLibs.
# Needs: ANDROID_NDK_HOME, Rust with the two Android targets, cargo-ndk. Usage: native/tinyasr/build.sh <work folder>
set -euo pipefail
commit=c2e03f26442ab2e4b9e14c3919a85eede2f86d84 # the languages in VoicePack.java are from the same one
here=$(cd "$(dirname "$0")" && pwd)
work=$1
[ -d "$work/.git" ] || git clone --filter=blob:none --no-checkout https://github.com/dkaraush/tinyasr "$work"
git -C "$work" sparse-checkout set src include
git -C "$work" checkout -q "$commit"
cd "$work"
bin=$(echo "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin)
build() { # <abi> <rust target> <clang target>
    cargo ndk -t "$1" -P 24 build --release --features c-api
    mkdir -p "$here/../../mobile/src/stmobile/jniLibs/$1"
    "$bin/clang" --target="$3" -shared -Oz -Wall -Wextra -fvisibility=hidden -Iinclude \
        -o "$here/../../mobile/src/stmobile/jniLibs/$1/libtinyasr.so" "$here/tinyasr_jni.c" \
        "target/$2/release/libtinyasr.a" -Wl,--gc-sections -Wl,--exclude-libs,ALL \
        -Wl,-z,max-page-size=16384 -s -lm -ldl -llog
}
build arm64-v8a aarch64-linux-android aarch64-linux-android24
CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_RUSTFLAGS="-C target-feature=+neon" \
    build armeabi-v7a armv7-linux-androideabi armv7a-linux-androideabi24
