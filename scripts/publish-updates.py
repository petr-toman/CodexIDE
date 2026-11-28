#!/usr/bin/env python3
"""Publish Eclipse p2 release archives as a static GitHub Pages update site.

Only published Releases are used; no plugin is rebuilt. Uses Python's standard library.
"""
from __future__ import annotations

import argparse
import hashlib
import html
import io
import json
import lzma
import os
from pathlib import Path, PurePosixPath
import re
import stat
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

MAX_ARCHIVE = 100 * 1024 * 1024
MAX_EXPANDED = 300 * 1024 * 1024
TAG = re.compile(r"^v?(\d+\.\d+\.\d+)(?:[-+][A-Za-z0-9.-]+)?$")
ASSET = re.compile(r"(?:update[-_]site).*\.zip$", re.IGNORECASE)
# Withdrawn after user testing. Keep release assets/history, but never offer these builds
# through beta/stable/latest again (including prerelease tag variants of the same version).
WITHDRAWN_VERSIONS = frozenset({"1.4.6", "1.5.0", "1.5.1"})
METADATA = {"p2.index", "content.jar", "content.xml", "content.xml.xz",
            "artifacts.jar", "artifacts.xml", "artifacts.xml.xz"}


def is_withdrawn(release: dict) -> bool:
    match = TAG.fullmatch(release.get("tag_name", ""))
    return bool(match and match.group(1) in WITHDRAWN_VERSIONS)


def request_bytes(url: str, *, token: str | None = None, limit: int = MAX_ARCHIVE) -> bytes:
    headers = {"User-Agent": "CodexIDE-update-site"}
    if token:
        headers["Authorization"] = "Bearer " + token
        headers["Accept"] = "application/vnd.github+json"
    with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=60) as response:
        data = response.read(limit + 1)
    if len(data) > limit:
        raise ValueError("Response exceeds allowed size")
    return data


def published_releases(repository: str, token: str | None = None) -> list[dict]:
    if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", repository):
        raise ValueError("Expected owner/repository")
    result = []
    for page in range(1, 101):
        url = f"https://api.github.com/repos/{repository}/releases?per_page=100&page={page}"
        batch = json.loads(request_bytes(url, token=token, limit=10 * 1024 * 1024))
        if not isinstance(batch, list):
            raise ValueError("GitHub did not return a release list")
        result.extend(r for r in batch if not r.get("draft") and r.get("published_at"))
        if len(batch) < 100:
            return result
    raise ValueError("Too many release pages; refusing to silently truncate the update site")


def installer_asset(release: dict) -> dict | None:
    candidates = [a for a in release.get("assets", []) if ASSET.search(a.get("name", ""))]
    if len(candidates) > 1:
        raise ValueError(f"Release {release['tag_name']} has multiple update-site ZIPs; keep one installer per release")
    return candidates[0] if candidates else None


def metadata(files: dict[str, bytes], name: str) -> ET.Element:
    if name + ".jar" in files:
        with zipfile.ZipFile(io.BytesIO(files[name + ".jar"])) as archive:
            info = archive.getinfo(name + ".xml")
            if info.file_size > 20 * 1024 * 1024:
                raise ValueError("p2 metadata is too large")
            data = archive.read(info)
    elif name + ".xml" in files:
        data = files[name + ".xml"]
    elif name + ".xml.xz" in files:
        decoder = lzma.LZMADecompressor()
        data = decoder.decompress(files[name + ".xml.xz"], max_length=20 * 1024 * 1024 + 1)
        if not decoder.eof or len(data) > 20 * 1024 * 1024:
            raise ValueError("p2 metadata is too large")
    else:
        raise ValueError(f"Missing {name} p2 metadata")
    return ET.fromstring(data)


