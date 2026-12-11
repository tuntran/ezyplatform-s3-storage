#!/usr/bin/env bash
#
# End-to-end verification of the S3 Storage plugin against a running EzyPlatform
# (admin and web) and a MinIO server. It covers the Done means 1-8 of issue #1,
# plus the access rules (removed, restored and owner-only media) and the background
# retry of a move that failed while the storage was down.
#
# Every check sends real HTTP requests and prints one PASS, FAIL or SKIP line
# with the status codes and headers it observed. The script exits 1 when a check
# fails and 2 when it cannot start (missing token, MinIO down, ...).
# Tokens, passwords and presigned signatures are never printed.
#
# Configuration, all optional. Defaults point at the local test copy:
#   E2E_TEST_DIR          test EzyPlatform copy                  (/private/tmp/ezy-s3-test)
#   E2E_ADMIN_URL         admin base URL                         (http://127.0.0.1:9290)
#   E2E_WEB_URL           web base URL                           (http://127.0.0.1:8280)
#   E2E_EZY_HOME          EzyPlatform home, checked for upload/  (E2E_TEST_DIR/ezyplatform)
#   E2E_ADMIN_TOKEN_FILE  file holding the admin bearer token    (E2E_TEST_DIR/.admin-token)
#   E2E_ALICE_TOKEN_FILE  file holding alice's bearer token      (E2E_TEST_DIR/.user-token-alice)
#   E2E_BOB_TOKEN_FILE    file holding bob's bearer token        (E2E_TEST_DIR/.user-token-bob)
#   E2E_ADMIN_LOGIN_CMD   run once when the admin token is missing or rejected
#   E2E_USER_LOGIN_CMD    run once as "<cmd> <user>" when a user token is missing
#   E2E_SQL_CMD           mysql wrapper taking mysql options and -e (E2E_TEST_DIR/sql.sh).
#                         Without it the database checks are reported as SKIP.
#   E2E_MINIO_CONTAINER   docker container running MinIO         (s3-storage-minio)
#   E2E_S3_SECRET_KEY     S3 secret of the test copy, used only to prove it is never
#                         returned or stored in plain text                (minioadmin)
#   E2E_FIXTURE           PNG uploaded by the checks             (E2E_TEST_DIR/fixtures/a.png)
#
# The retry check stops the MinIO container for a few seconds and starts it again,
# then waits up to RETRY_TIMEOUT seconds for the admin scheduler (every 60 seconds).
# The public-read check replaces the test bucket policy with a whole-bucket public
# policy for a few seconds and restores the saved policy, also at exit.
#
# Requirements: bash, curl, python3 and docker. Raw object URLs are built as
# endpoint/bucket/key, which matches the path-style setting of the test copy.

set -o pipefail

TEST_DIR="${E2E_TEST_DIR:-/private/tmp/ezy-s3-test}"
ADMIN_URL="${E2E_ADMIN_URL:-http://127.0.0.1:9290}"
WEB_URL="${E2E_WEB_URL:-http://127.0.0.1:8280}"
EZY_HOME="${E2E_EZY_HOME:-$TEST_DIR/ezyplatform}"
ADMIN_TOKEN_FILE="${E2E_ADMIN_TOKEN_FILE:-$TEST_DIR/.admin-token}"
ALICE_TOKEN_FILE="${E2E_ALICE_TOKEN_FILE:-$TEST_DIR/.user-token-alice}"
BOB_TOKEN_FILE="${E2E_BOB_TOKEN_FILE:-$TEST_DIR/.user-token-bob}"
ADMIN_LOGIN_CMD="${E2E_ADMIN_LOGIN_CMD:-$TEST_DIR/admin-login.sh}"
USER_LOGIN_CMD="${E2E_USER_LOGIN_CMD:-$TEST_DIR/user-login.sh}"
SQL_CMD="${E2E_SQL_CMD:-$TEST_DIR/sql.sh}"
MINIO_CONTAINER="${E2E_MINIO_CONTAINER:-s3-storage-minio}"
S3_SECRET="${E2E_S3_SECRET_KEY:-minioadmin}"
FIXTURE="${E2E_FIXTURE:-$TEST_DIR/fixtures/a.png}"

EXPECTED_UPLOAD_KEYS="id name url originalName groupName uploadFrom type typeText mimeType ownerUserId ownerAdminId title caption alternativeText description fileSize publicMedia status createdAt updatedAt"
LOADER_KEY="ezyplatform_media_up_down_loader_name"
PLUGIN_LOADER="s3-storage"
PUBLIC_CACHE="public, max-age=31536000, immutable"
MIGRATION_TIMEOUT=300
RETRY_TIMEOUT=180
LOADER_WAIT=20

WORK=$(mktemp -d "${TMPDIR:-/tmp}/s3-e2e.XXXXXX") || exit 2
ADMIN_HDR="$WORK/admin.hdr"
ALICE_HDR="$WORK/alice.hdr"
BOB_HDR="$WORK/bob.hdr"
COOKIE_HDR="$WORK/cookie.hdr"
CREATED_IDS=""
PASS_COUNT=0
FAIL_COUNT=0
SKIP_COUNT=0
HTTP_CODE=000
REDIRECT_CODE=""
REDIRECT_LOC=""
REDIRECT_KEY=""
MOVED_KEY=""
UPLOAD_ID=""
UPLOAD_NAME=""
BUCKET=""
PREFIX=""
ENDPOINT=""
KEY_ROOT=""
FIXTURE_SIZE=""
FIXTURE_SHA=""
OLD_LOADER=""
LOADER_CHANGED=0
AUTH_OK=0
MINIO_STOPPED=0
POLICY_CHANGED=0
PENDING_COUNTS=""

pass() { PASS_COUNT=$((PASS_COUNT + 1)); printf 'PASS  %-34s %s\n' "$1" "$2"; }
fail() { FAIL_COUNT=$((FAIL_COUNT + 1)); printf 'FAIL  %-34s %s\n' "$1" "$2"; }
skip() { SKIP_COUNT=$((SKIP_COUNT + 1)); printf 'SKIP  %-34s %s\n' "$1" "$2"; }
verdict() { if [ "$2" = 1 ]; then pass "$1" "$3"; else fail "$1" "$3"; fi; }
section() { printf '\n== %s\n' "$1"; }
abort() { printf 'BLOCKED %s\n' "$*"; exit 2; }
yesno() { if [ "$1" = true ] || [ "$1" = 1 ]; then echo true; else echo false; fi; }
contains() { case "$1" in *"$2"*) return 0 ;; esac; return 1; }
key_is() { case "$1" in "${KEY_ROOT}$2/"*) return 0 ;; esac; return 1; }

# http METHOD URL OUT_PREFIX [curl args...]: sets HTTP_CODE; body in OUT_PREFIX.body, headers in OUT_PREFIX.hdr.
http() {
    local method="$1" url="$2" out="$3"
    shift 3
    HTTP_CODE=$(curl -sS --max-time 120 -X "$method" -D "$out.hdr" -o "$out.body" -w '%{http_code}' "$@" "$url" 2>"$out.err")
    [ -n "$HTTP_CODE" ] || HTTP_CODE=000
}

# header OUT_PREFIX NAME: last value of a response header, case-insensitive.
header() {
    python3 -I -c '
import sys
name = sys.argv[2].lower()
value = ""
for line in open(sys.argv[1], encoding="utf-8", errors="replace"):
    key, sep, rest = line.partition(":")
    if sep and key.strip().lower() == name:
        value = rest.strip()
print(value)
' "$1.hdr" "$2"
}

# json_get FILE EXPR: evaluates EXPR with the parsed JSON bound to d. Booleans print as true/false.
json_get() {
    python3 -I -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
v = eval(sys.argv[2], {"d": d})
print(json.dumps(v) if isinstance(v, (bool, type(None), int, float, list, dict)) else v)
' "$1" "$2" 2>/dev/null
}

# Object key of a URL under /BUCKET/. Prints nothing when the URL is not under the bucket.
key_of_url() {
    python3 -I -c '
import sys, urllib.parse
path = urllib.parse.unquote(urllib.parse.urlsplit(sys.argv[1]).path)
prefix = "/" + sys.argv[2] + "/"
print(path[len(prefix):] if path.startswith(prefix) else "")
' "$1" "$BUCKET"
}

