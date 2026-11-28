#!/usr/bin/env python3
"""Use the same Maven 3.9 toolchain on every hosted runner (Tycho 4)."""
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import urllib.request
import zipfile

version = '3.9.11'
base = f'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/{version}/apache-maven-{version}-bin.zip'
with tempfile.TemporaryDirectory(prefix='codexide-maven-') as temporary:
    folder = Path(temporary)
    archive = folder / 'maven.zip'
    with urllib.request.urlopen(base, timeout=60) as response:
        archive.write_bytes(response.read())
    with urllib.request.urlopen(base + '.sha512', timeout=60) as response:
        expected = response.read().decode().strip().split()[0]
    if hashlib.sha512(archive.read_bytes()).hexdigest().lower() != expected.lower():
        raise RuntimeError('Maven archive checksum does not match')
    with zipfile.ZipFile(archive) as zipped:
        for entry in zipped.infolist():
            if not (folder / entry.filename).resolve().is_relative_to(folder.resolve()):
                raise RuntimeError('Unsafe Maven archive entry')
        zipped.extractall(folder)
    windows = os.name == 'nt'
    executable = folder / f'apache-maven-{version}' / 'bin' / ('mvn.cmd' if windows else 'mvn')
    if not windows:
        executable.chmod(0o755)
    # Only fixed CI arguments; no shell-supplied commands or repository values.
    subprocess.run([str(executable), '--version'], check=True, shell=windows)
    subprocess.run([str(executable), '-B', '-f', 'releng/pom.xml', 'verify'], check=True, shell=windows)
