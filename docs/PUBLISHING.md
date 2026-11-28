# Publishing Eclipse update sites

The public p2 site is hosted by GitHub Pages at:

- Beta: <https://petr-toman.github.io/CodexIDE/updates/beta/>
- Stable: <https://petr-toman.github.io/CodexIDE/updates/stable/>
- Latest stable alias: <https://petr-toman.github.io/CodexIDE/updates/latest/>
- Overview: <https://petr-toman.github.io/CodexIDE/>

These URLs become available after the one-time Pages setup and a successful deployment below.
The beta channel contains published prereleases and full releases. Stable/latest contain only
full releases; they deliberately remain empty while the project has only beta releases.
A release name such as `v1.4.2-beta.1` is supported; version numbers must match the plugin's
major/minor/patch version inside its p2 metadata.

## One-time repository setup

1. Open **Settings → Pages** in `petr-toman/CodexIDE`.
2. Under **Build and deployment → Source**, choose **GitHub Actions**.
3. Open **Actions → Publish Eclipse update sites → Run workflow**, choose **main**, and run it.
   This bootstraps the site from releases that were published before the workflow existed.
   A push modifying the publisher/workflow also starts this preparation automatically.
4. Wait for both **prepare** and **deploy** to succeed, then check the beta URL in Eclipse.

No extra personal access token or password is required. The workflow uses `contents: read`
to read release metadata and `pages: write` / `id-token: write` only in the deploy job.
The normal GitHub Actions token cannot enable Pages for the first time; that is a repository
administrator setting. If deployment protection is configured on the `github-pages` environment,
allow the branches/tags intended to publish, according to the repository's policy.

## Withdrawn releases and current baseline

The plugin source was restored to **1.4.3** before starting the narrow **1.4.4** paperclip iteration (user-tested), followed by **1.4.5 candidate**. Versions **1.5.0 and 1.5.1**
were withdrawn after user testing; the rejected **1.4.6 candidate must not be published**. `WITHDRAWN_VERSIONS` in `scripts/publish-updates.py`
excludes those version cores (including prerelease tag variants) before inspecting/downloading
release assets. They never enter beta/stable/latest or the public releases manifest.
Git history and original GitHub release assets remain available as archives.

Deploying the channel rollback does not downgrade installed clients. Use Eclipse's
**Installation Details → Installation History → Revert**, or uninstall just the plugin and
install the original 1.4.3 release ZIP. Do not replace the 1.4.3 release asset with a fresh build.
Future work starts from 1.4.3 in small increments and must use a new version for each released binary.

## Every subsequent release

1. Build and test the plugin. Increase its OSGi version for a new binary release.
2. Create a GitHub Release from the matching tag/commit.
3. Attach **one** standalone update-site ZIP to that release. Its filename must contain
   `update_site` or `update-site` and end in `.zip` (for example,
   `CodexIDE_1.4.3_update_site.zip`). Do not attach the outer GitHub Actions artifact ZIP.
4. Mark beta releases as **pre-release**; leave that option off only for a full stable release.
5. Publish. **Publish Eclipse update sites** runs automatically and replaces the Pages site.
   Published/edited/deleted/unpublished release events rebuild the channel listing.
6. Verify the workflow result. Users keep the same channel URL and use **Check for Updates**.

The publisher downloads the exact released ZIP; it does not rebuild an installer with a different
qualifier. Do not overwrite binaries under an existing release/version. Publish a new version
instead so cached p2 metadata continues to identify the same binaries. Archive-only releases
without an installer are skipped; multiple installer ZIPs or malformed archives stop publication.

## Publishing 1.4.9 after manual verification

Do not publish 1.4.6. First verify new conversations with all Codex tabs closed, after restarting
with a hidden dock, via the main toolbar and after History double-click in macOS Eclipse.
The maintainer verified and published 1.4.8. For 1.4.9, check the top-right connection icon,
its state tooltip and reconnect with multiple open conversations and an unsent draft. Also
check the retained modes, model inheritance, CLI configuration editor and local attachments. Then create
tag/release **v1.4.9** from the 1.4.9 commit on `main` and attach
**CodexIDE_1.4.9_update_site.zip**. Leave **Set as a pre-release** unchecked.
One full release is included in **beta**, **stable** and **latest** automatically; do not
publish separate beta/stable ZIPs or rebuild the same version with another qualifier.
After the publication workflow succeeds, an existing 1.4.2 installation can use
**Help → Check for Updates** with either channel enabled.

## Repository layout and verification

Each release is extracted beneath `updates/releases/<tag>/`. The channel directories contain
p2 composite metadata pointing to those version directories, so old binaries remain available
while their releases are still published. GitHub's `/releases/latest` redirect is not used and
cannot accidentally promote a prerelease into the stable channel.

`scripts/publish-updates.py` checks the asset's SHA-256 digest when GitHub supplies one, rejects
unsafe/unexpected ZIP entries, verifies plugin/feature versions, and verifies the referenced JARs
exist before creating a Pages artifact. API credentials are not sent to public asset downloads.
All public releases are read with pagination. Rebuilding from Releases preserves both channels
without relying on a previous runner's filesystem or cache.

```sh
python -m unittest discover -s tests/publishing -v
python scripts/publish-updates.py --repository petr-toman/CodexIDE --output /tmp/codexide-site
```

The output directory must be empty. `CodexIDE-Pages-preview` is uploaded before the deployment
step, so the complete site can be reviewed even if Pages is not yet enabled. The separate
`github-pages` artifact is used by `actions/deploy-pages`.

Local verification on 2026-11-28 covered unit tests, the real public `v1.4.2-beta.1` asset and an
Eclipse p2/Tycho mirror of the generated beta composite (metadata and both plugin/feature JARs).
A live deployment must still succeed before calling the public URL ready.
