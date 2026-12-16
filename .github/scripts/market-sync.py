import argparse
import difflib
import hashlib
import json
import mimetypes
import os
import posixpath
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid

BASE = os.environ.get("EZYMARKET_BASE_URL", "https://ezyplatform.com")
CREDENTIALS = os.path.expanduser("~/.ezyplatform/credentials.json")
USER_AGENT = "market-sync/1.0"
REPO_URL = "https://github.com/tuntran/ezyplatform-s3-storage"
GALLERY_GROUP = "market-gallery:s3-storage"
GALLERY_MAX = 12
SHA_TAG = "sha256:"
IMAGE_EXTENSIONS = (".png", ".jpg", ".jpeg")

DOCS = [
    {"folder": "bat-dau-nhanh", "type": "PROJECT_DOCUMENT", "lang": "en", "priority": "1"},
    {"folder": "ket-noi-minio-aws-wasabi", "type": "PROJECT_DOCUMENT", "lang": "en", "priority": "2"},
    {"folder": "file-cong-khai-va-rieng-tu", "type": "PROJECT_DOCUMENT", "lang": "en", "priority": "3"},
    {"folder": "gioi-han-va-xu-ly-su-co", "type": "PROJECT_DOCUMENT", "lang": "en", "priority": "4"},
    {
        "slug": "s3-storage-architecture",
        "file": "docs/architecture.md",
        "type": "PROJECT_TECHNICAL_DOCUMENT",
        "lang": "en",
        "priority": "5",
    },
]
GUIDE_FILES = ["docs/user-guide.vi.md", "docs/user-guide.en.md"]
RETIRED_SLUGS = ["huong-dan-su-dung-s3-storage", "s3-storage-user-guide"]
DOC_STATUS = "PUBLISHED"
RETIRED_STATUS = "ARCHIVED"

REFRESH_HINT = (
    "The market token expired or was revoked. Run 'ezymarket.py login --force' on a "
    "machine with a browser, then replace the secret EZY_MARKET_CREDENTIALS with the "
    "entry for %s from ~/.ezyplatform/credentials.json (see the Release section of "
    "the README)." % BASE
)


class SyncError(Exception):
    pass


class Market:
    def __init__(self):
        try:
            with open(CREDENTIALS) as handle:
                entry = json.load(handle).get(BASE)
        except (OSError, ValueError):
            entry = None
        self.token = entry.get("accessToken") if isinstance(entry, dict) else None
        if not self.token:
            raise SyncError("No market token for %s in %s. %s" % (BASE, CREDENTIALS, REFRESH_HINT))

    def request(self, method, path, body=None, content_type=None):
        data = None
        headers = {"Authorization": "Bearer " + self.token, "User-Agent": USER_AGENT}
        if body is not None:
            if isinstance(body, (dict, list)):
                data = json.dumps(body).encode()
                headers["Content-Type"] = "application/json"
            else:
                data = body
                headers["Content-Type"] = content_type
        request = urllib.request.Request(BASE + path, data=data, method=method, headers=headers)
        try:
            with urllib.request.urlopen(request, timeout=300) as response:
                text = response.read().decode(errors="replace")
        except urllib.error.HTTPError as error:
            if error.code == 401:
                raise SyncError(REFRESH_HINT)
            detail = error.read().decode(errors="replace")[:300]
            raise SyncError("%s %s failed: HTTP %d %s" % (method, path, error.code, detail))
        except urllib.error.URLError as error:
            raise SyncError("Cannot reach %s: %s" % (BASE, error.reason))
        return json.loads(text) if text.strip().startswith(("{", "[")) else text

    def pages(self, path):
        sep = "&" if "?" in path else "?"
        token = None
        while True:
            suffix = "&nextPageToken=" + urllib.parse.quote(token) if token else ""
            page = self.request("GET", path + sep + "limit=100" + suffix)
            for item in page.get("items", []):
                yield item
            token = (page.get("pageToken") or {}).get("next")
            if not token or not (page.get("continuation") or {}).get("hasNext"):
                return


