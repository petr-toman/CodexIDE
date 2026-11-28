#!/usr/bin/env python3
"""Launch a real, isolated Eclipse workbench from Tycho's resolved bundles (Linux/Xvfb)."""
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile
import hashlib
import urllib.request

root = Path(__file__).resolve().parent.parent
repo = Path(os.environ.get('MAVEN_REPO', str(Path.home() / '.m2/repository'))) / 'p2/osgi/bundle'
target = root / 'target/workbench-tests'
target.mkdir(parents=True, exist_ok=True)
launcher = target / 'org.eclipse.equinox.launcher-1.7.0.jar'
if not launcher.exists():
    url = 'https://repo.maven.apache.org/maven2/org/eclipse/platform/org.eclipse.equinox.launcher/1.7.0/org.eclipse.equinox.launcher-1.7.0.jar'
    with urllib.request.urlopen(url, timeout=30) as response:
        data = response.read()
    launcher.write_bytes(data)
if hashlib.sha256(launcher.read_bytes()).hexdigest() != '2f17d3426213c718fb6ded465280e5303ff9176cb5b97df2177f178224b5d09b':
    raise SystemExit('Eclipse launcher checksum mismatch')
fragment = target / 'org.codexide.workbench.tests.jar'
with zipfile.ZipFile(fragment, 'w', zipfile.ZIP_DEFLATED) as z:
    z.writestr('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\nBundle-ManifestVersion: 2\nBundle-SymbolicName: org.codexide.workbench.tests;singleton:=true\nBundle-Version: 1.0.0\nFragment-Host: org.codexide\nBundle-RequiredExecutionEnvironment: JavaSE-21\n\n')
    z.write(root / 'tests/workbench/plugin.xml', 'fragment.xml')
    for source in (root / 'target/regression-tests').rglob('*.class'):
        z.write(source, str(source.relative_to(root / 'target/regression-tests')))

bundles = []
framework = None
for p in sorted(repo.glob('*/*/*.jar')):
    name = p.parent.parent.name
    if '.source' in name or any(x in name for x in ['.cocoa', '.win32', '.macosx', '.aarch64', '.ppc64le', '.riscv64']):
        continue
    if name.startswith('org.eclipse.tests.') or name in ['org.eclipse.equinox.transforms.hook', 'org.eclipse.equinox.weaving.hook']:
        continue
    if name == 'org.eclipse.osgi':
        framework = p
        continue
    start = '@2:start' if name in ['org.eclipse.equinox.common', 'org.eclipse.equinox.registry', 'org.eclipse.equinox.event', 'org.apache.felix.scr', 'org.eclipse.core.runtime'] else '@4'
    bundles.append('reference:' + p.as_uri() + start)
version = next(line.split(': ', 1)[1].removesuffix('.qualifier') for line in (root / 'META-INF/MANIFEST.MF').read_text().splitlines() if line.startswith('Bundle-Version:'))
plugin = root / 'target' / f'org.codexide-{version}-SNAPSHOT.jar'
bundles += ['reference:' + plugin.as_uri() + '@4', 'reference:' + fragment.as_uri() + '@4']
if framework is None:
    raise SystemExit('Build and compile the regression tests first.')

with tempfile.TemporaryDirectory(prefix='codexide-workbench-') as temporary:
    run = Path(temporary)
    config = run / 'configuration'
    config.mkdir()
    (config / 'config.ini').write_text('osgi.bundles=' + ','.join(bundles) + '\nosgi.bundles.defaultStartLevel=4\nosgi.framework=' + framework.as_uri() + '\nosgi.noShutdown=false\n', encoding='utf-8')
    command = ['java', '-jar', str(launcher), '-configuration', str(config), '-data', str(run / 'workspace'), '-application', 'org.codexide.application', '-consoleLog', '-nosplash']
    for extra in [[], ['--restore-test']]:
        log = target / ('restored.log' if extra else 'fresh.log')
        with log.open('w') as output:
            result = subprocess.run(command + extra, stdout=output, stderr=subprocess.STDOUT, timeout=90)
        text = log.read_text(errors='replace')
        print(text[-12000:] if result.returncode else '\n'.join(line for line in text.splitlines() if line.startswith('PASS:')))
        if result.returncode or 'PASS: real workbench' not in text:
            raise SystemExit('Real workbench regression failed; see ' + str(log))
