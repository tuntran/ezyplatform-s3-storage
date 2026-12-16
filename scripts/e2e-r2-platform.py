#!/usr/bin/env python3
"""
Chạy plugin S3 Storage trong một bản EzyPlatform thử (admin và web thật) với Cloudflare R2 thật.

Lệnh con:
  run      Lưu cài đặt R2 qua API admin, bật plugin, kiểm các mục 3a đến 3h, để lại hai media
           công khai (từ admin và từ web) cho bước kiểm trình duyệt. Ghi trạng thái vào --state.
  cleanup  Xoá media do lần chạy tạo, xoá object còn sót dưới tiền tố của lần chạy, xác nhận
           tiền tố trống, tắt plugin và ghi đè cài đặt R2 bằng cài đặt MinIO local.

Chốt an toàn: token R2 mở được mọi bucket của tài khoản, nên script dừng với mã 2 trước request đầu
tiên nếu R2_BUCKET khác s3-storage-plugin-e2e. Mọi request tới R2 từ script này (ký SigV4 hoặc
không ký) phải nằm dưới /<bucket>/<tiền-tố-lần-chạy>/; không có ListBuckets, CreateBucket, DeleteBucket,
PUT policy. Khoá, secret, account ID, endpoint và chữ ký trong link bị che trước khi ghi ra màn
hình hay file bằng chứng.

File khoá (KEY=VALUE, biến R2_ACCOUNT_ID, R2_BUCKET, R2_ACCESS_KEY_ID, R2_SECRET_ACCESS_KEY) chỉ được
nạp khi chạy, không in ra. Mã thoát: 0 đạt, 1 có mục trượt, 2 không thể bắt đầu.
"""
import argparse
import datetime
import hashlib
import hmac
import json
import os
import re
import secrets
import struct
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import zlib

ALLOWED_BUCKET = "s3-storage-plugin-e2e"
RUN_PREFIX_PATTERN = re.compile(r"^e2e-[0-9]{12}-[0-9a-f]{8}$")
LOCAL_HOSTS = ("127.0.0.1", "localhost", "::1", "[::1]")
FIXED_REGION = "auto"
ADMIN_URL = os.environ.get("E2E_ADMIN_URL", "http://127.0.0.1:9290")
WEB_URL = os.environ.get("E2E_WEB_URL", "http://127.0.0.1:8280")
TEST_DIR = os.environ.get("E2E_TEST_DIR", "/tmp/ezy-s3-test")
PUBLIC_REDIRECT_EXPECTED = "private, no-store"
MINIO_SETTINGS = {
    "endpoint": "http://127.0.0.1:9100",
    "region": "us-east-1",
    "bucket": "ezy-media",
    "accessKey": "minioadmin",
    "secretKey": "minioadmin",
    "pathStyle": True,
    "prefix": "site",
    "presignExpirySeconds": "300",
    "publicBaseUrl": "",
}

RESULTS = []
EVIDENCE = []
SECRETS_TO_MASK = []


def mask(text):
    text = str(text)
    for value in SECRETS_TO_MASK:
        if value:
            text = text.replace(value, "[redacted]")
    text = re.sub(r"[A-Za-z0-9-]+\.r2\.cloudflarestorage\.com", "[account].r2.cloudflarestorage.com", text)
    text = re.sub(r"(X-Amz-[A-Za-z-]+=)[^&\s\"]+", r"\1[redacted]", text)
    return text


def say(line):
    line = mask(line)
    print(line, flush=True)
    EVIDENCE.append(line)


def record(status, name, detail):
    RESULTS.append((status, name))
    say("%-5s %-34s %s" % (status, name, detail))


def check(name, ok, detail):
    record("PASS" if ok else "FAIL", name, detail)
    return ok


def abort(message):
    print("BLOCKED " + mask(message), flush=True)
    sys.exit(2)


