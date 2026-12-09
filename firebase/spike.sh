#!/usr/bin/env bash
# Spike: Google device flow -> Firebase Auth (signInWithIdp) -> RTDB read/write/rules/SSE/refresh.
# Same REST calls the apps will make. Prints PASS/FAIL per step, exits 1 on first FAIL.
# Never prints tokens or the client secret.
# Usage: bash firebase/spike.sh   (needs curl, jq; reads firebase/config.json + ~/.config/anime-seven/firebase.env)
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
CFG="$HERE/config.json"
ENV_FILE="${ANIME_SEVEN_FIREBASE_ENV:-$HOME/.config/anime-seven/firebase.env}"
# shellcheck disable=SC1090
source "$ENV_FILE"
: "${GOOGLE_TV_CLIENT_ID:?missing in $ENV_FILE}" "${GOOGLE_TV_CLIENT_SECRET:?missing in $ENV_FILE}"

API_KEY=$(jq -r .apiKey "$CFG")
DB=$(jq -r .databaseURL "$CFG")
TMP=$(mktemp -d)
SSE_PID=""
cleanup() { [ -n "$SSE_PID" ] && kill "$SSE_PID" 2>/dev/null || true; rm -rf "$TMP"; }
trap cleanup EXIT

pass() { echo "PASS $1"; }
fail() { echo "FAIL $1: $2"; exit 1; }

# req METHOD URL [BODY] [CONTENT_TYPE] -> sets CODE, body in $TMP/body
req() {
  local m=$1 url=$2 body=${3:-} ct=${4:-application/json}
  # bounded + retried so one network hiccup doesn't kill the run (first run died on curl exit 28)
  local c=(curl -s --connect-timeout 10 --max-time 30 --retry 3 --retry-all-errors -o "$TMP/body" -w '%{http_code}' -X "$m")
  if [ -n "$body" ]; then
    CODE=$("${c[@]}" -H "Content-Type: $ct" --data-binary "$body" "$url") || CODE=000
  else
    CODE=$("${c[@]}" "$url") || CODE=000
  fi
}
err() { jq -c '.error // .' "$TMP/body" 2>/dev/null | head -c 300 || head -c 300 "$TMP/body"; }
expect() { [ "$CODE" = "$2" ] && pass "$1" || fail "$1" "HTTP $CODE (want $2) $(err)"; }

FORM=application/x-www-form-urlencoded

# 1 device code
req POST https://oauth2.googleapis.com/device/code \
  "client_id=$GOOGLE_TV_CLIENT_ID&scope=openid%20email%20profile" $FORM
[ "$CODE" = 200 ] && jq -e '.device_code and .user_code and .verification_url' "$TMP/body" >/dev/null \
  || fail "1 device code" "HTTP $CODE $(err)"
DEVICE_CODE=$(jq -r .device_code "$TMP/body")
INTERVAL=$(jq -r '.interval // 5' "$TMP/body")
pass "1 device code"
echo
echo "  >>> On your phone open: $(jq -r .verification_url "$TMP/body")"
echo "  >>> Enter code:         $(jq -r .user_code "$TMP/body")"
echo

# 2 poll token
while :; do
  sleep "$INTERVAL"
  req POST https://oauth2.googleapis.com/token \
    "client_id=$GOOGLE_TV_CLIENT_ID&client_secret=$GOOGLE_TV_CLIENT_SECRET&device_code=$DEVICE_CODE&grant_type=urn:ietf:params:oauth:grant-type:device_code" $FORM
  [ "$CODE" = 000 ] && continue
  case "$(jq -r '.error // empty' "$TMP/body")" in
    authorization_pending) continue ;;
    slow_down) INTERVAL=$((INTERVAL + 5)); continue ;;
    "") break ;;
    *) fail "2 poll token" "HTTP $CODE $(err)" ;;
  esac
done
GOOGLE_ID_TOKEN=$(jq -r '.id_token // empty' "$TMP/body")
[ -n "$GOOGLE_ID_TOKEN" ] || fail "2 poll token" "no id_token"
pass "2 poll token"

# 3 signInWithIdp
req POST "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=$API_KEY" \
  "$(jq -nc --arg t "$GOOGLE_ID_TOKEN" '{postBody:("id_token="+$t+"&providerId=google.com"),requestUri:"http://localhost",returnSecureToken:true}')"
if [ "$CODE" != 200 ] || ! jq -e '.idToken and .refreshToken and .localId' "$TMP/body" >/dev/null; then
  fail "3 signInWithIdp" "HTTP $CODE $(err)  -> try: Firebase > Authentication > Google > Safelist client IDs, add the TV client ID"
