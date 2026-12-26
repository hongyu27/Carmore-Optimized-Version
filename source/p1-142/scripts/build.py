"""Rebuild the standalone P1.17 (142) from the repository's stock 124 release."""
import argparse
from hashlib import sha256
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile

import integrate
import variant

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT.parents[1] / 'delivery/V1.3/CarMore-V1.3-Release.apk'
LOCK = ROOT.parent / 'carlife-phase2/tools.lock'
EXPECTED_124 = '51215cd0400708a702d9ac530b0bd77f805dc1a250c98049984b4c82e5992fea'
EXPECTED_PRIMARY = (4769, 'a71a16c912df0a45e9c8052fa26488d9e9bcf7e51d4a3820ec916519d833d9f3')
RESOURCES_142 = {
    'AndroidManifest.xml': '278ee7c352e25e1376d0b04c183033a4dda7d653e43d814193b846ea16c4673d',
    'resources.arsc': '2726ff4a40f13a06bd97f1cf971875c8892be5488560dcf4a4f0e8745d9573cd',
}
SIGNATURE = re.compile(r'^META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC))$', re.I)


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def run(*command):
    subprocess.run(list(map(str, command)), check=True)


def verify_tools():
    expected = {}
    for line in LOCK.read_text(encoding='utf-8').splitlines():
        if line.strip():
            digest, artifact = line.split()
            expected[Path(artifact).name] = digest
    tools = ROOT / 'tools'
    jars = {p.name: sha256(p.read_bytes()).hexdigest() for p in tools.iterdir()
            if p.suffix.lower() == '.jar'}
    require(jars == expected, 'Missing, extra or modified JARs in tools/. See README.md.')


def compile_and_test(tmp, android):
    stub, classes, tests = tmp / 'stub', tmp / 'java', tmp / 'test'
    javac = ['javac', '-encoding', 'UTF-8', '--release', '8', '-Xlint:-options']
    run(*javac, '-cp', android, '-d', stub, *sorted(Path('stubs').rglob('*.java')))
    cp = os.pathsep.join(map(str, (android, stub)))
    run(*javac, '-cp', cp, '-d', classes, *sorted(Path('src').rglob('*.java')))
    sources = sorted(Path('tests').glob('*Test.java'))
    require(len(sources) >= 8, 'Incomplete P1.17 test suite')
    run(*javac, '-cp', str(classes) + os.pathsep + cp, '-d', tests, *sources)
    for test in sources:
        run('java', '-ea', '-cp', os.pathsep.join(map(str, (tests, classes, android))),
            'com.carmore.p1.' + test.stem)
    run(sys.executable, '-B', 'tests/radio/run.py')
    return stub, classes


def disassemble(dex, target):
    run('java', '-cp', 'tools/*', 'org.jf.baksmali.Main', 'd', '--jobs', '4',
        '--api', '35', dex, '-o', target)


def primary_dex(tmp, android, bt, stub, classes):
    # Compile-time Android and app stubs never enter the payload.
    jar = tmp / 'input.jar'
    with zipfile.ZipFile(jar, 'x') as z:
        for path in sorted(classes.rglob('*.class')):
            require(path.stem != 'Legacy', 'Compile-only stub in runtime classes')
            z.write(path, path.relative_to(classes).as_posix())
    direct = tmp / 'direct'
    direct.mkdir()
    run('java', '-cp', bt / 'lib/d8.jar', 'com.android.tools.r8.D8', '--release',
        '--min-api', '23', '--lib', android, '--classpath', stub, '--output', direct, jar)
    original, base, new = tmp / 'orig.dex', tmp / 'base', tmp / 'new'
    with zipfile.ZipFile(BASE) as z:
        original.write_bytes(z.read('classes.dex'))
    disassemble(original, base)
    changed = integrate.integrate(base, ROOT)
    disassemble(direct / 'classes.dex', new)
    additions = sorted(new.rglob('*.smali'))
    for source in additions:
        relative = source.relative_to(new)
        require(relative.parts[:3] == ('com', 'carmore', 'p1'), f'Unexpected class {relative}')
        target = base / relative
        require(not target.exists(), f'Duplicate class {relative}')
        target.parent.mkdir(exist_ok=True, parents=True)
        shutil.copyfile(source, target)
    # The Legacy bridge is written by integrate(), independently of D8.
    require(len(changed) == 30 and len(additions) + 1 == 179, 'Review primary DEX changes')
    dex = tmp / 'classes.dex'
    run('java', '-cp', 'tools/*', 'org.jf.smali.Main', 'a', '--api', '23',
        '--jobs', '4', base, '-o', dex)
    data = dex.read_bytes()
    require(data.startswith(b'dex\n035\0'), 'Unexpected primary DEX version')
    for ident in (b'com.unifiedconnect.app', b'com.unifiedconnect.app.apk-updates'):
        require(bytes([len(ident)]) + ident + b'\0' not in data, 'Old identity found')
    # Ignore unstable DEX container ordering. Compare every disassembled class.
    from apple142 import tree_digest
    reload_dir = tmp / 'primary-readback'
    disassemble(dex, reload_dir)
    observed = tree_digest(reload_dir)
    require(observed == EXPECTED_PRIMARY, f'Primary DEX does not match 142: {observed}')
    print('Primary 142 verified:', *observed, flush=True)
    return data