def load_env(path):
    wanted = ["R2_ACCOUNT_ID", "R2_BUCKET", "R2_ACCESS_KEY_ID", "R2_SECRET_ACCESS_KEY"]
    values = {}
    with open(path, encoding="utf-8") as handle:
        for raw in handle:
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            if line.startswith("export "):
                line = line[len("export "):]
            key, _, value = line.partition("=")
            key = key.strip()
            value = value.strip()
            if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
                value = value[1:-1]
            if key in wanted:
                values[key] = value
    missing = [key for key in wanted if not values.get(key)]
    if missing:
        abort("thiếu biến: " + ", ".join(missing))
    return values


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


OPENER = urllib.request.build_opener(NoRedirect)


def http(method, url, headers=None, body=None, timeout=120):
    request = urllib.request.Request(url, data=body, method=method, headers=headers or {})
    try:
        with OPENER.open(request, timeout=timeout) as response:
            return response.status, {k.lower(): v for k, v in response.headers.items()}, response.read()
    except urllib.error.HTTPError as error:
        return error.code, {k.lower(): v for k, v in error.headers.items()}, error.read()


def multipart(fields, file_field, file_name, file_bytes, content_type):
    boundary = "----e2e" + secrets.token_hex(8)
    parts = []
    for key, value in fields.items():
        parts.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"\r\n\r\n%s\r\n" % (boundary, key, value)).encode())
    parts.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"; filename=\"%s\"\r\nContent-Type: %s\r\n\r\n"
                  % (boundary, file_field, file_name, content_type)).encode())
    parts.append(file_bytes)
    parts.append(("\r\n--%s--\r\n" % boundary).encode())
    return "multipart/form-data; boundary=" + boundary, b"".join(parts)


def make_png(seed_size=150):
    raw = b"".join(b"\x00" + os.urandom(seed_size * 3) for _ in range(seed_size))

    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)

    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", seed_size, seed_size, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 9))
            + chunk(b"IEND", b""))


def error_code(body):
    found = re.search(r"<Code>([^<]*)</Code>", body.decode("utf-8", "replace"))
    return found.group(1) if found else "none"


def sha(data):
    return hashlib.sha256(data).hexdigest()


