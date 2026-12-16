#!/usr/bin/env bash
# Chạy bộ e2e S3 với một endpoint ngoài (Cloudflare R2 hoặc một S3 khác). Mặc định của repo vẫn là MinIO
# (scripts/e2e-verify.sh); script này chỉ chạy khi gọi tường minh.
#
# Cách dùng:
#   scripts/e2e-external.sh --profile r2 --env-file /đường/dẫn/r2.env [--evidence FILE] [--check-only]
#   scripts/e2e-external.sh --profile custom --env-file /đường/dẫn/custom.env
#
# Profile r2 đọc: R2_ACCOUNT_ID, R2_BUCKET, R2_ACCESS_KEY_ID, R2_SECRET_ACCESS_KEY
#   endpoint https://<R2_ACCOUNT_ID>.r2.cloudflarestorage.com, region auto, path-style.
# Profile custom đọc: S3_E2E_ENDPOINT, S3_E2E_REGION, S3_E2E_BUCKET, S3_E2E_ACCESS_KEY_ID,
#   S3_E2E_SECRET_ACCESS_KEY, S3_E2E_PATH_STYLE (tuỳ chọn, mặc định true).
# Giá trị lấy từ file KEY=VALUE (không source, không thực thi) hoặc từ biến môi trường.
# Bucket phải đúng chuỗi s3-storage-plugin-e2e, nếu không script dừng trước khi gửi request đầu tiên.
#
# Biến môi trường tuỳ chọn:
#   E2E_MVN_CMD   lệnh chạy Maven (mặc định "mvn"), ví dụ lệnh bọc ezydev.sh
#   E2E_MVN_ARGS  tham số Maven thêm (mặc định rỗng)
#
# Không bật set -x. Secret không đi qua tham số dòng lệnh. Log Maven thô nằm trong thư mục tạm chế độ
# 700 và bị xoá khi thoát; chỉ bản đã che giá trị nhạy cảm được in ra và ghi vào file bằng chứng.

set +x
set -u
set -o pipefail

REQUIRED_BUCKET="s3-storage-plugin-e2e"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
SENSITIVE_NAMES="R2_ACCOUNT_ID,R2_ACCESS_KEY_ID,R2_SECRET_ACCESS_KEY,S3_E2E_ACCESS_KEY_ID,S3_E2E_SECRET_ACCESS_KEY"

PROFILE=""
ENV_FILE=""
EVIDENCE=""
CHECK_ONLY=0
WORK=""

usage() {
    sed -n '2,20p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'
}

die() {
    echo "e2e-external: $*" >&2
    exit "${2:-2}"
}

cleanup() {
    if [ -n "$WORK" ] && [ -d "$WORK" ]; then
        rm -rf "$WORK"
    fi
}
trap cleanup EXIT
trap 'exit 130' INT TERM

while [ $# -gt 0 ]; do
    case "$1" in
        --profile) PROFILE="${2:-}"; shift 2 ;;
        --env-file) ENV_FILE="${2:-}"; shift 2 ;;
        --evidence) EVIDENCE="${2:-}"; shift 2 ;;
        --check-only) CHECK_ONLY=1; shift ;;
        -h|--help) usage; exit 0 ;;
        *) die "unknown argument: $1" ;;
    esac
done

case "$PROFILE" in
    r2) NAMES="R2_ACCOUNT_ID R2_BUCKET R2_ACCESS_KEY_ID R2_SECRET_ACCESS_KEY"; BUCKET_NAME="R2_BUCKET" ;;
    custom) NAMES="S3_E2E_ENDPOINT S3_E2E_REGION S3_E2E_BUCKET S3_E2E_ACCESS_KEY_ID S3_E2E_SECRET_ACCESS_KEY"; BUCKET_NAME="S3_E2E_BUCKET" ;;
    *) die "--profile must be r2 or custom" ;;
esac

if [ -n "$ENV_FILE" ]; then
    [ -f "$ENV_FILE" ] || die "the env file does not exist or is not a regular file"
    [ -r "$ENV_FILE" ] || die "the env file is not readable"
    mode="$(stat -f '%Lp' "$ENV_FILE" 2>/dev/null || stat -c '%a' "$ENV_FILE" 2>/dev/null || echo 600)"
    case "$mode" in
        600|400) ;;
        *) echo "e2e-external: warning, the env file mode is $mode, use 600" >&2 ;;
    esac
fi

file_value() {
    [ -n "$ENV_FILE" ] || return 1
    awk -v name="$1" '
        {
            line = $0
            sub(/^[ \t]+/, "", line)
            if (line == "" || substr(line, 1, 1) == "#") next
            if (substr(line, 1, 7) == "export ") line = substr(line, 8)
            eq = index(line, "=")
            if (eq <= 1) next
            key = substr(line, 1, eq - 1)
            gsub(/[ \t]+$/, "", key)
            if (key != name) next
            val = substr(line, eq + 1)
            gsub(/^[ \t]+|[ \t]+$/, "", val)
            n = length(val)
            if (n >= 2) {
                f = substr(val, 1, 1); l = substr(val, n, 1)
                if ((f == "\"" || f == "\047") && f == l) val = substr(val, 2, n - 2)
            }
            found = val
            has = 1
        }
        END { if (has) { print found; exit 0 } exit 1 }
    ' "$ENV_FILE"
}