# Keeps the URL path but hides the whole query string, so no credential or signature is printed.
safe_url() {
    python3 -I -c '
import re, sys
url = sys.argv[1]
if "?" not in url:
    print(url)
else:
    base, query = url.split("?", 1)
    signed = "X-Amz-Signature=" in query
    print(base + "?" + ("X-Amz-Signature=[redacted]&..." if signed else "..."))
' "$1"
}

sha256_of() {
    python3 -I -c 'import hashlib, sys; print(hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest())' "$1"
}

file_size() {
    python3 -I -c 'import os, sys; print(os.path.getsize(sys.argv[1]))' "$1"
}

# MinIO is queried inside its container, so the credentials never leave the container.
minio_stat() {
    docker exec "$MINIO_CONTAINER" sh -c \
        'MC_HOST_e2e="http://${MINIO_ROOT_USER}:${MINIO_ROOT_PASSWORD}@127.0.0.1:9000" mc stat --json "e2e/$1/$2"' \
        sh "$BUCKET" "$1" 2>/dev/null
}

# minio_size KEY: size of the object, or nothing when the object does not exist.
minio_size() {
    minio_stat "$1" | python3 -I -c 'import json, sys; print(json.load(sys.stdin)["size"])' 2>/dev/null
}

have_sql() { [ -x "$SQL_CMD" ]; }

raw_url() { printf '%s/%s/%s' "${ENDPOINT%/}" "$BUCKET" "$1"; }

# current_key ID NAME: stored object key of a media, from the database when possible,
# otherwise from the admin redirect (which can itself trigger a move).
current_key() {
    if have_sql; then
        sql "SELECT text_value FROM ezy_unique_data WHERE data_type='ezy_medias' AND data_id=$1 AND unique_key='s3_storage_object_key'"
    else
        fetch_redirect "$ADMIN_URL" "$2" "$WORK/current-key" "$ADMIN_HDR"
        printf '%s\n' "$REDIRECT_KEY"
    fi
}

# update_body MEDIA_JSON OWNER_ONLY OUT: media update body that keeps the media's own text fields.
update_body() {
    python3 -I -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
body = {k: d.get(k) or "" for k in ["alternativeText", "title", "caption", "description"]}
body["groupName"] = d.get("groupName")
body["notPublic"] = False
body["accessToOwnerOnly"] = sys.argv[2] == "true"
json.dump(body, open(sys.argv[3], "w", encoding="utf-8"))
' "$1" "$2" "$3"
}

# minio_mc ARGS...: runs mc inside the MinIO container with alias e2e; stdin is passed through.
minio_mc() {
    docker exec -i "$MINIO_CONTAINER" sh -c \
        'MC_HOST_e2e="http://${MINIO_ROOT_USER}:${MINIO_ROOT_PASSWORD}@127.0.0.1:9000" mc "$@"' \
        sh "$@"
}

restore_policy() {
    docker exec -i "$MINIO_CONTAINER" sh -c 'cat > /tmp/e2e-saved-policy.json' \
        < "$WORK/saved-policy.json" || return 1
    minio_mc anonymous set-json /tmp/e2e-saved-policy.json "e2e/$BUCKET" >/dev/null 2>&1 \
        && POLICY_CHANGED=0
}

# pending_counts OUT: GET /settings/pending; sets HTTP_CODE and PENDING_COUNTS="media objects failing".
pending_counts() {
    http GET "$ADMIN_URL/s3-storage/api/v1/settings/pending" "$1" -H "@$ADMIN_HDR"
    PENDING_COUNTS=$(json_get "$1.body" \
        "'%s %s %s' % (d['pendingMedia'], d['pendingObjects'], d['failing'])")
}

pending_rows() {
    sql "SELECT COUNT(*) FROM ezy_unique_data WHERE data_type='s3_storage_pending_media' AND data_id=$1"
}

minio_live() {
    [ "$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "${ENDPOINT%/}/minio/health/live")" = 200 ]
}

start_minio() {
    local deadline
    docker start "$MINIO_CONTAINER" >/dev/null 2>&1
    deadline=$(($(date +%s) + 60))
    until minio_live || [ "$(date +%s)" -ge "$deadline" ]; do sleep 1; done
    MINIO_STOPPED=0
}

sql() { "$SQL_CMD" -N -B -e "$1" 2>/dev/null | tr -d '\r'; }

# write_auth TOKEN_FILE HEADER_FILE TEMPLATE: writes "<template><token>" into a header file readable only by the owner.
write_auth() {
    local token
    token=$(tr -d ' \r\n' 2>/dev/null < "$1")
    printf '%s%s\n' "$3" "$token" > "$2"
    chmod 600 "$2"
}

token_present() { [ -n "$(cut -d' ' -f3 "$1")" ]; }

# run_login CMD [USER]: runs an optional login helper; its output is discarded so no token is printed.
run_login() {
    [ -x "$1" ] || return 0
    if [ -n "$2" ]; then
        "$1" "$2" >/dev/null 2>&1
    else
        "$1" >/dev/null 2>&1
    fi
}

probe_ok() { # URL AUTH_HEADER_FILE
    http GET "$1" "$WORK/probe" -H "@$2"
    [ "$HTTP_CODE" = 200 ]
}

ensure_auth() {
    write_auth "$ADMIN_TOKEN_FILE" "$ADMIN_HDR" "Authorization: Bearer "
    if ! probe_ok "$ADMIN_URL/s3-storage/api/v1/settings" "$ADMIN_HDR"; then
        run_login "$ADMIN_LOGIN_CMD"
        write_auth "$ADMIN_TOKEN_FILE" "$ADMIN_HDR" "Authorization: Bearer "
        probe_ok "$ADMIN_URL/s3-storage/api/v1/settings" "$ADMIN_HDR" || abort "admin token is missing or rejected"
    fi
    write_auth "$ALICE_TOKEN_FILE" "$ALICE_HDR" "Authorization: Bearer "
    if ! token_present "$ALICE_HDR"; then
        run_login "$USER_LOGIN_CMD" alice
        write_auth "$ALICE_TOKEN_FILE" "$ALICE_HDR" "Authorization: Bearer "
    fi
    write_auth "$BOB_TOKEN_FILE" "$BOB_HDR" "Authorization: Bearer "
    if ! token_present "$BOB_HDR"; then
        run_login "$USER_LOGIN_CMD" bob
        write_auth "$BOB_TOKEN_FILE" "$BOB_HDR" "Authorization: Bearer "
    fi
    write_auth "$ADMIN_TOKEN_FILE" "$COOKIE_HDR" "Cookie: adminAccessToken="
}

preflight() {
    command -v curl >/dev/null && command -v python3 >/dev/null && command -v docker >/dev/null \
        || abort "curl, python3 and docker are required"
    [ -f "$FIXTURE" ] || abort "fixture not found: $FIXTURE"
    docker inspect -f '{{.State.Running}}' "$MINIO_CONTAINER" 2>/dev/null | grep -q true \
        || abort "MinIO container $MINIO_CONTAINER is not running"
    FIXTURE_SIZE=$(file_size "$FIXTURE")
    FIXTURE_SHA=$(sha256_of "$FIXTURE")
    ensure_auth
    AUTH_OK=1
}

load_settings() {
    http GET "$ADMIN_URL/s3-storage/api/v1/settings" "$WORK/settings" -H "@$ADMIN_HDR"
    [ "$HTTP_CODE" = 200 ] || abort "cannot read plugin settings (HTTP $HTTP_CODE)"
    if [ "$(json_get "$WORK/settings.body" "d['active']")" != true ]; then
        http POST "$ADMIN_URL/s3-storage/api/v1/settings/enable" "$WORK/enable-setup" -H "@$ADMIN_HDR"
        [ "$HTTP_CODE" = 200 ] || abort "plugin is disabled and cannot be enabled (HTTP $HTTP_CODE)"
        http GET "$ADMIN_URL/s3-storage/api/v1/settings" "$WORK/settings" -H "@$ADMIN_HDR"
    fi
    BUCKET=$(json_get "$WORK/settings.body" "d['bucket']")
    PREFIX=$(json_get "$WORK/settings.body" "d['prefix']")
    ENDPOINT=$(json_get "$WORK/settings.body" "d['endpoint']")
    [ -n "$BUCKET" ] || abort "settings have no bucket"
    KEY_ROOT=""
    [ -n "$PREFIX" ] && KEY_ROOT="$PREFIX/"
}

