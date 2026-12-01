#!/usr/bin/env bash
# Build the LGPL MPEG-2 decoder and pixel conversion used by the Android runtime.
set -euo pipefail

ndk=${1:?\"Usage: bash prepare_ffmpeg.sh /path/to/android-ndk\"}
ndk=$(cd "$ndk" && pwd)
case "$(uname -s)" in
    MINGW*|MSYS*) host=windows-x86_64; exe=.exe ;;
    Linux*) host=linux-x86_64; exe= ;;
    *) printf 'Use Git Bash on Windows or Bash on Linux.\n' >&2; exit 1 ;;
esac
export PATH="$ndk/toolchains/llvm/prebuilt/$host/bin:$PATH"
make_tool=${MAKE:-make}
command -v "$make_tool" >/dev/null

cd "$(dirname "$0")"
host_cc=${HOST_CC:-cc}
if [[ "$host" == windows-x86_64 && -z "${HOST_CC:-}" ]]; then
    # prepare_game.py downloads the Windows host compiler alongside the game build.
    compilers=("$PWD"/build/toolchain/llvm-mingw/*/bin/clang.exe)
    if [[ ! -x "${compilers[0]}" ]]; then
        printf 'Run prepare_game.py first or set HOST_CC to a Windows C compiler.\n' >&2
        exit 1
    fi
    host_cc=${compilers[0]}
fi
version=7.1.5
archive="build/ffmpeg-$version.tar.xz"
mkdir -p build
if [[ ! -f "$archive" ]]; then
    curl -fsSL "https://ffmpeg.org/releases/ffmpeg-$version.tar.xz" -o "$archive.part"
    mv "$archive.part" "$archive"
fi

printf '%s  %s\n' de668509caf9e35e3cd162473441fdb29538c6d96ed080292b3cf9e6fc5d558f "$archive" | sha256sum -c -
tar -xJf "$archive" -C build
# An in-source build inside the ignored folder also works with native Windows make.
cd "build/ffmpeg-$version"
bash ./configure \
    --prefix=../ffmpeg/arm64-v8a \
    --target-os=android --arch=aarch64 --enable-cross-compile \
    --host-cc="$host_cc" \
    --cc="clang$exe --target=aarch64-linux-android28" \
    --ar="llvm-ar$exe" --ranlib="llvm-ranlib$exe" --nm="llvm-nm$exe" --strip="llvm-strip$exe" \
    --enable-pic --enable-static --disable-shared --disable-autodetect \
    --disable-programs --disable-doc --disable-network --disable-everything \
    --disable-avformat --disable-avdevice --disable-avfilter --disable-swresample \
    --enable-decoder=mpeg2video --enable-parser=mpegvideo

if [[ "$host" == windows-x86_64 ]]; then
    export SHELL="$(cygpath -m /bin/sh.exe)"
fi
"$make_tool" -j "${FFMPEG_JOBS:-4}"
"$make_tool" install
