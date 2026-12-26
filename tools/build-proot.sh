#!/usr/bin/env bash
# Builds libproot.so and libproot-loader.so from pinned sources, for arm64, or with ABI=x86_64 for the emulator.
# Both are executables; the lib*.so names make Android install them somewhere execve(2) is allowed.
set -euo pipefail
command -v gawk >/dev/null || { echo "gawk is required (proot uses GNU awk extensions)" >&2; exit 1; }
ABI=${ABI:-arm64-v8a}; [ "$ABI" = x86_64 ] && TARGET=x86_64 || TARGET=aarch64
NDK=${ANDROID_NDK_HOME:-${ANDROID_HOME:?set ANDROID_HOME}/ndk/29.0.14206865}
OUT=$(cd "$(dirname "$0")/.." && pwd)/app/src/main/jniLibs/$ABI
WORK=${1:-$(mktemp -d)}
PROOT_REV=d42e59b62f7c92d6aacfe2088bd40949f196c350
SAMBA_REV=093aa9f0a030d143e7041efb17dd7951a97e9b62
BIN=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
CC="$BIN/$TARGET-linux-android26-clang"

fetch() { # url rev dir [sparse paths]
  [ -d "$3" ] && return
  git init -q "$3"; git -C "$3" remote add origin "$1"
  [ $# -gt 3 ] && git -C "$3" sparse-checkout set "${@:4}"
  git -C "$3" fetch -q --depth 1 --filter=blob:none origin "$2"
  git -C "$3" checkout -q FETCH_HEAD
}
fetch https://github.com/termux/proot "$PROOT_REV" "$WORK/proot"
fetch https://github.com/samba-team/samba "$SAMBA_REV" "$WORK/samba" lib/talloc

# This file uses strcmp and memset without including their header, which current clang rejects.
sed -i '1i #include <string.h>' "$WORK/proot/src/extension/ashmem_memfd/ashmem_memfd.c"

# talloc needs only a few libc features from samba's portability header.
mkdir -p "$WORK/talloc"
cat > "$WORK/talloc/replace.h" <<'H'
#include <errno.h>
#include <limits.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <string.h>
#include <sys/auxv.h>
#include <sys/types.h>
#include <unistd.h>
#define HAVE_VA_COPY 1
#define HAVE_CONSTRUCTOR_ATTRIBUTE 1
#define HAVE_INTPTR_T 1
#define _PUBLIC_ __attribute__((visibility("default")))
static inline void *memset_explicit(void *p, int c, size_t n) {
  memset(p, c, n);
  __asm__ volatile("" : : "r"(p) : "memory");
  return p;
}
#ifndef MIN
#define MIN(a, b) ((a) < (b) ? (a) : (b))
#endif
#ifndef discard_const_p
#define discard_const_p(type, ptr) ((type *)((uintptr_t)(ptr)))
#endif
H
"$CC" -O2 -fPIC -DTALLOC_BUILD_VERSION_MAJOR=2 -DTALLOC_BUILD_VERSION_MINOR=6 -DTALLOC_BUILD_VERSION_RELEASE=0 \
  -I"$WORK/talloc" -I"$WORK/samba/lib/talloc" -c "$WORK/samba/lib/talloc/talloc.c" -o "$WORK/talloc/talloc.o"
"$BIN/llvm-ar" rcs "$WORK/talloc/libtalloc.a" "$WORK/talloc/talloc.o"

make -C "$WORK/proot/src" -j"$(nproc)" CC="$CC -Wno-everything -Werror=implicit-function-declaration" STRIP="$BIN/llvm-strip" OBJCOPY="$BIN/llvm-objcopy" OBJDUMP="$BIN/llvm-objdump" \
  CPPFLAGS="-D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -I. -I$WORK/proot/src -I$WORK/samba/lib/talloc" \
  LDFLAGS="-L$WORK/talloc -ltalloc -Wl,-z,noexecstack -Wl,-z,max-page-size=16384" \
  PROOT_UNBUNDLE_LOADER=/unused proot
mkdir -p "$OUT"
"$BIN/llvm-strip" -o "$OUT/libproot.so" "$WORK/proot/src/proot"
"$BIN/llvm-strip" -o "$OUT/libproot-loader.so" "$WORK/proot/src/loader/loader"
ls -l "$OUT"