# media_upload LABEL BASE_URL AUTH_FILE NOT_PUBLIC UPLOAD_FROM OUT_PREFIX
# Uploads the fixture and checks the response against the core key set. Sets UPLOAD_ID and UPLOAD_NAME.
media_upload() {
    local label="$1" base="$2" auth="$3" not_public="$4" from="$5" out="$6"
    local ok=1 keys public_expected
    http POST "$base/api/v1/media/add" "$out" -H "@$auth" \
        -F "file=@$FIXTURE;type=image/png" --form-string avatar=false --form-string "notPublic=$not_public"
    [ "$HTTP_CODE" = 200 ] || ok=0
    keys=$(json_get "$out.body" "sorted(d.keys()) == sorted('$EXPECTED_UPLOAD_KEYS'.split())")
    [ "$keys" = true ] || ok=0
    UPLOAD_ID=$(json_get "$out.body" "d['id']")
    UPLOAD_NAME=$(json_get "$out.body" "d['name']")
    [ -n "$UPLOAD_ID" ] && CREATED_IDS="$CREATED_IDS $UPLOAD_ID"
    [ "$(json_get "$out.body" "d['uploadFrom']")" = "$from" ] || ok=0
    if [ "$not_public" = true ]; then public_expected=false; else public_expected=true; fi
    [ "$(json_get "$out.body" "d['publicMedia']")" = "$public_expected" ] || ok=0
    [ "$(json_get "$out.body" "d['fileSize']")" = "$FIXTURE_SIZE" ] || ok=0
    [ "$(json_get "$out.body" "d['mimeType']")" = image/png ] || ok=0
    [ "$(json_get "$out.body" "d['status']")" = ADDED ] || ok=0
    verdict "$label" "$ok" "status=$HTTP_CODE keysMatchCore=$keys uploadFrom=$(json_get "$out.body" "d['uploadFrom']") publicMedia=$(json_get "$out.body" "d['publicMedia']") fileSize=$(json_get "$out.body" "d['fileSize']") id=$UPLOAD_ID"
}

# fetch_redirect BASE_URL NAME OUT_PREFIX [AUTH_FILE]: sets REDIRECT_CODE, REDIRECT_LOC and REDIRECT_KEY.
fetch_redirect() {
    local base="$1" name="$2" out="$3" auth="$4"
    if [ -n "$auth" ]; then
        http GET "$base/api/v1/media/$name" "$out" -H "@$auth"
    else
        http GET "$base/api/v1/media/$name" "$out"
    fi
    REDIRECT_CODE="$HTTP_CODE"
    REDIRECT_LOC=$(header "$out" Location)
    REDIRECT_KEY=""
    [ -n "$REDIRECT_LOC" ] && REDIRECT_KEY=$(key_of_url "$REDIRECT_LOC")
}

# check_object_bytes ID URL EXPECTED_CACHE_CONTROL: fetches URL without credentials and compares bytes with the fixture.
check_object_bytes() {
    local id="$1" url="$2" expect_cc="$3" ok=1 cc ct sha
    http GET "$url" "$WORK/$id"
    cc=$(header "$WORK/$id" Cache-Control)
    ct=$(header "$WORK/$id" Content-Type)
    sha=$(sha256_of "$WORK/$id.body")
    [ "$HTTP_CODE" = 200 ] || ok=0
    [ "$ct" = image/png ] || ok=0
    [ "$sha" = "$FIXTURE_SHA" ] || ok=0
    if [ -n "$expect_cc" ]; then [ "$cc" = "$expect_cc" ] || ok=0; fi
    verdict "$id" "$ok" "status=$HTTP_CODE contentType=$ct cacheControl=\"$cc\" bodyMatchesFixture=$(yesno "$([ "$sha" = "$FIXTURE_SHA" ] && echo true)")"
}

# public_flow TAG NAME [ADMIN_AUTH_FILE]: the public URL from admin and anonymous web must agree, then serve the bytes.
public_flow() {
    local tag="$1" name="$2" auth="$3" loc="" ok cc
    if [ -n "$auth" ]; then
        fetch_redirect "$ADMIN_URL" "$name" "$WORK/$tag-admin" "$auth"
        loc="$REDIRECT_LOC"
        cc=$(header "$WORK/$tag-admin" Cache-Control)
        ok=1; [ "$REDIRECT_CODE" = 302 ] || ok=0; key_is "$REDIRECT_KEY" public || ok=0; contains "$cc" public || ok=0
        verdict "DM2.$tag.admin-redirect" "$ok" "status=$REDIRECT_CODE location=$(safe_url "$loc") cacheControl=\"$cc\""
    fi
    fetch_redirect "$WEB_URL" "$name" "$WORK/$tag-web"
    cc=$(header "$WORK/$tag-web" Cache-Control)
    ok=1; [ "$REDIRECT_CODE" = 302 ] || ok=0; key_is "$REDIRECT_KEY" public || ok=0; contains "$cc" public || ok=0
    same=n/a
    if [ -n "$loc" ]; then
        same=$(yesno "$([ "$REDIRECT_LOC" = "$loc" ] && echo true)")
        [ "$same" = true ] || ok=0
    fi
    verdict "DM2.$tag.anonymous-redirect" "$ok" "status=$REDIRECT_CODE sameLocationAsAdmin=$same cacheControl=\"$cc\""
    check_object_bytes "DM2.$tag.public-object" "$REDIRECT_LOC" "$PUBLIC_CACHE"
}

# check_moved LABEL NAME VISIBILITY OLD_KEY BASE_URL AUTH_FILE PUT_CODE: after a visibility switch the object must
# sit under the new folder with the right size, and the old key must be gone. Sets MOVED_KEY.
check_moved() {
    local label="$1" name="$2" vis="$3" old="$4" base="$5" auth="$6" put_code="$7"
    local ok=1 new size oldsize
    fetch_redirect "$base" "$name" "$WORK/$label" "$auth"
    new="$REDIRECT_KEY"
    size=""
    [ -n "$new" ] && size=$(minio_size "$new")
    oldsize=$(minio_size "$old")
    [ "$put_code" = 204 ] || ok=0
    key_is "$new" "$vis" || ok=0
    [ "$size" = "$FIXTURE_SIZE" ] || ok=0
    [ -z "$oldsize" ] || ok=0
    [ "$new" != "$old" ] || ok=0
    verdict "$label" "$ok" "put=$put_code redirect=$REDIRECT_CODE newKeyUnder=$vis/ newObjectSize=${size:-missing} oldObjectGone=$(yesno "$([ -z "$oldsize" ] && echo true)")"
    MOVED_KEY="$new"
}

section_dm1() {
    section "DM1 upload from admin and web stores the object in S3, not in upload/"
    sleep 1
    touch "$WORK/upload-marker"
    media_upload DM1.admin-upload "$ADMIN_URL" "$ADMIN_HDR" false ADMIN "$WORK/dm1-admin"
    local admin_id="$UPLOAD_ID" admin_name="$UPLOAD_NAME" admin_key="" size="" ok=1
    fetch_redirect "$ADMIN_URL" "$admin_name" "$WORK/dm1-admin-key" "$ADMIN_HDR"
    admin_key="$REDIRECT_KEY"
    [ -n "$admin_key" ] && size=$(minio_size "$admin_key")
    key_is "$admin_key" public || ok=0
    [ "$size" = "$FIXTURE_SIZE" ] || ok=0
    verdict DM1.admin-object-in-s3 "$ok" "keyUnderPublic=$(yesno "$(key_is "$admin_key" public && echo true)") objectSize=${size:-missing}"

    media_upload DM1.web-upload "$WEB_URL" "$ALICE_HDR" false USER "$WORK/dm1-web"
    local web_id="$UPLOAD_ID" web_name="$UPLOAD_NAME" web_key=""
    fetch_redirect "$WEB_URL" "$web_name" "$WORK/dm1-web-key"
    web_key="$REDIRECT_KEY"
    size=""
    [ -n "$web_key" ] && size=$(minio_size "$web_key")
    ok=1
    key_is "$web_key" public || ok=0
    [ "$size" = "$FIXTURE_SIZE" ] || ok=0
    verdict DM1.web-object-in-s3 "$ok" "keyUnderPublic=$(yesno "$(key_is "$web_key" public && echo true)") objectSize=${size:-missing}"

    if [ -d "$EZY_HOME/upload" ]; then
        local new_files
        new_files=$(find "$EZY_HOME/upload" -newer "$WORK/upload-marker" -type f 2>/dev/null | wc -l | tr -d ' ')
        ok=1; [ "$new_files" = 0 ] || ok=0
        verdict DM1.no-new-local-files "$ok" "newFilesUnderUpload=$new_files"
    else
        fail DM1.no-new-local-files "upload folder not found: $EZY_HOME/upload"
    fi

    if have_sql; then
        local pair id rest from key row meta
        ok=1
        for pair in "$admin_id:ADMIN:$admin_key" "$web_id:USER:$web_key"; do
            id="${pair%%:*}"
            rest="${pair#*:}"
            from="${rest%%:*}"
            key="${rest#*:}"
            row=$(sql "SELECT CONCAT_WS('|', upload_from, public_media, mime_type, file_size, status) FROM ezy_medias WHERE id=$id")
            meta=$(sql "SELECT text_value FROM ezy_unique_data WHERE data_type='ezy_medias' AND data_id=$id AND unique_key='s3_storage_object_key'")
            [ "$row" = "$from|1|image/png|$FIXTURE_SIZE|ADDED" ] || ok=0
            [ -n "$key" ] && [ "$meta" = "$key" ] || ok=0
        done
        verdict DM1.media-row-and-key-meta "$ok" "ezy_medias row (upload_from|public|mime|size|status) and s3_storage_object_key equal the expected values for admin and web"
    else
        skip DM1.media-row-and-key-meta "no SQL command (E2E_SQL_CMD)"
    fi
    DM1_ADMIN_ID="$admin_id"
    DM1_ADMIN_NAME="$admin_name"
    DM1_ADMIN_KEY="$admin_key"
    DM1_WEB_ID="$web_id"
    DM1_WEB_NAME="$web_name"
    DM1_WEB_KEY="$web_key"
}

