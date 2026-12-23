#!/bin/sh
set -u

TUNNEL_SUBDOMAIN="${TUNNEL_SUBDOMAIN:-efe-dnc-api-2026}"
TARGET_HOST="${TARGET_HOST:-backend}"
TARGET_PORT="${TARGET_PORT:-8000}"
EXPECTED_URL="https://${TUNNEL_SUBDOMAIN}.loca.lt"
LT_PID=""
MISMATCH_COUNT=0

cleanup() {
  if [ -n "$LT_PID" ] && kill -0 "$LT_PID" 2>/dev/null; then
    kill "$LT_PID" 2>/dev/null || true
    wait "$LT_PID" 2>/dev/null || true
  fi
  exit 0
}

trap cleanup TERM INT

while true; do
  rm -f /tmp/lt.log
  lt --port "$TARGET_PORT" --local-host "$TARGET_HOST" --subdomain "$TUNNEL_SUBDOMAIN" > /tmp/lt.log 2>&1 &
  LT_PID=$!

  ASSIGNED_URL=""
  i=0
  while [ "$i" -lt 20 ]; do
    if ! kill -0 "$LT_PID" 2>/dev/null; then
      break
    fi
    ASSIGNED_URL=$(grep -Eo 'https://[a-z0-9-]+\.loca\.lt' /tmp/lt.log 2>/dev/null | tail -n 1 || true)
    if [ -n "$ASSIGNED_URL" ]; then
      break
    fi
    sleep 1
    i=$((i + 1))
  done

  if [ -z "$ASSIGNED_URL" ]; then
    echo "[tunnel] Failed to obtain loca.lt URL; restarting in 5s..."
    cat /tmp/lt.log 2>/dev/null || true
    kill "$LT_PID" 2>/dev/null || true
    wait "$LT_PID" 2>/dev/null || true
    sleep 5
    continue
  fi

  if [ "$ASSIGNED_URL" != "$EXPECTED_URL" ] && [ "$MISMATCH_COUNT" -lt 6 ]; then
    MISMATCH_COUNT=$((MISMATCH_COUNT + 1))
    echo "[tunnel] Assigned $ASSIGNED_URL instead of $EXPECTED_URL (attempt $MISMATCH_COUNT/6); waiting 10s to reclaim..."
    kill "$LT_PID" 2>/dev/null || true
    wait "$LT_PID" 2>/dev/null || true
    sleep 10
    continue
  fi

  MISMATCH_COUNT=0
  echo "Tunnel ready: $ASSIGNED_URL"

  FAIL_STREAK=0
  while kill -0 "$LT_PID" 2>/dev/null; do
    sleep 25
    if ! kill -0 "$LT_PID" 2>/dev/null; then
      break
    fi
    if curl -fsS --max-time 8 -H "Bypass-Tunnel-Reminder: true" "$ASSIGNED_URL/health" 2>/dev/null | grep -Eq '"status"[[:space:]]*:[[:space:]]*"ok"'; then
      FAIL_STREAK=0
    else
      FAIL_STREAK=$((FAIL_STREAK + 1))
      echo "[tunnel] Healthcheck failed ($FAIL_STREAK/2) for $ASSIGNED_URL"
      if [ "$FAIL_STREAK" -ge 2 ]; then
        echo "[tunnel] Healthcheck failed twice, restarting tunnel..."
        kill "$LT_PID" 2>/dev/null || true
        wait "$LT_PID" 2>/dev/null || true
        sleep 3
        break
      fi
    fi
  done
  sleep 2
done