def read_bytes(path):
    with open(path, "rb") as handle:
        return handle.read()


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def multipart_file(filename, data):
    boundary = uuid.uuid4().hex
    mime = mimetypes.guess_type(filename)[0] or "application/octet-stream"
    head = (
        "--%s\r\nContent-Disposition: form-data; name=\"file\"; filename=\"%s\"\r\n"
        "Content-Type: %s\r\n\r\n" % (boundary, filename, mime)
    ).encode()
    tail = ("\r\n--%s--\r\n" % boundary).encode()
    return head + data + tail, "multipart/form-data; boundary=" + boundary


class Sync:
    def __init__(self, root, dry_run):
        self.root = root
        self.dry_run = dry_run
        self.market = Market()
        self.changes = []
        self.notes = []
        self.media_list = None
        self.doc_links = {}
        with open(os.path.join(root, "marketplace", "project.json")) as handle:
            self.project_json = json.load(handle)
        self.slug = re.sub(
            r"\s+", "-", self.project_json["projectName"].strip()
        ).lower()
        self.project = self.market.request("GET", "/api/v1/account/projects/" + self.slug)
        self.project_id = self.project["id"]

    def record(self, text):
        self.changes.append(text)
        print(("WOULD " if self.dry_run else "DONE  ") + text)

    def note(self, text):
        self.notes.append(text)
        print("NOTE  " + text)

    def load_media(self):
        if self.media_list is None:
            self.media_list = [
                item for item in self.market.pages("/api/v1/media/list") if item.get("status") == "ADDED"
            ]
        return self.media_list

    def find_media(self, digest, size, base, prefer_id):
        tagged = [m for m in self.load_media() if m.get("description") == SHA_TAG + digest]
        legacy = [
            m for m in self.load_media()
            if not str(m.get("description") or "").startswith(SHA_TAG)
            and m.get("size") == size
            and (m.get("originalName") == base or str(m.get("originalName", "")).endswith("-" + base))
        ]
        for group in (tagged, legacy):
            for media in group:
                if media["id"] == prefer_id:
                    return media, group is legacy
            if group:
                return group[0], group is legacy
        return None, False

    def media_for(self, path, prefer_id=None):
        data = read_bytes(path)
        digest = sha256(data)
        base = os.path.basename(path)
        name = os.path.relpath(path, self.root)
        media, legacy = self.find_media(digest, len(data), base, prefer_id)
        if media and legacy:
            self.record("tag existing media %s with its sha256" % name)
            if self.dry_run:
                media["description"] = SHA_TAG + digest
            else:
                self.update_media(media, description=SHA_TAG + digest)
        if media:
            return media
        if self.dry_run:
            self.record("upload media %s (sha256 %s)" % (name, digest[:12]))
            ext = os.path.splitext(path)[1].lower().replace(".jpeg", ".jpg")
            media = {"id": None, "name": "pending-" + digest[:12] + ext, "groupName": ""}
        else:
            body, content_type = multipart_file(base, data)
            media = self.market.request("POST", "/api/v1/media/add", body, content_type)
            self.record("uploaded media %s (id %s)" % (name, media["id"]))
            self.update_media(media, description=SHA_TAG + digest)
        self.load_media().append(media)
        return media

    def media_url(self, media):
        return "%s/api/v1/media/%s" % (BASE, media["name"])

    def doc_url(self, slug):
        return "%s/market/items/%s/docs/%s" % (BASE, self.slug, slug)

    def doc_titles(self, doc):
        if "folder" not in doc:
            return set()
        path = os.path.join(self.root, "marketplace", doc["folder"], "meta.json")
        with open(path, encoding="utf-8") as handle:
            return set(json.load(handle)["titles"].values())

    def find_live(self, items, titles, label):
        found = [
            d for d in items if d.get("status") != RETIRED_STATUS and d.get("title") in titles
        ]
        if len(found) > 1:
            raise SyncError(
                "doc %s matches %d live market docs (%s); archive or rename the extra ones"
                % (label, len(found), ", ".join("%s #%s" % (d.get("slug"), d.get("id")) for d in found))
            )
        return found[0] if found else None

    def doc_sources(self, doc):
        if "folder" not in doc:
            return doc["file"], None, doc["file"], None
        folder = "marketplace/" + doc["folder"]
        with open(os.path.join(self.root, folder, "meta.json"), encoding="utf-8") as handle:
            titles = json.load(handle)["titles"]
        return (
            folder + "/content.md",
            titles["default"],
            folder + "/content." + doc["lang"] + ".md",
            titles[doc["lang"]],
        )

    def convert(self, file, fixed_title=None):
        source = os.path.join(self.root, file)
        source_dir = posixpath.dirname(file)
        doc_paths = {d["file"]: d["slug"] for d in DOCS if "file" in d}
        text = read_bytes(source).decode("utf-8")
        link = re.compile(r"(!?\[[^\]\n]*\]\()([^)\s]+)(\))")

        def rewrite(match):
            target = match.group(2)
            if re.match(r"^(#|[a-zA-Z][a-zA-Z0-9+.-]*:|//)", target):
                return match.group(0)
            path, _, fragment = target.partition("#")
            resolved = posixpath.normpath(posixpath.join(source_dir, urllib.parse.unquote(path)))
            full = os.path.join(self.root, resolved)
            suffix = "#" + fragment if fragment else ""
            if resolved in self.doc_links:
                url = self.doc_url(self.doc_links[resolved]) + suffix
            elif resolved in doc_paths:
                url = self.doc_url(doc_paths[resolved]) + suffix
            elif not os.path.exists(full):
                raise SyncError("%s links to %s which does not exist" % (file, target))
            elif os.path.isfile(full) and resolved.lower().endswith(IMAGE_EXTENSIONS):
                url = self.media_url(self.media_for(full)) + suffix
            elif os.path.isdir(full):
                url = "%s/tree/main/%s%s" % (REPO_URL, resolved, suffix)
            else:
                url = "%s/blob/main/%s%s" % (REPO_URL, resolved, suffix)
            return match.group(1) + url + match.group(3)

        out = []
        fenced = False
        for line in text.split("\n"):
            if re.match(r"^\s*(```|~~~)", line):
                fenced = not fenced
            out.append(line if fenced else link.sub(rewrite, line))
        content = "\n".join(out).strip()
        if fixed_title:
            return fixed_title, content
        title = re.search(r"^#\s+(.+?)\s*$", content, re.M)
        if not title:
            raise SyncError("%s has no top level heading for the title" % file)
        return title.group(1), content

    def fetch_doc(self, doc_id, lang):
        suffix = "?docLang=" + lang if lang else ""
        data = self.market.request(
            "GET", "/api/v1/account/projects/%d/docs/%d/simple%s" % (self.project_id, doc_id, suffix)
        )
        return data["title"], data["content"].strip()

    def show_diff(self, label, old, new):
        diff = list(
            difflib.unified_diff(
                old.splitlines(), new.splitlines(), "market " + label, "repo " + label, lineterm="", n=1
            )
        )
        for line in diff[:40]:
            print("      " + line[:160])
        if len(diff) > 40:
            print("      ... %d more diff lines" % (len(diff) - 40))

    def sync_docs(self):
        listed = list(self.market.pages("/api/v1/account/projects/%d/docs" % self.project_id))
        existing = {d["slug"]: d for d in listed}
        first = self.find_live(listed, self.doc_titles(DOCS[0]), DOCS[0]["folder"])
        if first:
            for guide in GUIDE_FILES:
                self.doc_links[guide] = first["slug"]
        for doc in DOCS:
            file, fixed_title, lang_file, lang_fixed_title = self.doc_sources(doc)
            title, content = self.convert(file, fixed_title)
            if lang_file == file:
                lang_title, lang_content = title, content
            else:
                lang_title, lang_content = self.convert(lang_file, lang_fixed_title)
            body = {
                "title": title,
                "content": content,
                "status": DOC_STATUS,
                "postType": doc["type"],
                "language": "",
                "priority": doc["priority"],
            }
            label = doc.get("slug") or doc["folder"]
            titles = self.doc_titles(doc) | {title, lang_title}
            if "slug" in doc:
                current = existing.get(doc["slug"])
            else:
                current = self.find_live(listed, titles, label)
            if not current:
                self.record("create doc %s (%s)" % (label, file))
                if not self.dry_run:
                    self.market.request("POST", "/api/v1/account/projects/%d/docs/create" % self.project_id, body)
                    known = {d["id"] for d in listed}
                    created = [
                        d
                        for d in self.market.pages("/api/v1/account/projects/%d/docs" % self.project_id)
                        if d["id"] not in known
                    ]
                    current = self.find_live(created, titles, label)
                    if current is None:
                        raise SyncError("created doc %s was not found in the doc list" % label)
                else:
                    continue
            else:
                doc_id = current["id"]
                old_title, old_content = self.fetch_doc(doc_id, "")
                reasons = []
                title_ok = old_title in titles
                if old_content not in (content, lang_content):
                    reasons.append("content")
                if not title_ok:
                    reasons.append("title")
                if current.get("status") != DOC_STATUS:
                    reasons.append("status")
                if current.get("type") != doc["type"]:
                    reasons.append("type")
                if str(current.get("priority")) != doc["priority"]:
                    reasons.append("priority")
                if reasons:
                    self.record("update doc %s: %s" % (label, ", ".join(reasons)))
                    if "content" in reasons:
                        self.show_diff(label, old_content, content)
                    if not self.dry_run:
                        self.put_doc(doc_id, dict(body, title=old_title if title_ok else title))
            if doc is DOCS[0]:
                for guide in GUIDE_FILES:
                    self.doc_links[guide] = current["slug"]
            doc_id = current["id"]
            old_title, old_content = self.fetch_doc(doc_id, doc["lang"])
            if (old_title, old_content) != (lang_title, lang_content):
                self.record("update doc %s translation %s" % (label, doc["lang"]))
                self.show_diff(label + "." + doc["lang"], old_content, lang_content)
                if not self.dry_run:
                    self.put_doc(doc_id, dict(body, title=lang_title, content=lang_content, language=doc["lang"]))
        for slug in RETIRED_SLUGS:
            current = existing.get(slug)
            if current and current.get("status") != RETIRED_STATUS:
                self.record("archive retired doc %s" % slug)
                if not self.dry_run:
                    old_title, old_content = self.fetch_doc(current["id"], "")
                    self.put_doc(
                        current["id"],
                        {
                            "title": old_title,
                            "content": old_content,
                            "status": RETIRED_STATUS,
                            "postType": current.get("type"),
                            "language": "",
                            "priority": str(current.get("priority")),
                        },
                    )

    def put_doc(self, doc_id, body):
        self.market.request("PUT", "/api/v1/account/projects/%d/docs/%d" % (self.project_id, doc_id), body)

    def desired_project(self):
        spec = dict(self.project_json)
        spec["description"] = read_bytes(
            os.path.join(self.root, "marketplace", spec.pop("descriptionFile"))
        ).decode("utf-8").strip()
        errors = []
        if not 100 <= len(spec["description"]) <= 6000:
            errors.append("description must be 100..6000 chars (got %d)" % len(spec["description"]))
        if not 9 <= len(spec.get("shortDescription") or "") <= 40:
            errors.append("shortDescription must be 9..40 chars")
        if "<script" in spec["description"].lower():
            errors.append("description must not contain <script>")
        if errors:
            raise SyncError("marketplace/project.json is invalid: " + "; ".join(errors))
        return spec

    def sync_project(self):
        spec = self.desired_project()
        mk = os.path.join(self.root, "marketplace")
        images = {}
        for key, filename in (("iconImageId", "icon.png"), ("bannerImageId", "banner.png")):
            path = os.path.join(mk, filename)
            current = self.project.get({"iconImageId": "iconImage", "bannerImageId": "bannerImage"}[key]) or {}
            media = self.media_for(path, current.get("id"))
            if media["id"] != current.get("id"):
                self.note("%s changed" % filename)
            images[key] = media["id"]
        spec.update(images)
        current = self.project
        actual = {
            "projectName": current.get("displayName"),
            "packageName": current.get("packageName"),
            "iconImageId": (current.get("iconImage") or {}).get("id"),
            "bannerImageId": (current.get("bannerImage") or {}).get("id"),
            "introYouTubeVideoId": current.get("introYouTubeVideoId") or None,
            "categoryId": (current.get("category") or {}).get("id"),
            "tags": sorted(current.get("tagNames") or []),
            "price": float(current.get("price") or 0),
            "originalPrice": current.get("originalPrice"),
            "shortDescription": current.get("shortDescription"),
            "description": (current.get("description") or "").strip(),
        }
        wanted = dict(spec)
        wanted["introYouTubeVideoId"] = wanted.get("introYouTubeVideoId") or None
        wanted["tags"] = sorted(wanted.get("tags") or [])
        wanted["price"] = float(wanted.get("price") or 0)
        wanted.setdefault("originalPrice", None)
        changed = [k for k in actual if actual[k] != wanted.get(k)]
        if not changed:
            return
        self.record("update project fields: " + ", ".join(changed))
        if "description" in changed:
            self.show_diff("description", actual["description"], wanted["description"])
        for key in changed:
            if key not in ("description",):
                print("      %s: %r -> %r" % (key, actual[key], wanted.get(key)))
        if not self.dry_run:
            self.market.request("PUT", "/api/v1/account/projects/%d" % self.project_id, spec)

    def update_media(self, media, group=None, description=None):
        group = media.get("groupName") or "" if group is None else group
        description = media.get("description") or "" if description is None else description
        body = urllib.parse.urlencode(
            {
                "alternativeText": media.get("alternativeText") or "",
                "title": media.get("title") or "",
                "caption": media.get("caption") or "",
                "description": description,
                "groupName": group,
                "fileSize": media.get("size") or 0,
                "notPublic": str(not media.get("publicMedia", True)).lower(),
                "accessToOwnerOnly": str(bool(media.get("accessToOwnerOnly"))).lower(),
            }
        ).encode()
        self.market.request(
            "PUT", "/api/v1/media/" + media["name"], body, "application/x-www-form-urlencoded; charset=UTF-8"
        )
        media["groupName"] = group
        media["description"] = description

    def sync_gallery(self):
        shots = os.path.join(self.root, "docs", "screenshots")
        files = sorted(
            f for f in os.listdir(shots)
            if f.lower().endswith(IMAGE_EXTENSIONS) and os.path.isfile(os.path.join(shots, f))
        )
        if len(files) > GALLERY_MAX:
            self.note("docs/screenshots has %d images; only the first %d are used" % (len(files), GALLERY_MAX))
            files = files[:GALLERY_MAX]
        keep = set()
        for filename in files:
            media = self.media_for(os.path.join(shots, filename))
            keep.add(media["name"])
            if media.get("groupName") == GALLERY_GROUP:
                continue
            self.record("add gallery image %s" % filename)
            if not self.dry_run:
                self.market.request("PUT", "/api/v1/account/projects/%d/medias/%d" % (self.project_id, media["id"]), {})
                self.update_media(media, group=GALLERY_GROUP)
        for media in list(self.load_media()):
            if media.get("groupName") == GALLERY_GROUP and media["name"] not in keep:
                self.record("remove gallery image %s" % (media.get("originalName") or media["name"]))
                if not self.dry_run:
                    self.market.request(
                        "DELETE", "/api/v1/account/projects/%d/medias/%d" % (self.project_id, media["id"])
                    )
                    self.update_media(media, group="")

    def run(self):
        self.sync_project()
        self.sync_docs()
        self.sync_gallery()


def write_summary(sync, error, dry_run):
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    lines = ["### Market sync: s3-storage" + (" (dry run)" if dry_run else ""), ""]
    if error:
        lines.append("- Failed: " + error)
    elif sync is None or not sync.changes:
        lines.append("- No changes: the market page already matches the repository.")
    else:
        lines.extend("- " + change for change in sync.changes)
    if sync is not None:
        lines.extend("- Note: " + note for note in sync.notes)
    if path:
        with open(path, "a") as handle:
            handle.write("\n".join(lines) + "\n")


def main():
    parser = argparse.ArgumentParser(description="Sync the S3 Storage market page from the repository.")
    parser.add_argument("--dry-run", action="store_true", help="print the diff, change nothing")
    parser.add_argument("--root", default=".", help="repository root (default: current directory)")
    args = parser.parse_args()
    sync = None
    try:
        sync = Sync(os.path.abspath(args.root), args.dry_run)
        sync.run()
    except SyncError as error:
        print("::error::" + str(error))
        write_summary(sync, str(error), args.dry_run)
        sys.exit(1)
    if not sync.changes:
        print("No changes: the market page already matches the repository.")
    write_summary(sync, None, args.dry_run)


if __name__ == "__main__":
    main()
