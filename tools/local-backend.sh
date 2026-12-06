#!/usr/bin/env bash
# Local SIVA API for the debug build (never test writes against prod).
# Needs the studenthub-pg container (docs/setup.md of ~/studenthub-platform) and the binaries in tools/bin
# (cd ~/studenthub-platform/backend && go build -o ~/siva-android/tools/bin/siva-server ./cmd/server, same for migrate, cafe-seed, social-seed).
# Every other switch the production site has on can be added from the caller: FEATURE_QUIZ=true FEATURE_MARKET=true tools/local-backend.sh
# The debug app reaches it through   adb -s emulator-5554 reverse tcp:8080 tcp:8090   (base URL http://127.0.0.1:8080).
# Email codes are printed to the server log (MAIL_DEV_LOG=true).
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
PLATFORM=${PLATFORM:-$HOME/studenthub-platform}
DB=${DATABASE_URL:-postgres://postgres:dev@127.0.0.1:54329/studenthub_mobile?sslmode=disable}
docker exec studenthub-pg psql -U postgres -tc "select 1 from pg_database where datname='studenthub_mobile'" | grep -q 1 \
  || docker exec studenthub-pg createdb -U postgres studenthub_mobile
cd "$PLATFORM/backend"
export DATABASE_URL=$DB MIGRATIONS_DIR="$PLATFORM/backend/migrations"
"$HERE/bin/siva-migrate"
CAFE_DEMO_SEED=dev "$HERE/bin/siva-cafe-seed" || true
docker exec -i studenthub-pg psql -U postgres -d studenthub_mobile -q < "$HERE/seed-local.sql" || true
# «Студент ағыны»: the curated channels and posts (idempotent)
[ -x "$HERE/bin/siva-social-seed" ] && "$HERE/bin/siva-social-seed" -file "$PLATFORM/backend/data/social_seed.json" || true
exec env FEATURE_CAFE=true FEATURE_CLUBS=true FEATURE_PRINT=true FEATURE_EVENTS=true FEATURE_SOCIAL_FEED=true SESSION_SECRET=local-dev-session-secret-at-least-32-chars MAIL_DEV_LOG=true CAFE_SHOW_DEMO=true \
  DATA_DIR="$PLATFORM/backend/internal/content/testdata/data" API_ADDR=${API_ADDR:-:8090} "$HERE/bin/siva-server"
