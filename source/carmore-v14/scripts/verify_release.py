"""Verify a signed V1.4 package using only public data and the V1.3 baseline."""
import argparse
from hashlib import sha256
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile

from apple142 import EXPECTED_TREE, tree_digest
from build import (BASE, EXPECTED_124, EXPECTED_PRIMARY, RESOURCES_144, ROOT,
                   SIGNATURE, disassemble, require, verify_tools)
import variant

CERT = 'f2a67a4ef1298302c6a080773b66739b10291be2d949b7698c987af0a5f1a535'


def output(*args):
    return subprocess.check_output(list(map(str, args))).decode('utf-8', 'replace').splitlines()


def payload(z):
    names = z.namelist()
    require(len(set(names)) == len(names) and z.testzip() is None, 'Invalid ZIP entries')
    return {n for n in names if not SIGNATURE.match(n)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('--unsigned', type=Path, help='Exact same build before signing')
    args = parser.parse_args()
    signed = args.apk.resolve()
    unsigned = args.unsigned.resolve() if args.unsigned else None
    os.chdir(ROOT)
    verify_tools()
    require(sha256(BASE.read_bytes()).hexdigest() == EXPECTED_124, 'V1.3 input mismatch')
    sdk = Path(os.environ['ANDROID_HOME'])
    bt = sdk / 'build-tools/36.0.0'
    if os.name == 'nt' and not bt.is_dir():
        bt = sdk / 'android-16'
    suffix = '.exe' if os.name == 'nt' else ''
    signer = ['java', '--enable-native-access=ALL-UNNAMED', '-jar', bt/'lib/apksigner.jar', 'verify']
    aapt = bt / ('aapt' + suffix)
    for apk in (BASE, signed):
        report = output(*signer, '--verbose', '--print-certs', apk)
        require('Number of signers: 1' in report and
                'Signer #1 certificate SHA-256 digest: ' + CERT in report, 'Release signer mismatch')
        for scheme in ('v1', 'v2', 'v3'):
            require(any(line.startswith('Verified using ' + scheme + ' scheme ') and
                        line.endswith('true') for line in report), 'Signature ' + scheme)
    output(*signer, '--min-sdk-version', '27', '--max-sdk-version', '27', signed)
    output(bt/('zipalign' + suffix), '-c', '-P', '16', '4', signed)
    info = output(aapt, 'dump', 'badging', signed)
    require(info[0].startswith("package: name='com.unifiedconnect.app' versionCode='144' versionName='V1.4' "),
            'Package or version mismatch')
    require("application-label:'CarMore'" in info and
            any(s.startswith("launchable-activity: name='com.unifiedconnect.app.UnifiedMainActivity'")
                for s in info), 'Launcher mismatch')
    resources = output(aapt, 'dump', '--values', 'resources', signed)
    for prefix in ('当前版本 V%1$s', 'CarMore '):
        require(any(s.strip() == f'(string8) "{prefix}"' for s in resources), 'Unexpected version prefix')
    print('PASS CarMore V1.4 (144), launcher, resource labels, R18 v1/v2/v3, API 27 and alignment')
    (ROOT/'out').mkdir(exist_ok=True)
    with ZipFile(BASE) as prev, ZipFile(signed) as z, tempfile.TemporaryDirectory(dir=ROOT/'out') as temp:
        names = payload(z)
        require(names == payload(prev) and len(names) == 1273, 'APK contents mismatch')
        require({n for n in names if z.read(n) != prev.read(n)} ==
                {'classes.dex', 'classes3.dex', 'AndroidManifest.xml', 'resources.arsc'},
                'Unexpected change relative to V1.3')
        for n, expected in RESOURCES_144.items():
            data = z.read(n)
            require(data == variant.transform(n, prev.read(n)) and sha256(data).hexdigest() == expected,
                    'Manifest or resources differ from reviewed changes')
        if unsigned:
            with ZipFile(unsigned) as u:
                require(set(u.namelist()) == names and payload(u) == names and
                        all(u.read(n) == z.read(n) for n in names), 'Signing changed payload')
        for name, expected in [('classes.dex', EXPECTED_PRIMARY), ('classes3.dex', EXPECTED_TREE)]:
            dex = Path(temp)/name
            dex.write_bytes(z.read(name))
            classes = dex.with_suffix('')
            disassemble(dex, classes)
            require(tree_digest(classes) == expected, 'Class digest mismatch: ' + name)
            if name == 'classes.dex':
                def has(path, value):
                    return value in (classes/(path + '.smali')).read_text(encoding='utf-8')
                require(has('com/unifiedconnect/app/AboutActivity', '"1.4 (144)"') and
                        has('CarMoreDiagnostics', 'CarMore V1.4 (144) Android connection log') and
                        has('com/carmore/p1/Manual', 'V1.4 #') and
                        has('com/carmore/p1/LogBook', 'CarMore V1.4 (144)') and
                        not re.search(rb'com\.unifiedconnect\.p1t|CarM-P1|P1\.18|V1\.3 \(124\)', dex.read_bytes()),
                        'Release display strings or identity mismatch')
            print('PASS', name, *expected)
    print('PASS V1.3 update identity and manifest compatibility. Device installation not tested.')
    print('SHA-256', sha256(signed.read_bytes()).hexdigest())


if __name__ == '__main__':
    main()