get_value() {
    local value
    if value="$(file_value "$1")" && [ -n "$value" ]; then
        printf '%s' "$value"
        return 0
    fi
    printf '%s' "${!1:-}"
}

missing=""
for name in $NAMES; do
    if [ -z "$(get_value "$name")" ]; then
        missing="${missing:+$missing, }$name"
    fi
done
if [ -n "$missing" ]; then
    die "missing variables: $missing"
fi

if [ "$(get_value "$BUCKET_NAME")" != "$REQUIRED_BUCKET" ]; then
    die "$BUCKET_NAME must be exactly $REQUIRED_BUCKET; stopped before any request"
fi

if [ "$CHECK_ONLY" = "1" ]; then
    echo "e2e-external: offline check passed (variables present, bucket matches), no request was sent"
    exit 0
fi

WORK="$(umask 077 && mktemp -d "${TMPDIR:-/tmp}/s3-e2e-external.XXXXXX")" || die "can not create a work dir" 1

redact() {
    awk -v envfile="$ENV_FILE" -v names="$SENSITIVE_NAMES" '
        function add(v) { if (length(v) >= 4) vals[++count] = v }
        BEGIN {
            n = split(names, list, ",")
            for (i = 1; i <= n; i++) add(ENVIRON[list[i]])
            if (envfile != "") {
                while ((getline line < envfile) > 0) {
                    sub(/^[ \t]+/, "", line)
                    if (substr(line, 1, 7) == "export ") line = substr(line, 8)
                    eq = index(line, "=")
                    if (eq <= 1) continue
                    key = substr(line, 1, eq - 1)
                    gsub(/[ \t]+$/, "", key)
                    val = substr(line, eq + 1)
                    gsub(/^[ \t]+|[ \t]+$/, "", val)
                    m = length(val)
                    if (m >= 2) {
                        f = substr(val, 1, 1); l = substr(val, m, 1)
                        if ((f == "\"" || f == "\047") && f == l) val = substr(val, 2, m - 2)
                    }
                    for (i = 1; i <= n; i++) if (key == list[i]) add(val)
                }
            }
        }
        {
            out = $0
            for (i = 1; i <= count; i++) {
                while ((p = index(out, vals[i])) > 0) {
                    out = substr(out, 1, p - 1) "[redacted]" substr(out, p + length(vals[i]))
                }
            }
            gsub(/X-Amz-(Signature|Credential|Security-Token)=[^& \t"]*/, "X-Amz-[redacted]", out)
            gsub(/[A-Za-z0-9-]+\.r2\.cloudflarestorage\.com/, "<account>.r2.cloudflarestorage.com", out)
            print out
        }
    '
}

cd "$REPO_ROOT" || die "can not enter the repo" 1
rm -rf s3-storage-sdk/target/e2e-external

RAW="$WORK/maven.log"
MVN_CMD="${E2E_MVN_CMD:-mvn}"
echo "e2e-external: profile=$PROFILE bucket=$REQUIRED_BUCKET (run starts, secrets stay out of the output)"
# shellcheck disable=SC2086
S3_E2E_PROFILE="$PROFILE" S3_E2E_ENV_FILE="$ENV_FILE" \
    $MVN_CMD -B -pl s3-storage-sdk -Dtest=S3ExternalEndpointE2ETest -DfailIfNoTests=false \
    ${E2E_MVN_ARGS:-} test > "$RAW" 2>&1
MVN_STATUS=$?

REPORT="$(ls -t s3-storage-sdk/target/e2e-external/report-*.txt 2>/dev/null | head -1)"
SAFE_LOG="$WORK/safe.log"
{
    echo "== e2e endpoint ngoài =="
    echo "profile: $PROFILE"
    if [ "$PROFILE" = "custom" ]; then
        echo "ghi chú: profile custom, KHÔNG phải bằng chứng cho Cloudflare R2"
    fi
    echo "bucket: $REQUIRED_BUCKET"
    echo "maven exit: $MVN_STATUS"
    echo "-- báo cáo của bộ test --"
    if [ -n "$REPORT" ]; then
        cat "$REPORT"
    else
        echo "không có file báo cáo (bộ test không chạy tới bước ghi báo cáo)"
    fi
    echo "-- tóm tắt Maven --"
    grep -E "Tests run:|BUILD (SUCCESS|FAILURE)|missing variables|must be exactly|refused by the e2e guard" "$RAW" | head -20
} | redact > "$SAFE_LOG"

cat "$SAFE_LOG"
if [ -n "$EVIDENCE" ]; then
    mkdir -p "$(dirname "$EVIDENCE")"
    cp "$SAFE_LOG" "$EVIDENCE"
    echo "e2e-external: evidence written to $EVIDENCE"
fi

if [ "$MVN_STATUS" != "0" ]; then
    exit 1
fi
if ! grep -q '^SUMMARY pass=[0-9]* fail=0 ' "$SAFE_LOG"; then
    echo "e2e-external: the report has failures or no summary" >&2
    exit 1
fi
exit 0