section_dm2() {
    section "DM2 public file: 302 to the public URL, then 200 without credentials"
    public_flow admin-media "$DM1_ADMIN_NAME" "$ADMIN_HDR"
    public_flow web-media "$DM1_WEB_NAME" ""
}

section_dm3() {
    section "DM3 private file: signed redirect for the owner, 404 for others, 403 for the raw object"
    media_upload DM3.private-upload "$ADMIN_URL" "$ADMIN_HDR" true ADMIN "$WORK/dm3-upload"
    local name="$UPLOAD_NAME" cc ok=1 key
    fetch_redirect "$ADMIN_URL" "$name" "$WORK/dm3-owner" "$ADMIN_HDR"
    key="$REDIRECT_KEY"
    cc=$(header "$WORK/dm3-owner" Cache-Control)
    key_is "$key" private || ok=0
    [ "$REDIRECT_CODE" = 302 ] || ok=0
    contains "$REDIRECT_LOC" "X-Amz-Signature=" || ok=0
    contains "$cc" no-store || ok=0
    verdict DM3.owner-redirect "$ok" "status=$REDIRECT_CODE location=$(safe_url "$REDIRECT_LOC") cacheControl=\"$cc\" keyUnderPrivate=$(yesno "$(key_is "$key" private && echo true)")"
    local expires configured
    expires=$(python3 -I -c 'import sys, urllib.parse as p; print(p.parse_qs(p.urlsplit(sys.argv[1]).query).get("X-Amz-Expires", [""])[0])' "$REDIRECT_LOC" 2>/dev/null)
    configured=$(json_get "$WORK/settings.body" "d['presignExpirySeconds']")
    ok=1; [ -n "$expires" ] && [ "$expires" = "$configured" ] || ok=0
    verdict DM3.presign-expiry-matches-setting "$ok" "X-Amz-Expires=$expires settingPresignExpirySeconds=$configured"
    check_object_bytes DM3.owner-signed-object "$REDIRECT_LOC" ""

    http GET "$WEB_URL/api/v1/media/$name" "$WORK/dm3-anon"
    ok=1; [ "$HTTP_CODE" = 404 ] || ok=0
    verdict DM3.anonymous-denied "$ok" "status=$HTTP_CODE"

    http GET "$WEB_URL/api/v1/media/$name" "$WORK/dm3-bob" -H "@$BOB_HDR"
    ok=1; [ "$HTTP_CODE" = 404 ] || ok=0
    verdict DM3.other-user-denied "$ok" "bob status=$HTTP_CODE"

    http GET "${ENDPOINT%/}/$BUCKET/$key" "$WORK/dm3-raw"
    ok=1; [ "$HTTP_CODE" = 403 ] || ok=0
    verdict DM3.raw-object-denied "$ok" "unsigned object URL status=$HTTP_CODE"
}

section_dm4() {
    section "DM4 public and private switches move the key; replace changes the key"
    local old new_key replaced_name size_old size_new

    http PUT "$ADMIN_URL/api/v1/media/$DM1_ADMIN_NAME/unpublic" "$WORK/dm4-a1" -H "@$ADMIN_HDR"
    local put_a1="$HTTP_CODE"
    check_moved DM4.admin-public-to-private "$DM1_ADMIN_NAME" private "$DM1_ADMIN_KEY" "$ADMIN_URL" "$ADMIN_HDR" "$put_a1"
    local private_key="$MOVED_KEY" hidden
    http GET "$WEB_URL/api/v1/media/$DM1_ADMIN_NAME" "$WORK/dm4-a1-anon"
    hidden="$HTTP_CODE"
    ok=1; [ "$hidden" = 404 ] || ok=0
    verdict DM4.private-not-served-anonymously "$ok" "anonymous web GET after unpublic status=$hidden"

    http PUT "$ADMIN_URL/api/v1/media/$DM1_ADMIN_NAME/public" "$WORK/dm4-a2" -H "@$ADMIN_HDR"
    local put_a2="$HTTP_CODE"
    check_moved DM4.admin-private-to-public "$DM1_ADMIN_NAME" public "$private_key" "$ADMIN_URL" "$ADMIN_HDR" "$put_a2"
    DM1_ADMIN_KEY="$MOVED_KEY"

    http PUT "$WEB_URL/api/v1/media/$DM1_WEB_NAME/unpublic" "$WORK/dm4-w1" -H "@$ALICE_HDR"
    local put_w1="$HTTP_CODE"
    check_moved DM4.web-public-to-private "$DM1_WEB_NAME" private "$DM1_WEB_KEY" "$WEB_URL" "$ALICE_HDR" "$put_w1"
    local web_private_key="$MOVED_KEY"

    http PUT "$WEB_URL/api/v1/media/$DM1_WEB_NAME/public" "$WORK/dm4-w2" -H "@$ALICE_HDR"
    local put_w2="$HTTP_CODE"
    check_moved DM4.web-private-to-public "$DM1_WEB_NAME" public "$web_private_key" "$WEB_URL" "$ALICE_HDR" "$put_w2"
    DM1_WEB_KEY="$MOVED_KEY"

    old="$DM1_ADMIN_KEY"
    http POST "$ADMIN_URL/api/v1/media/$DM1_ADMIN_ID/replace" "$WORK/dm4-replace" -H "@$ADMIN_HDR" \
        -F "file=@$FIXTURE;type=image/png"
    local code_r="$HTTP_CODE"
    replaced_name=$(json_get "$WORK/dm4-replace.body" "d['name']")
    fetch_redirect "$WEB_URL" "$DM1_ADMIN_NAME" "$WORK/dm4-replace-web"
    new_key="$REDIRECT_KEY"
    size_old=$(minio_size "$old")
    size_new=""
    [ -n "$new_key" ] && size_new=$(minio_size "$new_key")
    ok=1
    [ "$code_r" = 200 ] || ok=0
    [ "$replaced_name" = "$DM1_ADMIN_NAME" ] || ok=0
    [ -n "$new_key" ] && [ "$new_key" != "$old" ] || ok=0
    [ -z "$size_old" ] || ok=0
    [ "$size_new" = "$FIXTURE_SIZE" ] || ok=0
    [ "$REDIRECT_CODE" = 302 ] || ok=0
    verdict DM4.replace-changes-key "$ok" "replace=$code_r sameName=$(yesno "$([ "$replaced_name" = "$DM1_ADMIN_NAME" ] && echo true)") keyChanged=$(yesno "$([ "$new_key" != "$old" ] && echo true)") oldObjectGone=$(yesno "$([ -z "$size_old" ] && echo true)") publicRedirect=$REDIRECT_CODE"
    check_object_bytes DM4.replace-new-object-bytes "$REDIRECT_LOC" "$PUBLIC_CACHE"
    DM1_ADMIN_KEY="$new_key"
}

