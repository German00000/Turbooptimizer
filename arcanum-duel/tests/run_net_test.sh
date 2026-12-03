#!/usr/bin/env bash
# Prueba de red: levanta el relay, un anfitrión y un invitado, y comprueba el intercambio.
# Uso: tests/run_net_test.sh /ruta/a/godot
set -u
GODOT="${1:-godot}"
PROJ="$(cd "$(dirname "$0")/.." && pwd)"
LOG="$(mktemp -d)"
"$GODOT" --headless --path "$PROJ" -s res://server/relay_server.gd -- --port=7790 > "$LOG/relay.log" 2>&1 &
RELAY=$!
sleep 2
"$GODOT" --headless --path "$PROJ" -s res://tests/net_host_test.gd > "$LOG/host.log" 2>&1 &
HOST=$!
CODE=""
for _ in $(seq 1 60); do
  CODE="$(grep -o '\[NET\] CODE .*' "$LOG/host.log" | awk '{print $3}')"
  [ -n "$CODE" ] && break
  sleep 0.5
done
if [ -z "$CODE" ]; then
  echo "FAIL: el anfitrión no recibió código"; cat "$LOG/host.log"; cat "$LOG/relay.log"
  kill $RELAY $HOST 2>/dev/null; exit 1
fi
echo "código de sala: $CODE"
"$GODOT" --headless --path "$PROJ" -s res://tests/net_guest_test.gd -- --code="$CODE" > "$LOG/guest.log" 2>&1
G=$?
wait $HOST; H=$?
kill $RELAY 2>/dev/null; wait $RELAY 2>/dev/null
echo "--- host.log"; grep "\[HOST\]" "$LOG/host.log"
echo "--- guest.log"; grep "\[GUEST\]" "$LOG/guest.log"
echo "--- relay.log"; grep -v "^Godot\|^$" "$LOG/relay.log" | head -20
if [ $G -eq 0 ] && [ $H -eq 0 ]; then echo "== NET TEST OK =="; exit 0; fi
echo "== NET TEST FAIL (host=$H guest=$G) =="; exit 1