def package(tmp, bt, primary, engine):
    unsigned = tmp / 'CarMore-P1.17-142-unsigned.apk'
    changes = {'classes.dex': primary, 'classes3.dex': engine}
    with zipfile.ZipFile(BASE) as origin, zipfile.ZipFile(unsigned, 'x', compresslevel=6) as z:
        for info in origin.infolist():
            name = info.filename
            if SIGNATURE.match(name):
                continue
            data = changes.get(name)
            if data is None:
                data = variant.transform(name, origin.read(name))
            if name in RESOURCES_142:
                require(sha256(data).hexdigest() == RESOURCES_142[name], f'Unexpected {name}')
            entry = zipfile.ZipInfo(name, info.date_time)
            entry.compress_type = info.compress_type
            entry.external_attr = info.external_attr
            if entry.compress_type == zipfile.ZIP_STORED:
                alignment = 16384 if name.endswith('.so') else 4
                pos = z.fp.tell() + 30 + len(name.encode('utf-8'))
                if pos % alignment:
                    pad = (-(pos + 6)) % alignment
                    entry.extra = struct.pack('<HHH', 0xd935, pad + 2, alignment) + bytes(pad)
            z.writestr(entry, data)
    run(bt / 'zipalign', '-c', '-P', '16', '4', unsigned)
    with zipfile.ZipFile(unsigned) as result, zipfile.ZipFile(BASE) as origin:
        expected = {name for name in origin.namelist() if not SIGNATURE.match(name)}
        require(set(result.namelist()) == expected and result.testzip() is None, 'Bad APK entries')
        for name in expected - changes.keys() - RESOURCES_142.keys():
            require(result.read(name) == origin.read(name), f'Unexpected change in {name}')
    output = tmp.parent / unsigned.name
    unsigned.replace(output)
    print('Unsigned:', output, sha256(output.read_bytes()).hexdigest())


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--test-only', action='store_true', help='Run only the Java and radio tests')
    args = cli.parse_args()
    require(__debug__, 'Run without -O or PYTHONOPTIMIZE')
    os.chdir(ROOT)
    sdk = Path(os.environ['ANDROID_HOME']).resolve()
    android = sdk / 'platforms/android-37.0/android.jar'
    bt = sdk / 'build-tools/36.0.0'
    require(android.is_file(), f'Missing {android}')
    if not args.test_only:
        require(sha256(BASE.read_bytes()).hexdigest() == EXPECTED_124, 'Expected V1.3 (124)')
        require((variant.VERSION_CODE, variant.VERSION_NAME) == (142, 'P1.17'), 'Wrong version')
        verify_tools()
        os.environ.update(ANDROID_HOME=str(sdk), BT=str(bt), A=str(android))
    out = ROOT / 'out'
    out.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=out) as directory:
        tmp = Path(directory)
        stub, classes = compile_and_test(tmp, android)
        if args.test_only:
            return
        from apple142 import build_from_release
        primary = primary_dex(tmp, android, bt, stub, classes)
        work = tmp / 'apple'
        work.mkdir()
        engine = build_from_release(BASE, work)
        package(tmp, bt, primary, engine)


if __name__ == '__main__':
    main()