section_dm5() {
    section "DM5 delete removes the object and the media row"
    media_upload DM5.upload "$ADMIN_URL" "$ADMIN_HDR" false ADMIN "$WORK/dm5-upload"
    local id="$UPLOAD_ID" name="$UPLOAD_NAME" key status1="" size ok=1 rows metas
    fetch_redirect "$ADMIN_URL" "$name" "$WORK/dm5-key" "$ADMIN_HDR"
    key="$REDIRECT_KEY"

    http DELETE "$ADMIN_URL/api/v1/media/$id" "$WORK/dm5-del1" -H "@$ADMIN_HDR"
    local code1="$HTTP_CODE"
    if have_sql; then status1=$(sql "SELECT status FROM ezy_medias WHERE id=$id"); fi
    http DELETE "$ADMIN_URL/api/v1/media/$id" "$WORK/dm5-del2" -H "@$ADMIN_HDR"
    local code2="$HTTP_CODE"

    size=$(minio_size "$key")
    [ "$code1" = 204 ] || ok=0
    [ -z "$size" ] || ok=0
    verdict DM5.delete-removes-object "$ok" "delete1=$code1 statusAfterDelete1=${status1:-unknown} delete2=$code2 objectGone=$(yesno "$([ -z "$size" ] && echo true)")"

    if have_sql; then
        rows=$(sql "SELECT COUNT(*) FROM ezy_medias WHERE id=$id")
        metas=$(sql "SELECT COUNT(*) FROM ezy_unique_data WHERE data_type='ezy_medias' AND data_id=$id")
        ok=1; [ "$rows" = 0 ] || ok=0; [ "$metas" = 0 ] || ok=0
        verdict DM5.delete-removes-row "$ok" "ezy_medias rows=$rows, ezy_unique_data rows=$metas for the media"
    else
        skip DM5.delete-removes-row "no SQL command (E2E_SQL_CMD)"
    fi
}

section_access() {
    section "ACC restricted media stay out of public/: removed, restored, owner-only"
    media_upload ACC.upload "$ADMIN_URL" "$ADMIN_HDR" false ADMIN "$WORK/acc-upload"
    local id="$UPLOAD_ID" name="$UPLOAD_NAME" public_key key code old_raw new_raw anon ok cc
    public_key=$(current_key "$id" "$name")

    http DELETE "$ADMIN_URL/api/v1/media/$id" "$WORK/acc-del1" -H "@$ADMIN_HDR"
    code="$HTTP_CODE"
    key=$(current_key "$id" "$name")
    http GET "$(raw_url "$public_key")" "$WORK/acc-del1-old"
    old_raw="$HTTP_CODE"
    http GET "$(raw_url "$key")" "$WORK/acc-del1-new"
    new_raw="$HTTP_CODE"
    ok=1
    [ "$code" = 204 ] || ok=0
    key_is "$key" private || ok=0
    [ "$(minio_size "$key")" = "$FIXTURE_SIZE" ] || ok=0
    [ -z "$(minio_size "$public_key")" ] || ok=0
    [ "$old_raw" != 200 ] || ok=0
    [ "$new_raw" = 403 ] || ok=0
    verdict ACC.removed-moves-to-private "$ok" "delete1=$code keyUnderPrivate=$(yesno "$(key_is "$key" private && echo true)") oldPublicUrl=$old_raw newKeyUnsigned=$new_raw"

    http GET "$WEB_URL/api/v1/media/$name" "$WORK/acc-removed-anon"
    anon="$HTTP_CODE"
    fetch_redirect "$ADMIN_URL" "$name" "$WORK/acc-removed-admin" "$ADMIN_HDR"
    cc=$(header "$WORK/acc-removed-admin" Cache-Control)
    ok=1
    [ "$anon" = 404 ] || ok=0
    [ "$REDIRECT_CODE" = 302 ] || ok=0
    key_is "$REDIRECT_KEY" private || ok=0
    contains "$REDIRECT_LOC" "X-Amz-Signature=" || ok=0
    contains "$cc" no-store || ok=0
    verdict ACC.removed-served-signed-only "$ok" "anonymous=$anon admin=$REDIRECT_CODE location=$(safe_url "$REDIRECT_LOC") cacheControl=\"$cc\""

    http PUT "$ADMIN_URL/api/v1/media/$id/restore" "$WORK/acc-restore" -H "@$ADMIN_HDR"
    code="$HTTP_CODE"
    fetch_redirect "$WEB_URL" "$name" "$WORK/acc-restored-anon"
    ok=1
    [ "$code" = 204 ] || ok=0
    [ "$REDIRECT_CODE" = 302 ] || ok=0
    key_is "$REDIRECT_KEY" public || ok=0
    [ -z "$(minio_size "$key")" ] || ok=0
    verdict ACC.restored-moves-to-public "$ok" "restore=$code anonymous=$REDIRECT_CODE keyUnderPublic=$(yesno "$(key_is "$REDIRECT_KEY" public && echo true)") privateObjectGone=$(yesno "$([ -z "$(minio_size "$key")" ] && echo true)")"
    check_object_bytes ACC.restored-public-object "$REDIRECT_LOC" "$PUBLIC_CACHE"
    public_key="$REDIRECT_KEY"

    update_body "$WORK/acc-upload.body" true "$WORK/acc-owner-on.json"
    http PUT "$ADMIN_URL/api/v1/media/$id" "$WORK/acc-owner-on" -H "@$ADMIN_HDR" \
        -H "Content-Type: application/json" --data-binary "@$WORK/acc-owner-on.json"
    code="$HTTP_CODE"
    http GET "$WEB_URL/api/v1/media/$name" "$WORK/acc-owner-anon"
    anon="$HTTP_CODE"
    key=$(current_key "$id" "$name")
    http GET "$(raw_url "$key")" "$WORK/acc-owner-raw"
    new_raw="$HTTP_CODE"
    ok=1
    [ "$code" = 204 ] || ok=0
    [ "$anon" = 404 ] || ok=0
    key_is "$key" private || ok=0
    [ -z "$(minio_size "$public_key")" ] || ok=0
    [ "$new_raw" = 403 ] || ok=0
    verdict ACC.owner-only-moves-to-private "$ok" "update=$code anonymous=$anon keyUnderPrivate=$(yesno "$(key_is "$key" private && echo true)") oldPublicObjectGone=$(yesno "$([ -z "$(minio_size "$public_key")" ] && echo true)") unsigned=$new_raw"

    fetch_redirect "$ADMIN_URL" "$name" "$WORK/acc-owner-admin" "$ADMIN_HDR"
    ok=1
    [ "$REDIRECT_CODE" = 302 ] || ok=0
    key_is "$REDIRECT_KEY" private || ok=0
    contains "$REDIRECT_LOC" "X-Amz-Signature=" || ok=0
    verdict ACC.owner-only-owner-signed "$ok" "owner=$REDIRECT_CODE location=$(safe_url "$REDIRECT_LOC")"

    if ! have_sql; then
        skip ACC.flag-without-event "no SQL command (E2E_SQL_CMD)"
        return
    fi
    update_body "$WORK/acc-upload.body" false "$WORK/acc-owner-off.json"
    http PUT "$ADMIN_URL/api/v1/media/$id" "$WORK/acc-owner-off" -H "@$ADMIN_HDR" \
        -H "Content-Type: application/json" --data-binary "@$WORK/acc-owner-off.json"
    code="$HTTP_CODE"
    public_key=$(current_key "$id" "$name")
    ok=1; [ "$code" = 204 ] || ok=0; key_is "$public_key" public || ok=0
    verdict ACC.owner-only-cleared-moves-to-public "$ok" "update=$code keyUnderPublic=$(yesno "$(key_is "$public_key" public && echo true)")"

    sql "UPDATE ezy_data_meta SET meta_value='true' WHERE data_type='ezy_medias' AND data_id=$id AND meta_key='access_to_owner_only'" >/dev/null
    http GET "$WEB_URL/api/v1/media/$name" "$WORK/acc-flag-anon"
    anon="$HTTP_CODE"
    fetch_redirect "$ADMIN_URL" "$name" "$WORK/acc-flag-admin" "$ADMIN_HDR"
    key=$(current_key "$id" "$name")
    ok=1
    [ "$anon" = 404 ] || ok=0
    [ "$REDIRECT_CODE" = 302 ] || ok=0
    key_is "$REDIRECT_KEY" private || ok=0
    contains "$REDIRECT_LOC" "X-Amz-Signature=" || ok=0
    key_is "$key" private || ok=0
    [ -z "$(minio_size "$public_key")" ] || ok=0
    verdict ACC.flag-without-event-fixed-on-download "$ok" "flag set in the database (no event): anonymous=$anon owner=$REDIRECT_CODE redirectKeyUnderPrivate=$(yesno "$(key_is "$REDIRECT_KEY" private && echo true)") storedKeyUnderPrivate=$(yesno "$(key_is "$key" private && echo true)") oldPublicObjectGone=$(yesno "$([ -z "$(minio_size "$public_key")" ] && echo true)")"
}