def validate_archive(data: bytes, tag: str, digest: str | None = None) -> tuple[dict[str, bytes], str]:
    match = TAG.fullmatch(tag)
    if not match:
        raise ValueError(f"Release tag must contain a version such as v1.4.2-beta.1: {tag}")
    checksum = hashlib.sha256(data).hexdigest()
    if digest and digest != "sha256:" + checksum:
        raise ValueError(f"Release ZIP checksum mismatch: {tag}")
    if len(data) > MAX_ARCHIVE:
        raise ValueError("Release ZIP is too large")
    files = {}
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        infos = archive.infolist()
        if len(infos) > 4096 or sum(info.file_size for info in infos) > MAX_EXPANDED:
            raise ValueError("Release ZIP exceeds extraction limits")
        for info in infos:
            name = info.filename
            path = PurePosixPath(name)
            if path.is_absolute() or ".." in path.parts or "\\" in name or ":" in name or (not info.is_dir() and path.as_posix() != name):
                raise ValueError("Unsafe archive path")
            if stat.S_ISLNK(info.external_attr >> 16):
                raise ValueError("Archive symlinks are not allowed")
            if info.is_dir():
                continue
            if name not in METADATA and not (len(path.parts) == 2 and path.parts[0] in {"plugins", "features"} and name.endswith(".jar")):
                raise ValueError(f"Unexpected archive entry {name}; use the inner p2 update-site ZIP")
            if name in files:
                raise ValueError("Duplicate archive entry")
            files[name] = archive.read(info)
    content, artifacts = metadata(files, "content"), metadata(files, "artifacts")
    bundles = [u for u in content.findall("./units/unit") if u.get("id") == "org.codexide"]
    features = [u for u in content.findall("./units/unit") if u.get("id") == "org.codexide.feature.feature.group"]
    if len(bundles) != 1 or len(features) != 1:
        raise ValueError("Archive is not a CodexIDE p2 repository")
    version = bundles[0].get("version", "")
    if not (version == match.group(1) or version.startswith(match.group(1) + ".")):
        raise ValueError(f"Release tag {tag} does not match plugin version {version}")
    if features[0].get("version") != version:
        raise ValueError("Feature and plugin versions do not match")
    found = set()
    for artifact in artifacts.findall("./artifacts/artifact"):
        classifier, identifier, aversion = (artifact.get(k, "") for k in ("classifier", "id", "version"))
        if classifier not in {"osgi.bundle", "org.eclipse.update.feature"}:
            raise ValueError("Unexpected p2 artifact classifier")
        folder = "plugins" if classifier == "osgi.bundle" else "features"
        location = f"{folder}/{identifier}_{aversion}.jar"
        if location not in files:
            raise ValueError(f"Missing p2 binary: {location}")
        found.add((classifier, identifier, aversion))
    if ("osgi.bundle", "org.codexide", version) not in found or ("org.eclipse.update.feature", "org.codexide.feature", version) not in found:
        raise ValueError("Missing CodexIDE plugin/feature artifacts")
    return files, version


def write_composite(folder: Path, name: str, children: list[str]) -> None:
    folder.mkdir(parents=True, exist_ok=True)
    for kind in ("Content", "Artifacts"):
        root = ET.Element("repository", {"name": name, "type": f"org.eclipse.equinox.internal.p2.metadata.repository.CompositeMetadataRepository" if kind == "Content"
                                        else "org.eclipse.equinox.internal.p2.artifact.repository.CompositeArtifactRepository", "version": "1.0.0"})
        properties = ET.SubElement(root, "properties", {"size": "1"})
        # Deterministic content: immutable release directories carry the actual bundle versions.
        ET.SubElement(properties, "property", {"name": "p2.compressed", "value": "false"})
        entries = ET.SubElement(root, "children", {"size": str(len(children))})
        for child in children:
            ET.SubElement(entries, "child", {"location": child})
        pi = f"<?composite{'Metadata' if kind == 'Content' else 'Artifact'}Repository version='1.0.0.0'?>\n"
        (folder / f"composite{kind}.xml").write_text("<?xml version='1.0' encoding='UTF-8'?>\n" + pi + ET.tostring(root, encoding="unicode"), encoding="utf-8")
    (folder / "p2.index").write_text("version=1\nmetadata.repository.factory.order=compositeContent.xml,\\!\nartifact.repository.factory.order=compositeArtifacts.xml,\\!\n", encoding="utf-8")


