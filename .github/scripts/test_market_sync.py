import importlib.util
import json
import os
import re
import tempfile
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
SPEC = importlib.util.spec_from_file_location("market_sync", os.path.join(HERE, "market-sync.py"))
ms = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(ms)

TITLES = {
    "bat-dau-nhanh": ("Bắt đầu nhanh với S3 Storage", "Get started with S3 Storage"),
    "ket-noi-minio-aws-wasabi": ("Kết nối MinIO, AWS S3 và Wasabi", "Connect MinIO, AWS S3 and Wasabi"),
    "file-cong-khai-va-rieng-tu": ("File công khai và riêng tư", "Public and private files"),
    "gioi-han-va-xu-ly-su-co": ("Giới hạn và xử lý sự cố", "Limits and troubleshooting"),
}


class FakeMarket:
    def __init__(self, docs):
        self.docs = {d["id"]: dict(d) for d in docs}
        self.calls = []

    def pages(self, path):
        return [{k: v for k, v in d.items() if k != "content"} for d in self.docs.values()]

    def request(self, method, path, body=None, content_type=None):
        self.calls.append((method, path))
        if method == "POST":
            new_id = max(list(self.docs) + [0]) + 1
            slug = re.sub(r"\W+", "-", body["title"].lower()).strip("-")
            self.docs[new_id] = dict(body, id=new_id, slug=slug, type=body["postType"])
            return {}
        doc_id = int(re.search(r"/docs/(\d+)", path).group(1))
        if method == "PUT":
            self.docs[doc_id].update(title=body["title"], content=body["content"], status=body["status"])
            return {}
        return {"title": self.docs[doc_id]["title"], "content": self.docs[doc_id]["content"]}


def live_doc(doc_id, slug, title, content, status="PUBLISHED", priority=1):
    return {
        "id": doc_id, "slug": slug, "title": title, "content": content,
        "status": status, "type": "PROJECT_DOCUMENT", "priority": priority,
    }


class SyncDocsTest(unittest.TestCase):
    def setUp(self):
        self.root = tempfile.TemporaryDirectory()
        self.addCleanup(self.root.cleanup)
        for folder, (vi, en) in TITLES.items():
            path = os.path.join(self.root.name, "marketplace", folder)
            os.makedirs(path)
            with open(os.path.join(path, "meta.json"), "w", encoding="utf-8") as handle:
                json.dump({"titles": {"default": vi, "en": en}}, handle)

    def sync(self, market, dry_run=False):
        sync = ms.Sync.__new__(ms.Sync)
        sync.root = self.root.name
        sync.dry_run = dry_run
        sync.market = market
        sync.project_id = 1
        sync.changes = []
        sync.notes = []
        sync.doc_links = {}
        sync.convert = lambda file, fixed=None: (fixed or "S3 Storage architecture", "body " + file)
        return sync

    def market_docs(self):
        docs = [live_doc(1, "s3-storage-architecture", "S3 Storage architecture", "body docs/architecture.md", priority=5)]
        docs[0]["type"] = "PROJECT_TECHNICAL_DOCUMENT"
        for i, (folder, (_, en)) in enumerate(TITLES.items()):
            docs.append(live_doc(10 + i, "slug-" + str(i), en, "body marketplace/%s/content.en.md" % folder, priority=i + 1))
        return docs

    def test_english_title_updates_instead_of_creating(self):
        docs = self.market_docs()
        docs[1]["content"] = "old"
        market = FakeMarket(docs)
        sync = self.sync(market)
        sync.sync_docs()
        self.assertFalse([c for c in sync.changes if c.startswith("create")])
        self.assertFalse([m for m, _ in market.calls if m == "POST"])
        self.assertTrue(any(c.startswith("update doc bat-dau-nhanh") for c in sync.changes))
        self.assertEqual("slug-0", market.docs[10]["slug"])
        self.assertEqual(TITLES["bat-dau-nhanh"][1], market.docs[10]["title"])
        self.assertEqual("slug-0", sync.doc_links["docs/user-guide.en.md"])

    def test_second_run_reports_nothing(self):
        market = FakeMarket(self.market_docs())
        sync = self.sync(market, dry_run=True)
        sync.sync_docs()
        self.assertEqual([], sync.changes)

    def test_empty_market_creates_each_doc_once(self):
        market = FakeMarket([])
        sync = self.sync(market)
        sync.sync_docs()
        creates = [c for c in sync.changes if c.startswith("create")]
        self.assertEqual(5, len(creates))
        self.assertEqual(5, len([m for m, _ in market.calls if m == "POST"]))

    def test_archived_doc_is_ignored(self):
        docs = self.market_docs()
        docs[1]["status"] = "ARCHIVED"
        sync = self.sync(FakeMarket(docs), dry_run=True)
        sync.sync_docs()
        self.assertTrue(any(c.startswith("create doc bat-dau-nhanh") for c in sync.changes))

    def test_two_live_matches_stop_the_sync(self):
        docs = self.market_docs()
        docs.append(live_doc(99, "duplicate", TITLES["bat-dau-nhanh"][0], "x"))
        sync = self.sync(FakeMarket(docs), dry_run=True)
        with self.assertRaises(ms.SyncError):
            sync.sync_docs()


if __name__ == "__main__":
    unittest.main()