section_retry() {
    section "RETRY a move that failed while S3 was down is retried in the background"
    if ! have_sql; then
        skip RETRY.all "no SQL command (E2E_SQL_CMD); the check reads the stored key without triggering a move"
        return
    fi
    media_upload RETRY.upload "$ADMIN_URL" "$ADMIN_HDR" false ADMIN "$WORK/retry-upload"
    local id="$UPLOAD_ID" name="$UPLOAD_NAME" public_key key put pending admin_code anon ok
    local started deadline elapsed old_raw size rows
    public_key=$(current_key "$id" "$name")

    docker stop "$MINIO_CONTAINER" >/dev/null 2>&1
    MINIO_STOPPED=1
    http PUT "$ADMIN_URL/api/v1/media/$name/unpublic" "$WORK/retry-unpublic" -H "@$ADMIN_HDR"
    put="$HTTP_CODE"
    pending=$(pending_rows "$id")
    key=$(current_key "$id" "$name")
    http GET "$ADMIN_URL/api/v1/media/$name" "$WORK/retry-admin-down" -H "@$ADMIN_HDR"
    admin_code="$HTTP_CODE"
    http GET "$WEB_URL/api/v1/media/$name" "$WORK/retry-anon-down"
    anon="$HTTP_CODE"
    ok=1
    [ "$put" = 204 ] || ok=0
    [ "$pending" = 1 ] || ok=0
    [ "$key" = "$public_key" ] || ok=0
    [ "$admin_code" = 404 ] || ok=0
    [ -z "$(header "$WORK/retry-admin-down" Location)" ] || ok=0
    [ "$anon" = 404 ] || ok=0
    verdict RETRY.failed-move-not-served "$ok" "storage stopped: unpublic=$put pendingRows=$pending keyStillPublic=$(yesno "$([ "$key" = "$public_key" ] && echo true)") owner=$admin_code anonymous=$anon (no link while the object is under public/)"

    local counts pending_code pending_media
    pending_counts "$WORK/retry-pending-down"
    counts="$PENDING_COUNTS"
    pending_code="$HTTP_CODE"
    pending_media="${counts%% *}"
    ok=1
    [ "$pending_code" = 200 ] || ok=0
    [ "${pending_media:-0}" -ge 1 ] 2>/dev/null || ok=0
    verdict RETRY.pending-count-shown "$ok" "GET /settings/pending=$pending_code media objects failing=${counts:-none}"

    start_minio
    started=$(date +%s)
    deadline=$((started + RETRY_TIMEOUT))
    while :; do
        key=$(current_key "$id" "$name")
        rows=$(pending_rows "$id")
        if key_is "$key" private && [ "$rows" = 0 ]; then break; fi
        [ "$(date +%s)" -lt "$deadline" ] || break
        sleep 5
    done
    elapsed=$(($(date +%s) - started))
    http GET "$(raw_url "$public_key")" "$WORK/retry-old-raw"
    old_raw="$HTTP_CODE"
    size=$(minio_size "$key")
    ok=1
    key_is "$key" private || ok=0
    [ "$rows" = 0 ] || ok=0
    [ "$size" = "$FIXTURE_SIZE" ] || ok=0
    [ -z "$(minio_size "$public_key")" ] || ok=0
    [ "$old_raw" != 200 ] || ok=0
    verdict RETRY.retried-to-private "$ok" "after restart: ${elapsed}s keyUnderPrivate=$(yesno "$(key_is "$key" private && echo true)") pendingRows=$rows objectSize=${size:-missing} oldPublicUrl=$old_raw"

    pending_counts "$WORK/retry-pending-up"
    counts="$PENDING_COUNTS"
    pending_code="$HTTP_CODE"
    ok=1
    [ "$pending_code" = 200 ] || ok=0
    [ "${counts%% *}" = 0 ] || ok=0
    verdict RETRY.pending-count-cleared "$ok" "GET /settings/pending=$pending_code media objects failing=${counts:-none}"
}

progress_started() {
    http GET "$ADMIN_URL/s3-storage/api/v1/migration/progress" "$WORK/mig-before" -H "@$ADMIN_HDR"
    json_get "$WORK/mig-before.body" "d['startedAt']"
}

# wait_migration PREVIOUS_STARTED_AT: polls until a new run has finished or the timeout passes.
wait_migration() {
    local prev="$1" deadline state started
    deadline=$(($(date +%s) + MIGRATION_TIMEOUT))
    while :; do
        http GET "$ADMIN_URL/s3-storage/api/v1/migration/progress" "$WORK/mig-progress" -H "@$ADMIN_HDR"
        state=$(json_get "$WORK/mig-progress.body" "d['state']")
        started=$(json_get "$WORK/mig-progress.body" "d['startedAt']")
        if [ -n "$state" ] && [ "$state" != RUNNING ] && [ "$started" != "$prev" ]; then
            break
        fi
        [ "$(date +%s)" -lt "$deadline" ] || break
        sleep 2
    done
}

progress_line() {
    python3 -I -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
print(" ".join("%s=%s" % (k, d.get(k)) for k in ["state", "total", "processed", "migrated", "skipped", "missing", "failed"]))
' "$1" 2>/dev/null
}

set_loader() {
    sql "UPDATE ezy_settings SET setting_value='$1', updated_at=NOW() WHERE setting_name='$LOADER_KEY'" >/dev/null
}

restore_loader() {
    if [ "$LOADER_CHANGED" = 1 ]; then
        set_loader "$OLD_LOADER"
        LOADER_CHANGED=0
    fi
}

