#!/bin/bash
# Makes the Windows, Linux and FreeBSD downloads from the app's jar: tools/package.sh 0.2.0 path/to/rbi-terrain.jar out
# Needs curl, zip, tar, python3 with Pillow, and mingw-w64 for the Windows launchers (skipped with a warning without it,
# unless NEED_WINDOWS=1).
set -euo pipefail
v=$1 jar=$(realpath "$2") out=$(mkdir -p "$3" && realpath "$3")
root=$(cd "$(dirname "$0")/.." && pwd)
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
cache=${JRE_CACHE:-$work/jre}; mkdir -p "$cache"

# Java 8 from Eclipse Temurin: the last Java that runs on Windows 7 and 8. Each is checked against its SHA-256.
# (8u472 is the newest Temurin made for 32-bit Windows.)
fetch() {  # tag file sha256
    [ -f "$cache/$2" ] || curl -fsSL --retry 4 -o "$cache/$2" "https://github.com/adoptium/temurin8-binaries/releases/download/$1/$2"
    echo "$3  $cache/$2" | sha256sum -c --quiet
}

common() { cp "$jar" "$1/rbi-terrain.jar"; cp "$root/LICENSE" "$1/LICENSE.txt"; }

unix() {  # folder
    common "$1"
    install -m 755 "$root/packaging/unix/rbi-terrain" "$root/packaging/unix/install.sh" "$1/"
    cp "$root/site/static/img/icon-256.png" "$1/rbi-terrain.png"
}

cp "$jar" "$out/RBI-Terrain-$v.jar"

d=$work/any/rbi-terrain-$v; mkdir -p "$d"; unix "$d"
tar -C "$work/any" --owner=0 --group=0 --sort=name -czf "$out/RBI-Terrain-$v-linux-freebsd-any.tar.gz" "rbi-terrain-$v"

fetch jdk8u512-b09 OpenJDK8U-jre_x64_linux_hotspot_8u512b09.tar.gz 57468dc8bfd71dd0578d9717e63a8c13b9efe0a2f2c85c2a13966d1c0f9b1e5f
d=$work/l64/rbi-terrain-$v; mkdir -p "$d/jre"; unix "$d"
tar -xzf "$cache/OpenJDK8U-jre_x64_linux_hotspot_8u512b09.tar.gz" -C "$d/jre" --strip-components=1
tar -C "$work/l64" --owner=0 --group=0 --sort=name -czf "$out/RBI-Terrain-$v-linux-x64.tar.gz" "rbi-terrain-$v"

python3 - "$root/site/static/img/icon-256.png" "$work/icon.ico" <<'P'
import sys
from PIL import Image
Image.open(sys.argv[1]).convert('RGBA').save(sys.argv[2], sizes=[(16,16),(24,24),(32,32),(48,48),(64,64),(128,128),(256,256)])
P
windows() {  # name compiler-prefix java-options tag file sha
    if ! command -v "$2-gcc" >/dev/null; then
        [ "${NEED_WINDOWS:-}" != 1 ] || { echo "no $2-gcc"; exit 1; }
        echo "skipping $1: no $2-gcc" >&2; return
    fi
    fetch "$4" "$5" "$6"
    local d="$work/$1/RBI Terrain"; mkdir -p "$d"; common "$d"
    unzip -q "$cache/$5" -d "$work/$1/j"; mv "$work/$1"/j/* "$d/jre"
    printf '1 ICON "%s"\n1 24 "%s"\n1 VERSIONINFO\nFILEVERSION %s,0\nPRODUCTVERSION %s,0\nBEGIN\nBLOCK "StringFileInfo"\nBEGIN\nBLOCK "080904B0"\nBEGIN\nVALUE "FileDescription", "RBI Terrain"\nVALUE "ProductName", "RBI Terrain"\nVALUE "CompanyName", "RB Industries (E_DX)"\nVALUE "FileVersion", "%s"\nEND\nEND\nBLOCK "VarFileInfo"\nBEGIN\nVALUE "Translation", 0x809, 1200\nEND\nEND\n' \
        "$work/icon.ico" "$root/packaging/windows/app.manifest" "${v//./,}" "${v//./,}" "$v" > "$work/$1.rc"
    "$2-windres" "$work/$1.rc" -O coff -o "$work/$1.res"
    "$2-gcc" -Os -s -Wall -Wextra -Werror -mwindows -static "-DJAVA_OPTIONS=L\"$3\"" "$root/packaging/windows/launcher.c" "$work/$1.res" -o "$d/RBI Terrain.exe"
    (cd "$work/$1" && zip -qr -X "$out/RBI-Terrain-$v-$1.zip" "RBI Terrain")
}
windows windows-x64 x86_64-w64-mingw32 "" jdk8u512-b09 OpenJDK8U-jre_x64_windows_hotspot_8u512b09.zip ae1ae12f817d7735477c6555107eece73854da0654da69077309ef9bff0b78bf
# 32-bit Java is stingy with memory unless it's told otherwise.
windows windows-32bit i686-w64-mingw32 "-Xmx1000m" jdk8u472-b08 OpenJDK8U-jre_x86-32_windows_hotspot_8u472b08.zip 21a2c5af684a658f1484daa85eabf4961ab9de28c0efbf31da2381d77fce3b5f
ls -la "$out"