def build_site(repository: str, releases: list[dict], output: Path, fetch=request_bytes) -> list[dict]:
    if output.exists() and any(output.iterdir()):
        raise ValueError("Output directory must be empty")
    output.mkdir(parents=True, exist_ok=True)
    manifest = []
    seen = set()
    for release in sorted(releases, key=lambda r: r.get("tag_name", "")):
        if release.get("draft") or not release.get("published_at") or is_withdrawn(release):
            continue
        asset = installer_asset(release)
        if asset is None:
            continue
        tag = release["tag_name"]
        if tag in seen:
            raise ValueError("Duplicate release tag")
        seen.add(tag)
        # Public download only; never send the GitHub API token through asset redirects.
        url = f"https://github.com/{repository}/releases/download/{urllib.parse.quote(tag, safe='')}/{urllib.parse.quote(asset['name'], safe='')}"
        data = fetch(url)
        files, version = validate_archive(data, tag, asset.get("digest"))
        folder = output / "updates" / "releases" / tag
        folder.mkdir(parents=True)
        for name, content in files.items():
            dest = folder / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(content)
        manifest.append({"tag": tag, "prerelease": bool(release.get("prerelease")), "version": version,
                         "asset": asset["name"], "download": url, "sha256": hashlib.sha256(data).hexdigest(),
                         "release": f"https://github.com/{repository}/releases/tag/{urllib.parse.quote(tag, safe='')}"})
    if not manifest:
        raise ValueError("No published CodexIDE update-site ZIP found; keep the previous site unchanged")
    all_children = ["../releases/" + item["tag"] for item in manifest]
    stable = ["../releases/" + item["tag"] for item in manifest if not item["prerelease"]]
    for channel, children in (("beta", all_children), ("stable", stable), ("latest", stable)):
        write_composite(output / "updates" / channel, "CodexIDE " + channel, children)
        message = "Add this page's URL in Eclipse: Help → Install New Software → Add."
        if not children:
            message = "No stable release yet. Use the beta update site."
        (output / "updates" / channel / "index.html").write_text(
            "<!doctype html><meta charset='utf-8'><title>CodexIDE " + channel + "</title><h1>CodexIDE " + channel + "</h1><p>" + message
            + "</p><p><a href='../beta/'>Beta update site</a> · <a href='../../'>Overview</a></p>", encoding="utf-8")
    rows = "".join(f"<tr><td>{html.escape(item['tag'])}</td><td>{'Beta' if item['prerelease'] else 'Stable'}</td><td><a href='{html.escape(item['release'], quote=True)}'>Release</a></td></tr>" for item in manifest)
    (output / "index.html").write_text("""<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>CodexIDE Eclipse update sites</title>
<style>body{font:17px system-ui;max-width:850px;margin:4rem auto;padding:0 1.2rem;line-height:1.6}code{background:#eef2f6;padding:.25rem}td,th{text-align:left;padding:.4rem 1rem .4rem 0}a{color:#155bb5}</style>
<h1>CodexIDE for Eclipse</h1><p>Community fork · Eclipse p2 update sites</p>
<p>In Eclipse choose <strong>Help → Install New Software → Add…</strong> and paste the address of a channel below. Select CodexIDE Community Fork, install and restart.</p>
<ul><li><a href="updates/beta/">Beta channel</a> — published beta and stable releases</li><li><a href="updates/stable/">Stable channel</a> — stable releases only</li><li><a href="updates/latest/">Latest</a> — alias of the stable channel</li></ul>
<p>No stable release is listed until one is published. These are p2 repositories, not ZIP download links. For later updates use <strong>Help → Check for Updates</strong>.</p>
<p>Requires Java 21+, Eclipse 2025-12+ and an authenticated Codex CLI. SAP ADT/MCP is configured separately.</p>
<table><tr><th>Version</th><th>Channel</th><th>Downloads</th></tr>""" + rows + f"</table><p><a href='https://github.com/{repository}'>Source and instructions</a></p></html>", encoding="utf-8")
    (output / "releases.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    (output / ".nojekyll").write_text("")
    return manifest


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--repository", default=os.environ.get("GITHUB_REPOSITORY", "petr-toman/CodexIDE"))
    parser.add_argument("--output", type=Path, default=Path("_site"))
    args = parser.parse_args()
    releases = published_releases(args.repository, os.environ.get("GITHUB_TOKEN"))
    for release in releases:
        if is_withdrawn(release):
            print(f"Skipping withdrawn version: {release['tag_name']}")
    items = build_site(args.repository, releases, args.output)
    for item in items:
        print(f"Published p2 input: {item['tag']} → {item['version']}")
    print(f"Prepared {len(items)} release repositories in {args.output}")


if __name__ == "__main__":
    main()
