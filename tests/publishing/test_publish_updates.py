import hashlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET
import zipfile

spec = importlib.util.spec_from_file_location("publisher", Path(__file__).resolve().parents[2] / "scripts/publish-updates.py")
p = importlib.util.module_from_spec(spec)
spec.loader.exec_module(p)


def archive(version="1.4.2.202611281453", extra=None, missing_plugin=False):
    binary = b"jar-placeholder"
    content = f"<repository><units><unit id='org.codexide' version='{version}'/><unit id='org.codexide.feature.feature.group' version='{version}'/></units></repository>"
    artifacts = f"<repository><artifacts><artifact classifier='osgi.bundle' id='org.codexide' version='{version}'/><artifact classifier='org.eclipse.update.feature' id='org.codexide.feature' version='{version}'/></artifacts></repository>"
    output = io.BytesIO()
    with zipfile.ZipFile(output, "w") as z:
        for name, text in (("content", content), ("artifacts", artifacts)):
            nested = io.BytesIO()
            with zipfile.ZipFile(nested, "w") as metadata:
                metadata.writestr(name + ".xml", text)
            z.writestr(name + ".jar", nested.getvalue())
        if not missing_plugin:
            z.writestr(f"plugins/org.codexide_{version}.jar", binary)
        z.writestr(f"features/org.codexide.feature_{version}.jar", binary)
        if extra:
            z.writestr(extra, b"unexpected")
    return output.getvalue()


def release(tag, data, *, beta=True, draft=False, published=True):
    return {"tag_name": tag, "prerelease": beta, "draft": draft, "published_at": "2026-11-28" if published else None,
            "assets": [{"name": "CodexIDE_update_site.zip", "digest": "sha256:" + hashlib.sha256(data).hexdigest()}]}


class PublisherTests(unittest.TestCase):
    def test_withdrawn_versions_never_reach_any_channel_or_download(self):
        good = archive("1.4.3.202611281548")
        versions = [release("v1.4.3", good, beta=False)]
        for tag in ("v1.4.6", "v1.4.6-beta.1", "v1.5.0", "v1.5.1", "1.5.0", "v1.5.1-beta.1"):
            bad = release(tag, b"broken", beta=False)
            # Withdrawal must happen before even validating/downloading an installer.
            bad["assets"].append({"name": "duplicate_update_site.zip"})
            versions.append(bad)
        downloads = []
        def fetch(url):
            self.assertIn("/v1.4.3/", url)
            downloads.append(url)
            return good
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp) / "site"
            manifest = p.build_site("petr-toman/CodexIDE", versions, root, fetch)
            self.assertEqual([item["tag"] for item in manifest], ["v1.4.3"])
            self.assertEqual(len(downloads), 1)
            for channel in ("beta", "stable", "latest"):
                entries = ET.parse(root / "updates" / channel / "compositeContent.xml").findall("./children/child")
                self.assertEqual([entry.get("location") for entry in entries], ["../releases/v1.4.3"])
            self.assertFalse((root / "updates/releases/v1.5.0").exists())
            self.assertFalse(p.is_withdrawn({"tag_name": "v1.5.10"}))

    def test_published_channels_preserve_versioned_repositories(self):
        beta = archive()
        stable = archive("1.4.1.202611271200")
        releases = [release("v1.4.2-beta.1", beta), release("v1.4.1", stable, beta=False),
                    release("v1.4.3-beta.1", beta, draft=True)]
        downloads = []
        def fetch(url):
            downloads.append(url)
            return beta if "v1.4.2-beta.1/" in url else stable
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp) / "site"
            manifest = p.build_site("petr-toman/CodexIDE", releases, root, fetch)
            self.assertEqual(len(downloads), 2)
            self.assertEqual(len(manifest), 2)
            def children(channel):
                return [e.get("location") for e in ET.parse(root / "updates" / channel / "compositeContent.xml").findall("./children/child")]
            self.assertEqual(children("stable"), ["../releases/v1.4.1"])
            self.assertEqual(children("latest"), children("stable"))
            self.assertEqual(children("beta"), ["../releases/v1.4.1", "../releases/v1.4.2-beta.1"])
            self.assertEqual((root / "updates/releases/v1.4.2-beta.1/plugins/org.codexide_1.4.2.202611281453.jar").read_bytes(), b"jar-placeholder")
            self.assertTrue((root / ".nojekyll").exists())
            self.assertEqual(json.loads((root / "releases.json").read_text())[1]["sha256"], hashlib.sha256(beta).hexdigest())
            for channel in ("beta", "stable", "latest"):
                self.assertIn("compositeArtifacts.xml", (root / "updates" / channel / "p2.index").read_text())

    def test_beta_does_not_become_stable(self):
        data = archive()
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp) / "site"
            p.build_site("petr-toman/CodexIDE", [release("v1.4.2-beta.1", data)], root, lambda url: data)
            self.assertEqual(ET.parse(root / "updates/stable/compositeContent.xml").find("children").get("size"), "0")
            self.assertIn("No stable release", (root / "updates/stable/index.html").read_text())

    def test_digest_tag_and_binaries(self):
        with self.assertRaisesRegex(ValueError, "checksum mismatch"):
            p.validate_archive(archive(), "v1.4.2-beta.1", "sha256:" + "0" * 64)
        with self.assertRaisesRegex(ValueError, "does not match"):
            p.validate_archive(archive(), "v1.5.0")
        with self.assertRaisesRegex(ValueError, "Missing p2 binary"):
            p.validate_archive(archive(missing_plugin=True), "v1.4.2-beta.1")

    def test_unsafe_or_outer_archives_are_rejected(self):
        for entry in ("../escape", "/escape", "plugins/../escape.jar", "site.zip", "index.html"):
            with self.subTest(entry=entry), self.assertRaises(ValueError):
                p.validate_archive(archive(extra=entry), "v1.4.2-beta.1")

    def test_ambiguous_release_is_rejected(self):
        item = release("v1.4.2-beta.1", archive())
        item["assets"].append({"name": "another_update-site.zip"})
        with self.assertRaisesRegex(ValueError, "multiple"):
            p.installer_asset(item)

    def test_no_release_does_not_clear_existing_site(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root / "index.html").write_text("existing")
            with self.assertRaises(ValueError):
                p.build_site("petr-toman/CodexIDE", [], root)
            self.assertEqual((root / "index.html").read_text(), "existing")

    def test_api_pagination_and_draft_filter(self):
        page = [release("v1.4.2-beta.1", archive()) for _ in range(100)]
        with patch.object(p, "request_bytes", side_effect=[json.dumps(page).encode(), json.dumps([release("v1.4.3-beta.1", archive(), draft=True)]).encode()]) as fetch:
            result = p.published_releases("petr-toman/CodexIDE", "test-token")
            self.assertEqual(len(result), 100)
            self.assertEqual(fetch.call_count, 2)
            self.assertTrue(all(call.kwargs["token"] == "test-token" for call in fetch.call_args_list))


if __name__ == "__main__":
    unittest.main()