fi
ID_TOKEN=$(jq -r .idToken "$TMP/body")
REFRESH=$(jq -r .refreshToken "$TMP/body")
U=$(jq -r .localId "$TMP/body")
pass "3 signInWithIdp (uid ${U:0:6}...)"

H="$DB/users/$U/history"
# 4 write
req PATCH "$H.json?auth=$ID_TOKEN" '{"__spike":{"title":"spike","ep":1,"pos":10,"updated":2000}}'
expect "4 write" 200
# 5 read
req GET "$H/__spike.json?auth=$ID_TOKEN"
[ "$CODE" = 200 ] && [ "$(jq -r .ep "$TMP/body")" = 1 ] && pass "5 read" || fail "5 read" "HTTP $CODE $(head -c 200 "$TMP/body")"

# 6 history rules
req PATCH "$H.json?auth=$ID_TOKEN" '{"__spike":{"title":"spike","ep":1,"pos":5,"updated":1000}}'
expect "6a older updated rejected" 401
req PATCH "$H.json?auth=$ID_TOKEN" '{"__spike":{"title":"spike","ep":2,"pos":20,"updated":3000}}'
expect "6b newer updated accepted" 200
req PATCH "$H.json?auth=$ID_TOKEN" '{"__spike":null}'
expect "6c delete accepted" 200
req PATCH "$H.json?auth=$ID_TOKEN" '{"__spike2":{"ep":1}}'
expect "6d record without updated on empty path" 200
req PATCH "$H.json?auth=$ID_TOKEN" '{"a%2Eb":{"ep":1,"updated":1}}'
expect "6e encoded key a%2Eb accepted" 200
req PATCH "$H.json?auth=$ID_TOKEN" '{"a.b":{"ep":1,"updated":1}}'
expect "6e raw key a.b rejected" 400

# 7 uid rules
req GET "$DB/users/someone-else.json?auth=$ID_TOKEN"
expect "7a other uid denied" 401
req GET "$DB/users/$U.json"
expect "7b no auth denied" 401

# 8 SSE + refresh
sse_wait() { # file pattern seconds
  local i; for ((i = 0; i < $3 * 10; i++)); do grep -q "$2" "$1" 2>/dev/null && return 0; sleep 0.1; done; return 1
}
curl -sN -H 'Accept: text/event-stream' "$H.json?auth=$ID_TOKEN" > "$TMP/sse1" & SSE_PID=$!
sse_wait "$TMP/sse1" '^event: put' 10 || fail "8a stream opens" "no initial put"
req PATCH "$H.json?auth=$ID_TOKEN" '{"__spike":{"title":"spike","ep":3,"pos":30,"updated":4000}}'
[ "$CODE" = 200 ] || fail "8a stream patch write" "HTTP $CODE $(err)"
sse_wait "$TMP/sse1" '^event: patch' 10 || [ "$(grep -c '^event: put' "$TMP/sse1")" -ge 2 ] \
  || fail "8a stream sees change" "no patch/put event in 10 s"
pass "8a stream sees change"
kill "$SSE_PID" 2>/dev/null || true; wait "$SSE_PID" 2>/dev/null || true; SSE_PID=""

req POST "https://securetoken.googleapis.com/v1/token?key=$API_KEY" "grant_type=refresh_token&refresh_token=$REFRESH" $FORM
NEW_TOKEN=$(jq -r '.id_token // empty' "$TMP/body")
[ "$CODE" = 200 ] && [ -n "$NEW_TOKEN" ] && pass "8b refresh token" || fail "8b refresh token" "HTTP $CODE $(err)"
ID_TOKEN=$NEW_TOKEN
curl -sN -H 'Accept: text/event-stream' "$H.json?auth=$ID_TOKEN" > "$TMP/sse2" & SSE_PID=$!
sse_wait "$TMP/sse2" '^event: put' 10 && pass "8c stream with new token" || fail "8c stream with new token" "$(head -c 200 "$TMP/sse2")"
kill "$SSE_PID" 2>/dev/null || true; wait "$SSE_PID" 2>/dev/null || true; SSE_PID=""

# 9 cleanup
req PATCH "$H.json?auth=$ID_TOKEN" '{"__spike":null,"__spike2":null,"a%2Eb":null}'
expect "9a cleanup write" 200
req GET "$DB/users/$U.json?auth=$ID_TOKEN"
[ "$CODE" = 200 ] && [ "$(cat "$TMP/body")" = null ] && pass "9b database empty" || fail "9b database empty" "$(head -c 200 "$TMP/body")"

echo
echo "ALL PASS"
