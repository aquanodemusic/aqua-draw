#!/bin/sh
# Makes AquaDraw for Windows on Linux: one file that runs by itself, without being installed.
#
#   JDK_WIN=/path/to/jdk-21-for-windows windows/build.sh [where to]
#
# Needs a JDK 21 (for javac, jar and jlink), MinGW (gcc-mingw-w64-x86-64-posix) and xz. JDK_WIN is the unpacked zip of the
# same Java for Windows, for example Temurin 21 from https://adoptium.net. G'MIC lies ready as window/gmic.dll, see tools/gmic.
#
# AquaDraw.exe = the window (window.c)
#              + Java and the libraries as a resource, which the first start lays down in a folder of its own
#              + the app as a zip archive at the end, from which Java reads it right where it is
set -e
here=$(cd "$(dirname "$0")" && pwd); made=$here/build/exe; out=${1:-$here/build/AquaDraw.exe}; cc=x86_64-w64-mingw32
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' "$here/../app/build.gradle.kts")
(cd "$here/.." && ./gradlew --no-daemon -p windows collect)
rm -rf "$made"; mkdir -p "$made/parts/lib" "$made/jar"; app=$here/build/app; parts=$made/parts

# Java, as small as it can be, the libraries and what their authors ask for
jlink --module-path "$JDK_WIN/jmods" --add-modules java.base --strip-debug --no-header-files --no-man-pages --compress zip-0 --output "$parts/runtime"
(cd "$parts/runtime" && rm -f bin/keytool.exe bin/javaw.exe lib/jvm.lib lib/jrt-fs.jar)
cp "$app"/*.dll "$app/icudtl.dat" "$parts/lib/"; cp -r "$here/licenses" "$parts/licenses"; cp "$here/../app/src/main/assets/licenses/"* "$parts/licenses/"; cp "$here/../LICENSE" "$parts/licenses/AquaDraw-AGPL-3.0.txt"
# always the same bytes for the same parts, so that a new version of the app does not lay them down again
find "$parts" -exec touch -h -d 2024-01-01T00:00:00Z {} +; chmod -R u=rwX,go=rX "$parts"
(cd "$parts" && find . -mindepth 1 | LC_ALL=C sort | tar --format=ustar --no-recursion --owner=0 --group=0 --numeric-owner -T - -cf "$made/parts.tar")
{ gzip -1c "$made/parts.tar" | tail -c 8; xz --format=lzma -9e -c "$made/parts.tar"; } > "$made/parts.bin"   # CRC and size come first

# the app and the code it uses in one archive
for j in kotlin skija types json aquadraw; do (cd "$made/jar" && jar xf "$app/$j.jar"); done
# what a library brings for newer versions of Java takes the place of the older code
for v in $(seq 9 21); do [ ! -d "$made/jar/META-INF/versions/$v" ] || cp -r "$made/jar/META-INF/versions/$v/." "$made/jar/"; done
rm -rf "$made/jar/META-INF/versions" "$made/jar"/META-INF/*.SF; find "$made/jar" -name module-info.class -delete; jar cfM "$made/app.zip" -C "$made/jar" .

cd "$here/window"
$cc-windres -DPARTS_FILE="\\\"$made/parts.bin\\\"" -DVERSION_COMMAS="$(echo "$version.0.0.0" | cut -d. -f1-4 | tr . ,)" -DVERSION_TEXT="\\\"$version\\\"" window.rc -O coff -o "$made/window.o"
$cc-gcc -O2 -Wall -Wno-misleading-indentation -municode -mwindows -static -s -I"$JDK_WIN/include" -I"$JDK_WIN/include/win32" -o "$made/window.exe" window.c unpack.c "$made/window.o" -lole32 -luuid -lshell32 -lgdi32 -lmsimg32 -lopengl32 -Wl,--stack,8388608
cat "$made/window.exe" "$made/app.zip" > "$out"; ls -l "$out"