section_dm6() {
    section "DM6 legacy local media is served by fallback; the migration copies it to S3"
    if ! have_sql; then
        skip DM6.all "no SQL command (E2E_SQL_CMD); the legacy check switches the loader in SQL"
        return
    fi
    OLD_LOADER=$(sql "SELECT setting_value FROM ezy_settings WHERE setting_name='$LOADER_KEY'")
    LOADER_CHANGED=1
    set_loader ""
    sleep "$LOADER_WAIT"
    media_upload DM6.legacy-upload "$ADMIN_URL" "$ADMIN_HDR" false ADMIN "$WORK/dm6-upload"
    local lid="$UPLOAD_ID" lname="$UPLOAD_NAME" local_file meta ok=1
    restore_loader
    sleep "$LOADER_WAIT"

    local_file=$(find "$EZY_HOME/upload" -name "$lname" -type f 2>/dev/null | head -1)
    meta=$(sql "SELECT COUNT(*) FROM ezy_unique_data WHERE data_type='ezy_medias' AND data_id=$lid AND unique_key='s3_storage_object_key'")
    [ -n "$local_file" ] || ok=0
    [ "$meta" = 0 ] || ok=0
    verdict DM6.legacy-stored-locally "$ok" "localFileFound=$(yesno "$([ -n "$local_file" ] && echo true)") objectKeyMetaRows=$meta"
    [ -n "$local_file" ] || return

    local local_sha
    local_sha=$(sha256_of "$local_file")
    http GET "$ADMIN_URL/api/v1/media/$lname" "$WORK/dm6-admin-before" -H "@$ADMIN_HDR"
    ok=1; [ "$HTTP_CODE" = 200 ] || ok=0; [ "$(sha256_of "$WORK/dm6-admin-before.body")" = "$local_sha" ] || ok=0
    verdict DM6.fallback-read-admin "$ok" "status=$HTTP_CODE bodyMatchesLocalFile=$(yesno "$([ "$(sha256_of "$WORK/dm6-admin-before.body")" = "$local_sha" ] && echo true)")"
    http GET "$WEB_URL/api/v1/media/$lname" "$WORK/dm6-web-before"
    ok=1; [ "$HTTP_CODE" = 200 ] || ok=0; [ "$(sha256_of "$WORK/dm6-web-before.body")" = "$local_sha" ] || ok=0
    verdict DM6.fallback-read-anonymous "$ok" "status=$HTTP_CODE bodyMatchesLocalFile=$(yesno "$([ "$(sha256_of "$WORK/dm6-web-before.body")" = "$local_sha" ] && echo true)")"

    local prev start_code line state failed migrated
    prev=$(progress_started)
    http POST "$ADMIN_URL/s3-storage/api/v1/migration/start" "$WORK/mig-start" -H "@$ADMIN_HDR"
    start_code="$HTTP_CODE"
    wait_migration "$prev"
    line=$(progress_line "$WORK/mig-progress.body")
    state=$(json_get "$WORK/mig-progress.body" "d['state']")
    failed=$(json_get "$WORK/mig-progress.body" "d['failed']")
    ok=1; [ "$start_code" = 200 ] || ok=0; [ "$state" = COMPLETED ] || ok=0; [ "$failed" = 0 ] || ok=0
    verdict DM6.migration-completed "$ok" "start=$start_code $line"

    fetch_redirect "$ADMIN_URL" "$lname" "$WORK/dm6-admin-after" "$ADMIN_HDR"
    local mig_key="$REDIRECT_KEY" size=""
    [ -n "$mig_key" ] && size=$(minio_size "$mig_key")
    ok=1; [ "$REDIRECT_CODE" = 302 ] || ok=0; key_is "$mig_key" public || ok=0; [ "$size" = "$(file_size "$local_file")" ] || ok=0
    verdict DM6.migrated-object-in-s3 "$ok" "admin status=$REDIRECT_CODE keyUnderPublic=$(yesno "$(key_is "$mig_key" public && echo true)") objectSize=${size:-missing}"
    check_object_bytes DM6.migrated-object-bytes "$REDIRECT_LOC" "$PUBLIC_CACHE"

    ok=1; [ -f "$local_file" ] || ok=0; [ "$(sha256_of "$local_file")" = "$local_sha" ] || ok=0
    verdict DM6.local-file-unchanged "$ok" "local file still present and sha256 unchanged"

    prev=$(progress_started)
    http POST "$ADMIN_URL/s3-storage/api/v1/migration/start" "$WORK/mig-rerun" -H "@$ADMIN_HDR"
    start_code="$HTTP_CODE"
    wait_migration "$prev"
    line=$(progress_line "$WORK/mig-progress.body")
    state=$(json_get "$WORK/mig-progress.body" "d['state']")
    migrated=$(json_get "$WORK/mig-progress.body" "d['migrated']")
    failed=$(json_get "$WORK/mig-progress.body" "d['failed']")
    ok=1; [ "$start_code" = 200 ] || ok=0; [ "$state" = COMPLETED ] || ok=0; [ "$migrated" = 0 ] || ok=0; [ "$failed" = 0 ] || ok=0
    verdict DM6.migration-rerun "$ok" "start=$start_code $line"
}

