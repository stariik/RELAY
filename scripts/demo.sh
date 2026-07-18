#!/usr/bin/env bash
# Fires synthetic events at a running RELAY so the flow graphs animate immediately:
# copies sample images into the watched inbox and POSTs pings at the HTTP pipeline.
# The rss-digest pipeline feeds itself from RELAY's built-in demo feed automatically.
set -euo pipefail

COUNT="${1:-12}"
BASE_URL="${2:-http://localhost:8080}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"

if ! curl -sf "$BASE_URL/api/pipelines" > /dev/null; then
  echo "RELAY is not reachable at $BASE_URL"
  echo "start it first:  java -jar relay-server/target/relay-server-1.0.0.jar"
  exit 1
fi

IMAGES=("$ROOT"/scripts/sample-images/*.png)
INBOX="$ROOT/data/inbox/images"
mkdir -p "$INBOX"

echo "firing $COUNT rounds of synthetic events at $BASE_URL ..."
for i in $(seq 1 "$COUNT"); do
  img="${IMAGES[RANDOM % ${#IMAGES[@]}]}"
  cp "$img" "$INBOX/drop-$(date +%H%M%S)-$i.png"

  curl -sf -X POST "$BASE_URL/api/ingest/http-ping" \
    -H 'Content-Type: application/json' \
    -d "{\"message\": \"ping $i of $COUNT\", \"n\": $i}" > /dev/null || true

  printf '  [%2d/%d] image %s dropped + http ping sent\n' "$i" "$COUNT" "$(basename "$img")"
  sleep 2
done

echo
echo "done. watch the graphs:  $BASE_URL  (or http://localhost:5173 in UI dev mode)"
echo "some pings will retry and a few will dead-letter - that is the demo."