class R2:
    def __init__(self, env, prefix):
        self.host = "%s.r2.cloudflarestorage.com" % env["R2_ACCOUNT_ID"]
        self.bucket = env["R2_BUCKET"]
        self.access = env["R2_ACCESS_KEY_ID"]
        self.secret = env["R2_SECRET_ACCESS_KEY"]
        self.prefix = prefix
        self.requests = []

    def under_run(self, path):
        return path.startswith("/%s/%s/" % (self.bucket, self.prefix))

    def guard_url(self, url):
        parts = urllib.parse.urlsplit(url)
        if parts.hostname != self.host or not self.under_run(urllib.parse.unquote(parts.path)):
            raise RuntimeError("request outside the run prefix was refused")

    def _sign(self, method, path, query):
        now = datetime.datetime.utcnow()
        amz = now.strftime("%Y%m%dT%H%M%SZ")
        day = now.strftime("%Y%m%d")
        payload = hashlib.sha256(b"").hexdigest()
        canonical_query = "&".join("%s=%s" % (urllib.parse.quote(k, safe="-_.~"), urllib.parse.quote(v, safe="-_.~"))
                                   for k, v in sorted(query.items()))
        headers = "host:%s\nx-amz-content-sha256:%s\nx-amz-date:%s\n" % (self.host, payload, amz)
        signed = "host;x-amz-content-sha256;x-amz-date"
        canonical = "\n".join([method, urllib.parse.quote(path, safe="/-_.~"), canonical_query, headers, signed, payload])
        scope = "%s/%s/s3/aws4_request" % (day, FIXED_REGION)
        to_sign = "\n".join(["AWS4-HMAC-SHA256", amz, scope, hashlib.sha256(canonical.encode()).hexdigest()])

        def derive(key, msg):
            return hmac.new(key, msg.encode(), hashlib.sha256).digest()

        signing = derive(derive(derive(derive(("AWS4" + self.secret).encode(), day), FIXED_REGION), "s3"), "aws4_request")
        signature = hmac.new(signing, to_sign.encode(), hashlib.sha256).hexdigest()
        auth = "AWS4-HMAC-SHA256 Credential=%s/%s, SignedHeaders=%s, Signature=%s" % (self.access, scope, signed, signature)
        return {"x-amz-date": amz, "x-amz-content-sha256": payload, "Authorization": auth}, canonical_query

    def call(self, method, key, query=None):
        query = query or {}
        if method == "LIST":
            wanted = query.get("prefix", "")
            if not wanted.startswith(self.prefix + "/"):
                raise RuntimeError("list outside the run prefix was refused")
            path, verb = "/%s" % self.bucket, "GET"
        else:
            if not key.startswith(self.prefix + "/"):
                raise RuntimeError("object outside the run prefix was refused")
            path, verb = "/%s/%s" % (self.bucket, key), method
        headers, canonical_query = self._sign(verb, path, query)
        url = "https://%s%s" % (self.host, urllib.parse.quote(path, safe="/-_.~"))
        if canonical_query:
            url += "?" + canonical_query
        self.requests.append(verb)
        return http(verb, url, headers)

    def exists(self, key):
        status, _, _ = self.call("HEAD", key)
        return status == 200

    def keys(self, sub=""):
        found = []
        token = None
        while True:
            query = {"list-type": "2", "prefix": self.prefix + "/" + sub}
            if token:
                query["continuation-token"] = token
            status, _, body = self.call("LIST", None, query)
            if status != 200:
                raise RuntimeError("list failed: %s" % status)
            text = body.decode("utf-8", "replace")
            found.extend(urllib.parse.unquote(k) for k in re.findall(r"<Key>([^<]*)</Key>", text))
            more = re.search(r"<NextContinuationToken>([^<]*)</NextContinuationToken>", text)
            if not more:
                return found
            token = more.group(1)

    def anonymous_get(self, url):
        self.guard_url(url)
        return http("GET", url)


class Platform:
    def __init__(self):
        self.admin = self.token(".admin-token", "admin-login.sh")
        self.alice = self.token(".user-token-alice", "user-login.sh", "alice")
        self.bob = self.token(".user-token-bob", "user-login.sh", "bob")

    @staticmethod
    def token(file_name, login, *args):
        subprocess.run([os.path.join(TEST_DIR, login), *args], check=True, timeout=60)
        with open(os.path.join(TEST_DIR, file_name), encoding="utf-8") as handle:
            return handle.read().strip()

    @staticmethod
    def bearer(token):
        return {"Authorization": "Bearer " + token} if token else {}

    def api(self, method, base, path, token=None, payload=None, extra=None):
        headers = self.bearer(token)
        body = None
        if payload is not None:
            headers["Content-Type"] = "application/json"
            body = json.dumps(payload).encode()
        headers.update(extra or {})
        status, response_headers, data = http(method, base + path, headers, body)
        try:
            parsed = json.loads(data.decode("utf-8")) if data else None
        except ValueError:
            parsed = None
        return status, response_headers, parsed, data

    def upload(self, base, token, png, not_public):
        content_type, body = multipart({"avatar": "false", "notPublic": "true" if not_public else "false"},
                                       "file", "e2e-r2.png", png, "image/png")
        status, _, data = http("POST", base + "/api/v1/media/add",
                               {**self.bearer(token), "Content-Type": content_type}, body)
        parsed = json.loads(data.decode("utf-8")) if status == 200 else {}
        return status, parsed

    def replace(self, media_id, png):
        content_type, body = multipart({}, "file", "e2e-r2-replaced.png", png, "image/png")
        status, _, data = http("POST", "%s/api/v1/media/%s/replace" % (ADMIN_URL, media_id),
                               {**self.bearer(self.admin), "Content-Type": content_type}, body)
        return status, (json.loads(data.decode("utf-8")) if status == 200 else {})


