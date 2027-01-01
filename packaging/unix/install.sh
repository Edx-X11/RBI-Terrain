#!/bin/sh
# Puts RBI Terrain in your own folders (no root needed): ./install.sh, and ./install.sh remove to take it away.
set -eu
here=$(cd "$(dirname "$0")" && pwd)
data=${XDG_DATA_HOME:-$HOME/.local/share}
app=$data/rbi-terrain
if [ "${1:-}" = remove ]; then
    rm -rf "$app"
    rm -f "$HOME/.local/bin/rbi-terrain" "$data/applications/rbi-terrain.desktop" "$data/icons/hicolor/256x256/apps/rbi-terrain.png" "$data/mime/packages/rbi-terrain.xml"
    command -v update-mime-database >/dev/null 2>&1 && update-mime-database "$data/mime" >/dev/null 2>&1 || true
    echo "RBI Terrain is gone. Your own lands and settings are still where you left them."
    exit 0
fi
[ "$here" != "$app" ] || { echo "Run this from the folder you extracted."; exit 1; }
mkdir -p "$app.new" "$HOME/.local/bin" "$data/applications" "$data/icons/hicolor/256x256/apps" "$data/mime/packages"
cp -R "$here"/. "$app.new"
rm -rf "$app"
mv "$app.new" "$app"
ln -sf "$app/rbi-terrain" "$HOME/.local/bin/rbi-terrain"
cp "$app/rbi-terrain.png" "$data/icons/hicolor/256x256/apps/rbi-terrain.png"
cat > "$data/applications/rbi-terrain.desktop" <<D
[Desktop Entry]
Type=Application
Name=RBI Terrain
Comment=Shape real and made-up landscapes
Exec="$app/rbi-terrain" %u
Icon=rbi-terrain
Categories=Graphics;3DGraphics;
MimeType=application/x-rbiterrain;x-scheme-handler/rbiterrain;
StartupWMClass=xyz-etworks-rbiterrain-app-App
D
cat > "$data/mime/packages/rbi-terrain.xml" <<'M'
<?xml version="1.0" encoding="UTF-8"?>
<mime-info xmlns="http://www.freedesktop.org/standards/shared-mime-info"><mime-type type="application/x-rbiterrain"><comment>RBI Terrain land</comment><glob pattern="*.rbiterrain"/></mime-type></mime-info>
M
command -v update-mime-database >/dev/null 2>&1 && update-mime-database "$data/mime" >/dev/null 2>&1 || true
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$data/applications" >/dev/null 2>&1 || true
echo "RBI Terrain is in your app menu. To start it from a terminal: $HOME/.local/bin/rbi-terrain"
