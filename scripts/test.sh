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
classpath = os.pathsep.join(['target/classes', 'target/regression-tests']+[str(p) for p in sorted(pathlib.Path('lib').glob('*.jar'))]+jars)
def quote(value): return '"'+value.replace('\\', '\\\\').replace('"', '\\"')+'"'
pathlib.Path('target/regression-java.args').write_text('-cp\n'+quote(classpath)+'\n', encoding='utf-8')
sources = [str(p) for p in sorted(pathlib.Path('tests').rglob('*.java'))]
pathlib.Path('target/regression-compile.args').write_text('-encoding UTF-8\n-cp\n'+quote(classpath)+'\n-d target/regression-tests\n'+'\n'.join(quote(p) for p in sources)+'\n', encoding='utf-8')
PY
javac @target/regression-compile.args
java @target/regression-java.args org.codexide.RegressionTests
java @target/regression-java.args org.codexide.codex.ExecutableTests
java @target/regression-java.args org.codexide.RecoveryTests
java @target/regression-java.args org.codexide.ConfigFileTests
java @target/regression-java.args org.codexide.CliModelSettingsTests
java @target/regression-java.args org.codexide.UserMessageDisplayTests
if [[ "${1:-}" == "--ui" ]]; then
  java @target/regression-java.args org.codexide.ChatUiTests
  java @target/regression-java.args org.codexide.MessageLayoutUiTests
  java @target/regression-java.args org.codexide.RecoveryUiTests
  java @target/regression-java.args org.codexide.AttachmentRequestUiTests
  java @target/regression-java.args org.codexide.CliConfigurationUiTests
  java @target/regression-java.args org.codexide.ModeModelUiTests
  java @target/regression-java.args org.codexide.PerformanceUiTests
  python3 scripts/test-workbench.py
fi