def sql(query):
    result = subprocess.run([os.path.join(TEST_DIR, "sql.sh"), "-e", query], capture_output=True, text=True, timeout=60)
    return result.stdout.strip()


def object_key(media_id):
    return sql("SELECT text_value FROM ezy_unique_data WHERE data_type='ezy_medias' AND data_id=%s "
               "AND unique_key='s3_storage_object_key'" % media_id)


def follow(r2, platform_base, name, token=None):
    headers = Platform.bearer(token)
    status, response_headers, _ = http("GET", "%s/api/v1/media/%s" % (platform_base, name), headers)
    location = response_headers.get("location", "")
    cache = response_headers.get("cache-control", "")
    return status, location, cache


def fetch_signed(r2, location):
    r2.guard_url(location)
    return http("GET", location)


class ProbeWatcher(threading.Thread):
    def __init__(self, r2, known):
        super().__init__(daemon=True)
        self.r2 = r2
        self.known = set(known)
        self.seen = set()
        self.stop = threading.Event()
        self.errors = 0

    def run(self):
        while not self.stop.is_set():
            try:
                for sub in ("public/", "private/"):
                    for key in self.r2.keys(sub):
                        if key not in self.known:
                            self.seen.add(key)
            except Exception:
                self.errors += 1


def r2_settings(env, prefix):
    return {
        "endpoint": "https://%s.r2.cloudflarestorage.com" % env["R2_ACCOUNT_ID"],
        "region": FIXED_REGION,
        "bucket": env["R2_BUCKET"],
        "accessKey": env["R2_ACCESS_KEY_ID"],
        "secretKey": env["R2_SECRET_ACCESS_KEY"],
        "pathStyle": True,
        "prefix": prefix,
        "presignExpirySeconds": "300",
        "publicBaseUrl": "",
    }


