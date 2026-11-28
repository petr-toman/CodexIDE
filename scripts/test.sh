#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p target/regression-tests
# Tycho's resolved Eclipse target supplies the actual bundles used to compile the plugin.
python3 - <<'PY'
import os, pathlib, platform
repo = pathlib.Path(os.environ.get('MAVEN_REPO', str(pathlib.Path.home()/'.m2/repository')))
native = {'Linux':'gtk.linux', 'Darwin':'cocoa.macosx', 'Windows':'win32.win32'}[platform.system()]
arch = 'aarch64' if platform.machine() in ('arm64','aarch64') else 'x86_64'
jars=[]
for p in sorted((repo/'p2/osgi/bundle').glob('*/*/*.jar')):
    name=p.parent.parent.name
    if '.source' in name: continue
    if name.startswith('org.eclipse.swt.') and name != 'org.eclipse.swt.'+native+'.'+arch: continue
    jars.append(str(p))
if not jars: raise SystemExit('Build the plugin with Maven/Tycho before running regression tests.')
pathlib.Path('target/regression-classpath.txt').write_text(os.pathsep.join(['target/classes', 'target/regression-tests']+jars))
PY
classpath=$(cat target/regression-classpath.txt)
find tests -name '*.java' > target/regression-sources.txt
javac -encoding UTF-8 -cp "$classpath" -d target/regression-tests @target/regression-sources.txt
java -cp "$classpath" org.codexide.RegressionTests
java -cp "$classpath" org.codexide.codex.ExecutableTests
if [[ "${1:-}" == "--ui" ]]; then
  java -cp "$classpath" org.codexide.ChatUiTests
fi
