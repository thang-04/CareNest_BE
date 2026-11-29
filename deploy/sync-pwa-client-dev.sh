#!/usr/bin/env bash
set -euo pipefail

app_dir=/data/thangnd/CAPSTONE/CareNest_BE-dev
sync_dir="$app_dir/.incoming/pwa-client-sync"
test -f "$sync_dir/bootstrap.mjs"
test -f "$sync_dir/pwa-client.mjs"
test -f "$sync_dir/sync-pwa-client.mjs"
cd "$app_dir"

keycloak_container="$(docker ps -q \
  --filter label=com.docker.compose.project=carenest-be-dev \
  --filter label=com.docker.compose.service=keycloak)"
test -n "$keycloak_container"
if [[ "$keycloak_container" == *$'\n'* ]]; then
  echo 'Expected exactly one dev Keycloak container' >&2
  exit 1
fi
admin_user="$(docker inspect --format '{{range .Config.Env}}{{println .}}{{end}}' "$keycloak_container" | sed -n 's/^KC_BOOTSTRAP_ADMIN_USERNAME=//p')"
admin_password="$(docker inspect --format '{{range .Config.Env}}{{println .}}{{end}}' "$keycloak_container" | sed -n 's/^KC_BOOTSTRAP_ADMIN_PASSWORD=//p')"
test -n "$admin_user"
test -n "$admin_password"
export KC_BOOTSTRAP_ADMIN_USERNAME="$admin_user"
export KC_BOOTSTRAP_ADMIN_PASSWORD="$admin_password"

sync_client() {
  docker run --rm --network host --read-only --cap-drop ALL \
    --security-opt no-new-privileges \
    --env KC_BOOTSTRAP_ADMIN_USERNAME \
    --env KC_BOOTSTRAP_ADMIN_PASSWORD \
    --env KEYCLOAK_URL=http://127.0.0.1:18322 \
    --mount "type=bind,src=$sync_dir,dst=/sync,readonly" \
    --workdir /sync node:22-alpine node sync-pwa-client.mjs "$@"
}

# Preview từ chối client trùng khác cấu hình trước khi có thao tác ghi.
sync_client
sync_client --apply
sync_client
