#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ANDROID_APP_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
WORKSPACE_DIR="$(cd "$ANDROID_APP_DIR/.." && pwd)"
SWIFT_PKG_DIR="${BETTERBLUEKIT_DIR:-$WORKSPACE_DIR/BetterBlueKit}"
JNILIBS_DIR="$ANDROID_APP_DIR/betterbluekit-android/src/main/jniLibs"
HEADERS_OUT_DIR="$ANDROID_APP_DIR/betterbluekit-android/src/main/cpp/include"

export PATH="$HOME/.local/swift/current/usr/bin:$PATH"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$HOME/Android/Sdk/ndk/30.0.16248370}"

SWIFT_SDK_BUNDLE="${SWIFT_SDK_BUNDLE:-$HOME/.swiftpm/swift-sdks/swift-6.4.4-RELEASE_android.artifactbundle}"
SWIFT_SDK_ID="${SWIFT_SDK_ID:-swift-6.4.4-RELEASE_android}"
API_LEVEL="${ANDROID_API_LEVEL:-28}"
BUILD_CONFIG="${SWIFT_BUILD_CONFIG:-release}"
SCRATCH_ROOT="$HOME/.cache/projects/BetterBlueKit-android"

if ! command -v swift >/dev/null 2>&1; then
  echo "error: swift not found in PATH ($PATH)" >&2
  exit 1
fi
if [ ! -d "$ANDROID_NDK_HOME" ]; then
  echo "error: ANDROID_NDK_HOME not found: $ANDROID_NDK_HOME" >&2
  exit 1
fi

mkdir -p "$HEADERS_OUT_DIR"
cp -f "$SWIFT_PKG_DIR/Sources/CBetterBlueKit/include/betterbluekit_c.h" "$HEADERS_OUT_DIR/betterbluekit_c.h"

build_abi() {
  local abi="$1"
  local arch="$2"
  local ndk_triple="$3"
  local swift_triple="${arch}-unknown-linux-android${API_LEVEL}"
  local out_dir="$JNILIBS_DIR/$abi"
  local scratch_dir="$SCRATCH_ROOT/$abi"

  echo "============================================================"
  echo "Cross-compiling BetterBlueKitC for $abi ($swift_triple, $BUILD_CONFIG)"
  echo "============================================================"

  mkdir -p "$out_dir"
  rm -f "$out_dir"/*.so

  (
    cd "$SWIFT_PKG_DIR"
    swift build \
      --swift-sdks-path "$(dirname "$SWIFT_SDK_BUNDLE")" \
      --swift-sdk "$swift_triple" \
      --scratch-path "$scratch_dir" \
      -c "$BUILD_CONFIG" \
      --product BetterBlueKitC \
      -Xlinker -soname -Xlinker libBetterBlueKitC.so \
      -Xlinker -z -Xlinker max-page-size=16384
  )

  # Locate the compiled libBetterBlueKitC.so
  local built_so
  built_so="$(find "$scratch_dir" -type f -name 'libBetterBlueKitC.so' | head -1)"
  if [ -z "$built_so" ] || [ ! -f "$built_so" ]; then
    echo "error: failed to locate built libBetterBlueKitC.so under $scratch_dir" >&2
    exit 1
  fi

  cp -f "$built_so" "$out_dir/libBetterBlueKitC.so"

  local swift_lib_dir="$SWIFT_SDK_BUNDLE/swift-android/swift-resources/usr/lib/swift-${arch}/android"
  local ndk_sysroot_lib="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/${ndk_triple}"

  # Recursively resolve DT_NEEDED shared libraries from Swift Android SDK & NDK
  python3 - "$out_dir/libBetterBlueKitC.so" "$out_dir" "$swift_lib_dir" "$ndk_sysroot_lib" <<'PY'
import os, re, shutil, subprocess, sys

entry_so, out_dir, swift_lib_dir, ndk_lib_dir = sys.argv[1:5]

# Android platform libraries always present in /system/lib64 — must NOT be bundled
SYSTEM_LIBS = {
    "libc.so", "libm.so", "libdl.so", "liblog.so", "libz.so",
    "libandroid.so", "libEGL.so", "libGLESv2.so", "libGLESv3.so",
    "libOpenSLES.so", "libjnigraphics.so", "libmediandk.so",
}

def needed(path):
    out = subprocess.check_output(["readelf", "-d", path], text=True)
    return re.findall(r"\(NEEDED\)\s+Shared library:\s+\[([^\]]+)\]", out)

def find_lib(name):
    for root in (swift_lib_dir, ndk_lib_dir):
        cand = os.path.join(root, name)
        if os.path.isfile(cand):
            return os.path.realpath(cand)
    return None

queue = [entry_so]
visited = {os.path.basename(entry_so)}
missing = []

while queue:
    cur = queue.pop(0)
    for dep in needed(cur):
        if dep in visited or dep in SYSTEM_LIBS:
            continue
        visited.add(dep)
        src = find_lib(dep)
        if src is None:
            missing.append(dep)
            continue
        dst = os.path.join(out_dir, dep)
        shutil.copy2(src, dst)
        queue.append(dst)

if missing:
    print(f"ERROR: Unresolved DT_NEEDED libraries: {missing}", file=sys.stderr)
    sys.exit(1)

print(f"Bundled {len(os.listdir(out_dir))} shared libraries into {out_dir}:")
for name in sorted(os.listdir(out_dir)):
    full = os.path.join(out_dir, name)
    size_kb = os.path.getsize(full) // 1024
    # Verify 16 KB LOAD alignment
    ph = subprocess.check_output(["readelf", "-lW", full], text=True)
    aligns = re.findall(r"^\s*LOAD\s+.*?\s+(0x[0-9a-fA-F]+)\s*$", ph, re.M)
    bad = [a for a in aligns if int(a, 16) < 0x4000]
    status = "OK(16KB)" if not bad else f"WARN(align={bad})"
    print(f"  - {name:42s} {size_kb:6d} KB  [{status}]")
PY

  echo "SONAME & NEEDED for $abi/libBetterBlueKitC.so:"
  readelf -d "$out_dir/libBetterBlueKitC.so" | grep -E 'SONAME|NEEDED'
}

build_abi "arm64-v8a" "aarch64" "aarch64-linux-android"
build_abi "x86_64" "x86_64" "x86_64-linux-android"

echo "Done! All Android Swift binaries built and verified."
