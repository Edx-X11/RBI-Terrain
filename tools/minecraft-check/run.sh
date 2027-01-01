#!/bin/bash
# Opens a world in a real Minecraft server, loads every part of it, saves, stops, and compares the blocks.
#   run.sh WORLD server.jar FOLDER
# The folder needs an eula.txt that you've agreed to yourself: https://aka.ms/MinecraftEULA
# By Maddie/Matta (E_DX). MIT licence.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
world=$(realpath "$1") jar=$(realpath "$2") dir=$(realpath "$3")
grep -qi '^eula=true' "$dir/eula.txt" 2>/dev/null || { echo "Read https://aka.ms/MinecraftEULA and agree to it in $dir/eula.txt first."; exit 1; }
cp -r "$world" "$dir/world"
printf 'level-name=world\nonline-mode=false\nserver-ip=127.0.0.1\nspawn-monsters=false\nview-distance=4\nsimulation-distance=2\n' > "$dir/server.properties"
read -r wide deep < <(python3 "$here/blocks.py" size "$world")
echo "$wide by $deep chunks"
cd "$dir"
mkfifo say
java -Xmx3g -jar "$jar" nogui < say > log.txt 2>&1 &
server=$!
exec 3> say
wait_for() {
  for _ in $(seq 1 "$2"); do
    grep -q "$1" log.txt && return 0
    kill -0 "$server" 2>/dev/null || { cat log.txt; echo "The server stopped."; exit 1; }
    sleep 1
  done
  tail -50 log.txt; echo "Waited too long for: $1"; exit 1
}
wait_for 'Done (' 300
# The game loads up to 256 chunks for one command.
n=0
for ((z = 0; z < deep; z += 16)); do
  for ((x = 0; x < wide; x += 16)); do
    x1=$((x + 15 < wide ? x + 15 : wide - 1)) z1=$((z + 15 < deep ? z + 15 : deep - 1))
    echo "forceload add $((x * 16)) $((z * 16)) $((x1 * 16)) $((z1 * 16))" >&3
    n=$((n + 1))
  done
done
echo "say asked for $n pieces" >&3
wait_for "asked for $n pieces" 120
sleep 20
echo "save-all flush" >&3
wait_for 'Saved the game' 300
echo "stop" >&3
exec 3>&-
wait "$server"
if grep -iE 'failed to (load|read|parse)|corrupt|unknown block|ERROR' log.txt; then echo "The server complained about the world (above)."; bad=1; fi
python3 "$here/blocks.py" compare "$world" "$dir/world"
[ -z "${bad:-}" ]