def run_checks(args):
    env = load_env(args.env_file)
    if env["R2_BUCKET"] != ALLOWED_BUCKET:
        abort("R2_BUCKET phải là %s, dừng trước request đầu tiên" % ALLOWED_BUCKET)
    SECRETS_TO_MASK.extend([env["R2_ACCOUNT_ID"], env["R2_ACCESS_KEY_ID"], env["R2_SECRET_ACCESS_KEY"]])
    prefix = "e2e-%s-%s" % (datetime.datetime.now().strftime("%y%m%d%H%M%S"), secrets.token_hex(4))
    r2 = R2(env, prefix)
    platform = Platform()
    png_a = open(args.fixture, "rb").read()
    png_b = make_png(120)
    state = {"prefix": prefix, "mediaIds": [], "hold": {}}

    def save_state():
        with open(args.state, "w", encoding="utf-8") as handle:
            json.dump(state, handle)
        os.chmod(args.state, 0o600)

    say("INFO run - r2 region=%s pathStyle=true bucket=%s prefix=%s plugin=1.0.2" % (FIXED_REGION, ALLOWED_BUCKET, prefix))
    save_state()
    settings = r2_settings(env, prefix)

    status, _, data, raw = platform.api("PUT", ADMIN_URL, "/s3-storage/api/v1/settings", platform.admin, settings)
    check("setup.save-settings", status == 200 and data and data.get("complete") is True,
          "status=%s complete=%s" % (status, data and data.get("complete")))
    leaked = env["R2_SECRET_ACCESS_KEY"] in raw.decode("utf-8", "replace")

    status, _, data, raw = platform.api("GET", ADMIN_URL, "/s3-storage/api/v1/settings", platform.admin)
    leaked = leaked or env["R2_SECRET_ACCESS_KEY"] in raw.decode("utf-8", "replace")
    db_rows = sql("SELECT setting_name, setting_value FROM ezy_settings WHERE setting_name LIKE 's3_storage%'")
    db_plain = env["R2_SECRET_ACCESS_KEY"] in db_rows
    stored = sql("SELECT data_type FROM ezy_settings WHERE setting_name='s3_storage_secret_key'")
    check("3h.secret-not-returned-nor-plain", not leaked and not db_plain and stored == "PASSWORD" and
          data.get("secretKeySet") is True,
          "apiContainsSecret=%s dbContainsPlainSecret=%s storedType=%s secretKeySet=%s" %
          (str(leaked).lower(), str(db_plain).lower(), stored, data.get("secretKeySet")))

    form = dict(settings)
    status, _, data, _ = platform.api("POST", ADMIN_URL, "/s3-storage/api/v1/settings/test-connection", platform.admin, form)
    ok_connection = status == 200 and data and data.get("success") is True
    status_pr, _, public_read, _ = platform.api("GET", ADMIN_URL, "/s3-storage/api/v1/settings/public-read", platform.admin)
    read_status = public_read and public_read.get("status")
    status_en, _, enabled, _ = platform.api("POST", ADMIN_URL, "/s3-storage/api/v1/settings/enable", platform.admin)
    check("3a.connection-public-private-enable",
          ok_connection and read_status == "NOT_READABLE" and status_en == 200 and enabled and enabled.get("active") is True,
          "testConnection=%s publicReadStatus=%s (khác PRIVATE_EXPOSED nên private/ không lộ) enable=%s active=%s" %
          (data and data.get("success"), read_status, status_en, enabled and enabled.get("active")))

    before = platform.api("GET", ADMIN_URL, "/s3-storage/api/v1/settings", platform.admin)[2]
    status_b, _, button, _ = platform.api("POST", ADMIN_URL, "/s3-storage/api/v1/settings/public-read", platform.admin)
    after = platform.api("GET", ADMIN_URL, "/s3-storage/api/v1/settings", platform.admin)[2]
    page_status, _, _ = http("GET", ADMIN_URL + "/s3-storage/settings?lang=vi",
                             {"Cookie": "adminAccessToken=" + platform.admin})
    reason = button and (button.get("reason") or (button.get("data") or {}).get("reason"))
    unchanged = all(before.get(k) == after.get(k) for k in ("endpoint", "bucket", "prefix", "region", "accessKey",
                                                           "secretKeySet", "active", "pathStyle"))
    check("3b.open-public-read-not-supported", status_b < 500 and button is not None and button.get("status") != "READABLE",
          "status=%s reason=%s publicReadStatus=%s settingsUnchanged=%s settingsPage=%s" %
          (status_b, reason, button and button.get("status"), str(unchanged).lower(), page_status))
    check("3b.settings-intact", unchanged and after.get("active") is True and page_status == 200,
          "active=%s secretKeySet=%s" % (after.get("active"), after.get("secretKeySet")))
    say("INFO 3b-detail - detail=%s" % (button and button.get("detail")))

    time.sleep(25)

    status_a, up_admin = platform.upload(ADMIN_URL, platform.admin, png_a, False)
    status_w, up_web = platform.upload(WEB_URL, platform.alice, png_a, False)
    check("3c.upload-admin-and-web", status_a == 200 and status_w == 200,
          "admin=%s web=%s" % (status_a, status_w))
    if status_a != 200 or status_w != 200:
        save_state()
        return finish(r2, state)
    admin_id, admin_name = up_admin["id"], up_admin["name"]
    web_id, web_name = up_web["id"], up_web["name"]
    state["mediaIds"] += [admin_id, web_id]
    state["hold"] = {"adminName": admin_name, "webName": web_name, "adminId": admin_id, "webId": web_id}
    save_state()
    admin_key, web_key = object_key(admin_id), object_key(web_id)
    both_public = admin_key.startswith(prefix + "/public/") and web_key.startswith(prefix + "/public/")
    check("3c.keys-in-public", both_public and r2.exists(admin_key) and r2.exists(web_key),
          "adminKeyPrefix=public webKeyPrefix=public objectsExist=true")

    watcher = ProbeWatcher(r2, [admin_key, web_key])
    watcher.start()
    started = time.time()
    status1, location1, cache1 = follow(r2, WEB_URL, web_name)
    first_ms = int((time.time() - started) * 1000)
    time.sleep(1.5)
    watcher.stop.set()
    watcher.join(10)
    first_probes = len(watcher.seen)

    def public_download(label, base, name, token, location, cache, status_redirect, expect_png):
        ok = status_redirect == 302 and "X-Amz-Signature=" in location and cache == PUBLIC_REDIRECT_EXPECTED
        detail = "redirect=%s cacheControl=\"%s\" signed=%s" % (status_redirect, cache, str("X-Amz-Signature=" in location).lower())
        if ok:
            r2.guard_url(location)
            in_prefix = "/%s/%s/public/" % (r2.bucket, prefix) in urllib.parse.unquote(urllib.parse.urlsplit(location).path)
            code, headers, body = fetch_signed(r2, location)
            ok = in_prefix and code == 200 and headers.get("content-type") == "image/png" and sha(body) == sha(expect_png)
            detail += " keyInPublic=%s download=%s contentType=%s sha256Equal=%s" % (
                str(in_prefix).lower(), code, headers.get("content-type"), str(sha(body) == sha(expect_png)).lower())
        check(label, ok, detail)
        return ok

    public_download("3c.web-public-anonymous", WEB_URL, web_name, None, location1, cache1, status1, png_a)
    status2, location2, cache2 = follow(r2, WEB_URL, admin_name)
    public_download("3c.admin-media-anonymous-on-web", WEB_URL, admin_name, None, location2, cache2, status2, png_a)
    status3, location3, cache3 = follow(r2, ADMIN_URL, admin_name, platform.admin)
    public_download("3c.admin-download-with-token", ADMIN_URL, admin_name, platform.admin, location3, cache3, status3, png_a)

    watcher2 = ProbeWatcher(r2, [admin_key, web_key])
    watcher2.start()
    started = time.time()
    status4, location4, cache4 = follow(r2, WEB_URL, web_name)
    second_ms = int((time.time() - started) * 1000)
    time.sleep(1.5)
    watcher2.stop.set()
    watcher2.join(10)
    second_probes = len(watcher2.seen)
    check("3g.second-download-no-probe", status4 == 302 and second_probes == 0 and second_ms < max(first_ms, 1),
          "firstDownloadMs=%s probeObjectsSeenDuringFirst=%s secondDownloadMs=%s probeObjectsSeenDuringSecond=%s (cùng tiến trình web, trong hạn nhớ)"
          % (first_ms, first_probes, second_ms, second_probes))

    unsigned = location1.split("?", 1)[0]
    code_unsigned, _, body_unsigned = r2.anonymous_get(unsigned)
    check("3d.unsigned-link-refused", code_unsigned in (400, 401, 403) and sha(body_unsigned) != sha(png_a),
          "unsignedGet=%s code=%s bodyIsNotTheImage=true" % (code_unsigned, error_code(body_unsigned)))

    status_p, private_up = platform.upload(WEB_URL, platform.alice, png_a, True)
    private_id, private_name = private_up.get("id"), private_up.get("name")
    if private_id:
        state["mediaIds"].append(private_id)
        save_state()
    private_key = object_key(private_id) if private_id else ""
    anon = follow(r2, WEB_URL, private_name)
    bob = follow(r2, WEB_URL, private_name, platform.bob)
    owner = follow(r2, WEB_URL, private_name, platform.alice)
    owner_ok = owner[0] == 302 and "X-Amz-Signature=" in owner[1]
    owner_body = fetch_signed(r2, owner[1]) if owner_ok else (0, {}, b"")
    private_unsigned = r2.anonymous_get(owner[1].split("?", 1)[0])[0] if owner_ok else 0
    private_unsigned_ok = private_unsigned in (400, 401, 403)
    check("3e.private-media-access",
          status_p == 200 and private_key.startswith(prefix + "/private/") and anon[0] in (403, 404) and bob[0] in (403, 404)
          and owner_ok and owner_body[0] == 200 and sha(owner_body[2]) == sha(png_a) and private_unsigned_ok,
          "uploadPrivate=%s keyInPrivate=%s anonymous=%s bob=%s owner=%s ownerSha256Equal=%s unsignedPrivate=%s" %
          (status_p, str(private_key.startswith(prefix + "/private/")).lower(), anon[0], bob[0], owner[0],
           str(sha(owner_body[2]) == sha(png_a)).lower(), private_unsigned))

    status_m, move_up = platform.upload(WEB_URL, platform.alice, png_a, False)
    move_id, move_name = move_up.get("id"), move_up.get("name")
    state["mediaIds"].append(move_id)
    save_state()
    key0 = object_key(move_id)
    code_unp = platform.api("PUT", WEB_URL, "/api/v1/media/%s/unpublic" % move_name, platform.alice)[0]
    key1 = object_key(move_id)
    moved_private = key1.startswith(prefix + "/private/") and r2.exists(key1) and not r2.exists(key0)
    anon_private = follow(r2, WEB_URL, move_name)[0]
    code_pub = platform.api("PUT", WEB_URL, "/api/v1/media/%s/public" % move_name, platform.alice)[0]
    key2 = object_key(move_id)
    moved_public = key2.startswith(prefix + "/public/") and r2.exists(key2) and not r2.exists(key1)
    check("3f.public-private-public", code_unp == 204 and moved_private and anon_private in (403, 404) and code_pub == 204 and moved_public,
          "unpublic=%s keyInPrivateAndOldGone=%s anonymousWhilePrivate=%s public=%s keyInPublicAndPrivateGone=%s" %
          (code_unp, str(moved_private).lower(), anon_private, code_pub, str(moved_public).lower()))

    status_r, replaced = platform.replace(move_id, png_b)
    key3 = object_key(move_id)
    location_r = follow(r2, WEB_URL, move_name)
    body_r = fetch_signed(r2, location_r[1]) if location_r[0] == 302 else (0, {}, b"")
    check("3f.replace-file", status_r == 200 and key3 != key2 and r2.exists(key3) and not r2.exists(key2) and
          sha(body_r[2]) == sha(png_b),
          "replace=%s newKey=%s oldGone=%s downloadMatchesNewSha256=%s" %
          (status_r, str(key3 != key2).lower(), str(not r2.exists(key2)).lower(), str(sha(body_r[2]) == sha(png_b)).lower()))

    first_delete = platform.api("DELETE", ADMIN_URL, "/api/v1/media/%s" % move_id, platform.admin)[0]
    key4 = object_key(move_id)
    still_there = bool(key4) and r2.exists(key4)
    anon_removed = follow(r2, WEB_URL, move_name)[0]
    second_delete = platform.api("DELETE", ADMIN_URL, "/api/v1/media/%s" % move_id, platform.admin)[0]
    gone = not any(r2.exists(k) for k in (key0, key1, key2, key3, key4) if k) and not object_key(move_id)
    state["mediaIds"].remove(move_id)
    save_state()
    check("3f.delete-media", first_delete < 300 and anon_removed in (403, 404) and second_delete < 300 and gone,
          "firstDelete=%s anonymousAfterRemoved=%s objectKeptAfterFirst=%s secondDelete=%s allObjectsGone=%s" %
          (first_delete, anon_removed, str(still_there).lower(), second_delete, str(gone).lower()))

    return finish(r2, state)


