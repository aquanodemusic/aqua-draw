#!/bin/sh
# Makes AquaDraw's G'MIC anew: the native library, its commands and the list of filters. The app itself builds without this,
# since the results lie in app/src/main/jniLibs and app/src/main/assets/gmic.
#
#   NDK=/path/to/android-ndk-r28c tools/gmic/build.sh [work folder]
set -e
VERSION=4.1.1
POCKETFFT=2b80f5e8f323e5c5f5aa8f4f579265d9c364728d
here=$(cd "$(dirname "$0")" && pwd); app=$here/../../app/src/main; work=${1:-/tmp/aqua-gmic}
bin=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin
mkdir -p "$work"; cd "$work"
raw=https://raw.githubusercontent.com
for f in gmic.cpp gmic.h gmic_stdlib.gmic; do [ -f $f ] || curl -fsSLo $f $raw/GreycLab/gmic/refs/tags/v.$VERSION/src/$f; done
[ -f CImg.h ] || curl -fsSLo CImg.h $raw/GreycLab/CImg/refs/tags/v.$VERSION/CImg.h
[ -f pocketfft_hdronly.h ] || curl -fsSLo pocketfft_hdronly.h $raw/mreineck/pocketfft/$POCKETFFT/pocketfft_hdronly.h
# the commands are handed over when the app starts G'MIC, so none are built in
echo 'const unsigned char data_gmic[] = { 0 }; const unsigned long size_data_gmic = 1;' > gmic_stdlib_community.h
flags="-std=c++17 -O2 -include sys/syscall.h -I. -Dgmic_core -Dgmic_build -Dgmic_noexec -Dcimg_no_system_calls -Dcimg_display=0 -Dcimg_verbosity=0 -Dcimg_use_zlib -Dcimg_use_pocketfft -Dgmic_is_parallel
  -fPIC -fvisibility=hidden -fvisibility-inlines-hidden -ffunction-sections -fdata-sections -w"
# With "windows" as the second word only the library for AquaDraw.exe is made. That takes no NDK, but MinGW with zlib
# (g++-mingw-w64-x86-64-posix, libz-mingw-w64-dev) and in JDK_WIN the folder of a JDK for Windows.
if [ "$2" = windows ]; then
  x86_64-w64-mingw32-g++-posix $(echo "$flags" | sed 's/-include sys.syscall.h//; s/-fPIC//; s/-fvisibility[a-z-]*=*[a-z]*//g') -Wa,-mbig-obj -I"$JDK_WIN/include" -I"$JDK_WIN/include/win32" -shared -static -s -Wl,--gc-sections -o "$here/../../windows/window/gmic.dll" gmic.cpp "$here/bridge.cpp" -lz -lws2_32 -lshlwapi -lpsapi
  exit
fi
"$bin/aarch64-linux-android30-clang++" $flags -shared -static-libstdc++ -Wl,--gc-sections -Wl,-s -Wl,--exclude-libs,ALL -o libgmic.so gmic.cpp "$here/bridge.cpp" -lz -lm
mkdir -p "$app/jniLibs/arm64-v8a" "$app/assets/gmic"; cp libgmic.so "$app/jniLibs/arm64-v8a/"
# Phones of other kinds get an empty library, a few kilobytes, so that the app can be installed there too; it then does without G'MIC.
echo > none.c
for a in armeabi-v7a:armv7a-linux-androideabi30 x86:i686-linux-android30 x86_64:x86_64-linux-android30; do
  mkdir -p "$app/jniLibs/${a%%:*}"; "$bin/${a#*:}-clang" -shared -nostdlib -Wl,-s -o "$app/jniLibs/${a%%:*}/libgmic.so" none.c
done
python3 "$here/catalog.py" gmic_stdlib.gmic "$app/assets/gmic"
# With "check" as the second word, also the program for check.py, and with it a library for the tests on this computer
if [ "$2" = check ]; then
  java=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")
  g++ $flags -DAQUA_CHECK -I"$java/include" -I"$java/include/linux" -o check gmic.cpp "$here/bridge.cpp" -lpthread -lz
  g++ $flags -shared -I"$java/include" -I"$java/include/linux" -o libgmic-host.so gmic.cpp "$here/bridge.cpp" -lpthread -lz
fi