section_dm7() {
    section "DM7 settings: fields, encrypted secret, connection, public read, enable and disable"
    http GET "$ADMIN_URL/s3-storage/api/v1/settings" "$WORK/s1" -H "@$ADMIN_HDR"
    local ok=1 missing secret_clean
    missing=$(python3 -I -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
fields = "endpoint region bucket accessKey pathStyle prefix presignExpirySeconds publicBaseUrl active secretKeySet".split()
print(",".join(f for f in fields if f not in d) or "none")
' "$WORK/s1.body" 2>/dev/null)
    secret_clean=$(python3 -I -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
d.pop("accessKey", None)
print("true" if "secretKey" not in d and sys.argv[2] not in json.dumps(d) else "false")
' "$WORK/s1.body" "$S3_SECRET" 2>/dev/null)
    [ "$HTTP_CODE" = 200 ] || ok=0
    [ "$missing" = none ] || ok=0
    [ "$(json_get "$WORK/s1.body" "d['secretKeySet']")" = true ] || ok=0
    [ "$secret_clean" = true ] || ok=0
    verdict DM7.settings-fields "$ok" "status=$HTTP_CODE missingFields=$missing secretKeySet=$(json_get "$WORK/s1.body" "d['secretKeySet']") secretAbsentFromResponse=$secret_clean"

    if have_sql; then
        local enc meta_has_secret
        enc=$(sql "SELECT CONCAT(data_type, '|', (setting_value <> '$S3_SECRET' AND setting_value NOT LIKE '%$S3_SECRET%')) FROM ezy_settings WHERE setting_name='s3_storage_secret_key'")
        meta_has_secret=$(sql "SELECT JSON_CONTAINS_PATH(setting_value, 'one', '\$.secretKey') FROM ezy_settings WHERE setting_name='s3_storage_settings'")
        ok=1; [ "$enc" = "PASSWORD|1" ] || ok=0; [ "$meta_has_secret" = 0 ] || ok=0
        verdict DM7.secret-encrypted-at-rest "$ok" "secretRow=$enc (dataType|differsFromPlainAndNotContained) settingsJsonHasSecretField=$(yesno "$([ "$meta_has_secret" = 1 ] && echo true)")"
    else
        skip DM7.secret-encrypted-at-rest "no SQL command (E2E_SQL_CMD)"
    fi

    python3 -I -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
form = {k: d.get(k) for k in ["endpoint", "region", "bucket", "accessKey", "pathStyle", "prefix"]}
form["presignExpirySeconds"] = str(d.get("presignExpirySeconds") or "")
form["publicBaseUrl"] = d.get("publicBaseUrl") or ""
json.dump(form, open(sys.argv[2], "w", encoding="utf-8"))
' "$WORK/s1.body" "$WORK/connection-form.json" 2>/dev/null
    http POST "$ADMIN_URL/s3-storage/api/v1/settings/test-connection" "$WORK/s2" -H "@$ADMIN_HDR" \
        -H "Content-Type: application/json" --data-binary "@$WORK/connection-form.json"
    ok=1; [ "$HTTP_CODE" = 200 ] || ok=0; [ "$(json_get "$WORK/s2.body" "d['success']")" = true ] || ok=0
    verdict DM7.test-connection "$ok" "status=$HTTP_CODE success=$(json_get "$WORK/s2.body" "d['success']") reason=$(json_get "$WORK/s2.body" "d.get('reason')")"

    http GET "$ADMIN_URL/s3-storage/api/v1/settings/public-read" "$WORK/s3" -H "@$ADMIN_HDR"
    ok=1; [ "$HTTP_CODE" = 200 ] || ok=0; [ "$(json_get "$WORK/s3.body" "d['status']")" = READABLE ] || ok=0
    verdict DM7.public-read-detected "$ok" "status=$HTTP_CODE publicReadStatus=$(json_get "$WORK/s3.body" "d['status']")"

    local exposed_status restored_status
    if minio_mc anonymous get-json "e2e/$BUCKET" > "$WORK/saved-policy.json" 2>/dev/null \
        && [ -s "$WORK/saved-policy.json" ]; then
        POLICY_CHANGED=1
        minio_mc anonymous set download "e2e/$BUCKET" >/dev/null 2>&1
        http GET "$ADMIN_URL/s3-storage/api/v1/settings/public-read" "$WORK/s3-exposed" -H "@$ADMIN_HDR"
        exposed_status=$(json_get "$WORK/s3-exposed.body" "d['status']")
        http POST "$ADMIN_URL/s3-storage/api/v1/settings/enable" "$WORK/s3-exposed-enable" -H "@$ADMIN_HDR"
        local exposed_enable_code="$HTTP_CODE"
        local exposed_enable_reason
        exposed_enable_reason=$(json_get "$WORK/s3-exposed-enable.body" "d.get('data',d).get('reason')")
        verdict DM7.enable-blocked-when-private-exposed "$([ "$exposed_enable_code" = 400 ] && [ "$exposed_enable_reason" = privateExposed ] && echo 1 || echo 0)" "whole-bucket public policy: enable status=$exposed_enable_code reason=$exposed_enable_reason"
        python3 -I -c '
import json, sys
form = json.load(open(sys.argv[1], encoding="utf-8"))
form["prefix"] = (form.get("prefix") or "") + "-moved"
json.dump(form, open(sys.argv[2], "w", encoding="utf-8"))
' "$WORK/connection-form.json" "$WORK/moved-form.json" 2>/dev/null
        http GET "$ADMIN_URL/s3-storage/api/v1/settings" "$WORK/s-before-save" -H "@$ADMIN_HDR"
        local prefix_before="$(json_get "$WORK/s-before-save.body" "d['prefix']")"
        local enabled_before="$(json_get "$WORK/s-before-save.body" "d['active']")"
        http PUT "$ADMIN_URL/s3-storage/api/v1/settings" "$WORK/s-save-exposed" -H "@$ADMIN_HDR" \
            -H "Content-Type: application/json" --data-binary "@$WORK/moved-form.json"
        local save_code="$HTTP_CODE" save_reason
        save_reason=$(json_get "$WORK/s-save-exposed.body" "d.get('data',d).get('reason')")
        http GET "$ADMIN_URL/s3-storage/api/v1/settings" "$WORK/s-after-save" -H "@$ADMIN_HDR"
        local prefix_after="$(json_get "$WORK/s-after-save.body" "d['prefix']")"
        verdict DM7.save-blocked-when-enabled-and-private-exposed "$([ "$enabled_before" = true ] && [ "$save_code" = 400 ] && [ "$save_reason" = privateExposed ] && [ "$prefix_before" = "$prefix_after" ] && echo 1 || echo 0)" "plugin active=$enabled_before, whole-bucket public policy: save with changed prefix status=$save_code reason=$save_reason prefixUnchanged=$([ "$prefix_before" = "$prefix_after" ] && echo yes || echo no)"
        restore_policy
        http GET "$ADMIN_URL/s3-storage/api/v1/settings/public-read" "$WORK/s3-restored" -H "@$ADMIN_HDR"
        restored_status=$(json_get "$WORK/s3-restored.body" "d['status']")
        ok=1
        [ "$exposed_status" = PRIVATE_EXPOSED ] || ok=0
        [ "$POLICY_CHANGED" = 0 ] || ok=0
        [ "$restored_status" = READABLE ] || ok=0
        verdict DM7.private-exposed-detected "$ok" "whole-bucket public policy: publicReadStatus=$exposed_status; policy restored=$(yesno "$([ "$POLICY_CHANGED" = 0 ] && echo true)") publicReadStatus=$restored_status"
    else
        fail DM7.private-exposed-detected "could not save the bucket policy, the check did not change it"
    fi

    http POST "$ADMIN_URL/s3-storage/api/v1/settings/disable" "$WORK/s4" -H "@$ADMIN_HDR"
    local disable_code="$HTTP_CODE" loader_off=""
    if have_sql; then loader_off=$(sql "SELECT setting_value FROM ezy_settings WHERE setting_name='$LOADER_KEY'"); fi
    ok=1; [ "$disable_code" = 200 ] || ok=0; [ "$(json_get "$WORK/s4.body" "d['active']")" = false ] || ok=0
    if have_sql; then [ "$loader_off" != "$PLUGIN_LOADER" ] || ok=0; fi
    verdict DM7.disable-switches-loader "$ok" "status=$disable_code active=$(json_get "$WORK/s4.body" "d['active']") loaderIsPlugin=$(yesno "$([ "$loader_off" = "$PLUGIN_LOADER" ] && echo true)")"

    http POST "$ADMIN_URL/s3-storage/api/v1/settings/enable" "$WORK/s5" -H "@$ADMIN_HDR"
    local enable_code="$HTTP_CODE" loader_on=""
    if have_sql; then loader_on=$(sql "SELECT setting_value FROM ezy_settings WHERE setting_name='$LOADER_KEY'"); fi
    ok=1; [ "$enable_code" = 200 ] || ok=0; [ "$(json_get "$WORK/s5.body" "d['active']")" = true ] || ok=0
    if have_sql; then [ "$loader_on" = "$PLUGIN_LOADER" ] || ok=0; fi
    verdict DM7.enable-switches-loader "$ok" "status=$enable_code active=$(json_get "$WORK/s5.body" "d['active']") loaderIsPlugin=$(yesno "$([ "$loader_on" = "$PLUGIN_LOADER" ] && echo true)")"
}

section_dm8() {
    section "DM8 settings page renders in vi and en without missing message keys"
    local pair lang expected out found markers missing ok
    for pair in "vi:Cài đặt S3 Storage" "en:S3 Storage settings"; do
        lang="${pair%%:*}"
        expected="${pair#*:}"
        http GET "$ADMIN_URL/s3-storage/settings?lang=$lang" "$WORK/page-$lang" -H "@$COOKIE_HDR"
        out=$(python3 -I -c '
import sys
text = open(sys.argv[1], encoding="utf-8", errors="replace").read()
print(int(sys.argv[2] in text), text.count("??") + text.count("#{"))
' "$WORK/page-$lang.body" "$expected" 2>/dev/null)
        found=$(echo "$out" | cut -d' ' -f1)
        markers=$(echo "$out" | cut -d' ' -f2)
        ok=1; [ "$HTTP_CODE" = 200 ] || ok=0; [ "$found" = 1 ] || ok=0; [ "$markers" = 0 ] || ok=0
        verdict "DM8.page-$lang" "$ok" "status=$HTTP_CODE expectedTextFound=$(yesno "$([ "$found" = 1 ] && echo true)") missingKeyMarkers=${markers:-unknown}"
        missing=$(python3 -I -c '
import sys
text = open(sys.argv[1], encoding="utf-8", errors="replace").read()
fields = "endpoint region bucket accessKey secretKey pathStyle prefix presignExpirySeconds publicBaseUrl".split()
missing = [f for f in fields if ("name=\"%s\"" % f) not in text]
if ("type=\"password\"" not in text) or ("name=\"secretKey\"" not in text):
    missing.append("secretPasswordInput")
print(",".join(missing) or "none")
' "$WORK/page-$lang.body" 2>/dev/null)
        ok=1; [ "$missing" = none ] || ok=0
        verdict "DM8.form-fields-$lang" "$ok" "missingFields=$missing (endpoint, region, bucket, accessKey, secretKey as password input, pathStyle, prefix, presign expiry, public URL)"
    done
}

cleanup() {
    local id c1
    if [ "$MINIO_STOPPED" = 1 ]; then
        start_minio
        printf 'INFO  MinIO container started again at exit\n'
    fi
    if [ -f "$ADMIN_HDR" ] && [ -n "$CREATED_IDS" ]; then
        printf '\nCleanup\n'
        for id in $CREATED_IDS; do
            http DELETE "$ADMIN_URL/api/v1/media/$id" "$WORK/cleanup-$id-1" -H "@$ADMIN_HDR"
            c1="$HTTP_CODE"
            http DELETE "$ADMIN_URL/api/v1/media/$id" "$WORK/cleanup-$id-2" -H "@$ADMIN_HDR"
            printf 'INFO  cleanup media id=%s delete1=%s delete2=%s\n' "$id" "$c1" "$HTTP_CODE"
        done
    fi
    if [ "$POLICY_CHANGED" = 1 ]; then
        restore_policy
        printf 'INFO  bucket policy restored at exit, restored=%s\n' \
            "$(yesno "$([ "$POLICY_CHANGED" = 0 ] && echo true)")"
    fi
    if [ "$LOADER_CHANGED" = 1 ] && have_sql; then
        restore_loader
        printf 'INFO  restored loader name after an interrupted legacy check\n'
    fi
    if [ "$AUTH_OK" = 1 ]; then
        http GET "$ADMIN_URL/s3-storage/api/v1/settings" "$WORK/cleanup-settings" -H "@$ADMIN_HDR"
        if [ "$(json_get "$WORK/cleanup-settings.body" "d['active']")" != true ]; then
            http POST "$ADMIN_URL/s3-storage/api/v1/settings/enable" "$WORK/cleanup-enable" -H "@$ADMIN_HDR"
            printf 'INFO  plugin re-enabled at exit, status=%s\n' "$HTTP_CODE"
        fi
    fi
    rm -rf "$WORK"
}

main() {
    trap cleanup EXIT
    trap 'exit 130' INT TERM
    preflight
    load_settings
    printf 'S3 Storage end-to-end verification, %s\n' "$(date '+%Y-%m-%d %H:%M:%S %Z')"
    printf 'admin=%s web=%s bucket=%s prefix=%s fixtureSize=%s\n' \
        "$ADMIN_URL" "$WEB_URL" "$BUCKET" "${PREFIX:-(none)}" "$FIXTURE_SIZE"
    if ! have_sql; then
        printf 'NOTE  no SQL command at %s: database checks are reported as SKIP\n' "$SQL_CMD"
    fi
    section_dm1
    section_dm2
    section_dm3
    section_dm4
    section_dm5
    section_access
    section_retry
    section_dm6
    section_dm7
    section_dm8
    printf '\nResult: %s passed, %s failed, %s skipped\n' "$PASS_COUNT" "$FAIL_COUNT" "$SKIP_COUNT"
    [ "$FAIL_COUNT" = 0 ]
}

main "$@"
