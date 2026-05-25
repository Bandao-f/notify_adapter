#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/out"
mkdir -p "$OUT"

cd "$ROOT"
find src/main/java -name "*.java" > "$OUT/sources.txt"
javac -encoding UTF-8 -d "$OUT" @"$OUT/sources.txt"
java -Dport="${PORT:-8080}" -Ddata="${DATA_FILE:-$ROOT/data/notifications.json}" -cp "$OUT" com.rctangpeng.notify.NotifyHttpServer