def finish(r2, state):
    leftover = r2.keys()
    say("INFO state - prefix=%s requests=%s objectsStillUnderPrefix=%s (giữ cho bước kiểm trình duyệt, cleanup sẽ xoá)" %
        (state["prefix"], dict((m, r2.requests.count(m)) for m in set(r2.requests)), len(leftover)))
    failed = [name for status, name in RESULTS if status == "FAIL"]
    say("SUMMARY pass=%d fail=%d" % (sum(1 for s, _ in RESULTS if s == "PASS"), len(failed)))
    return 1 if failed else 0


def cleanup(args):
    env = load_env(args.env_file)
    if env["R2_BUCKET"] != ALLOWED_BUCKET:
        abort("R2_BUCKET phải là %s, dừng trước request đầu tiên" % ALLOWED_BUCKET)
    SECRETS_TO_MASK.extend([env["R2_ACCOUNT_ID"], env["R2_ACCESS_KEY_ID"], env["R2_SECRET_ACCESS_KEY"]])
    state = json.load(open(args.state, encoding="utf-8"))
    if not isinstance(state.get("prefix"), str) or not RUN_PREFIX_PATTERN.match(state["prefix"]):
        abort("tiền tố trong --state không đúng dạng của một lần chạy (e2e-<12 số>-<8 hex>), dừng trước request đầu tiên")
    if not all(isinstance(media_id, int) for media_id in state.get("mediaIds", [])):
        abort("mediaIds trong --state phải là số nguyên, dừng trước request đầu tiên")
    if urllib.parse.urlsplit(ADMIN_URL).hostname not in LOCAL_HOSTS:
        abort("E2E_ADMIN_URL phải trỏ tới máy local, dừng trước request đầu tiên")
    r2 = R2(env, state["prefix"])
    platform = Platform()
    for media_id in list(state["mediaIds"]):
        for _ in range(2):
            platform.api("DELETE", ADMIN_URL, "/api/v1/media/%s" % media_id, platform.admin)
    leftover = r2.keys()
    for key in leftover:
        r2.call("DELETE", key)
    remaining = r2.keys()
    say("INFO cleanup - mediaDeleted=%d objectsDeletedDirectly=%d remainingUnderPrefix=%d" %
        (len(state["mediaIds"]), len(leftover), len(remaining)))
    platform.api("POST", ADMIN_URL, "/s3-storage/api/v1/settings/disable", platform.admin)
    status, _, saved, _ = platform.api("PUT", ADMIN_URL, "/s3-storage/api/v1/settings", platform.admin, MINIO_SETTINGS)
    rows = sql("SELECT setting_name, setting_value FROM ezy_settings WHERE setting_name LIKE 's3_storage%'")
    clean = not any(value and value in rows for value in SECRETS_TO_MASK)
    check("cleanup.prefix-empty", not remaining, "remaining=%d" % len(remaining))
    check("cleanup.r2-key-removed-from-db", status == 200 and clean,
          "settingsOverwrittenWithLocalMinio=%s dbContainsR2Values=%s" % (status == 200, str(not clean).lower()))
    failed = [name for status_, name in RESULTS if status_ == "FAIL"]
    return 1 if failed else 0


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", choices=["run", "cleanup"])
    parser.add_argument("--env-file", required=True)
    parser.add_argument("--state", default="/tmp/p06s5/state.json")
    parser.add_argument("--fixture", default=os.path.join(TEST_DIR, "fixtures", "a.png"))
    parser.add_argument("--evidence", help="ghi báo cáo đã che vào file này")
    args = parser.parse_args()
    os.makedirs(os.path.dirname(args.state), exist_ok=True)
    try:
        code = run_checks(args) if args.command == "run" else cleanup(args)
    finally:
        if args.evidence:
            mode = "w" if args.command == "run" else "a"
            with open(args.evidence, mode, encoding="utf-8") as handle:
                handle.write("\n".join(EVIDENCE) + "\n")
    sys.exit(code)


if __name__ == "__main__":
    main()
