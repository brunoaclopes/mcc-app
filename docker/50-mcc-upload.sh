#!/bin/sh
# Runs before nginx starts (after 40-mcc-index.sh). Starts the upload service in the background, as the owner of the
# recipe folder, writing straight into it (no git). nginx proxies /v1/ to it. Without MCC_TOKEN there is no upload
# service and the container is just the recipe server.
set -eu
SRC="${MCC_RECIPES:-/recipes}"
if [ -z "${MCC_TOKEN:-}${MCC_TOKEN_SHA256:-}" ]; then
  echo "mcc: MCC_TOKEN is not set: no upload service, only the recipe server"
  exit 0
fi
U="${MCC_UID:-1000}:${MCC_GID:-1000}"
# 40-mcc-index.sh may have created images/ as root; the upload service has to write there
if [ -d "$SRC/images" ] && [ "$(stat -c %u "$SRC/images")" = 0 ] && [ "${MCC_UID:-1000}" != 0 ]; then
  chown "$U" "$SRC/images" 2>/dev/null || true
fi
if ! su-exec "$U" sh -c "test -w '$SRC/recipes' && test -w '$SRC/images'"; then
  echo "mcc: WARNING: $SRC/recipes or $SRC/images is not writable by $U: uploads will fail." >&2
  echo "mcc:   set MCC_UID and MCC_GID to the owner of the folder (ls -ln), or fix its permissions" >&2
fi
export MCC_STORE=folder MCC_REPO_DIR="$SRC" MCC_TOOLS_DIR=/opt/mcc MCC_INDEX_FILE=/usr/share/nginx/html/index.json \
  MCC_BIND=127.0.0.1 MCC_PORT=8080 MCC_TRANSCRIPTS=0 MCC_DATA_DIR=/tmp HOME=/tmp
( while true; do su-exec "$U" python3 -u /app/app.py || true; echo "mcc: upload service stopped, restarting" >&2; sleep 5; done ) &
