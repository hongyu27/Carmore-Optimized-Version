"""Build the 142 engine from release 124 and verify every class on readback."""
import os
import subprocess
from pathlib import Path
from zipfile import ZipFile

import apple131, apple134, apple135, apple136, apple137, apple138, apple139, apple140
from apple134 import sha, dis, smali
from integrate import method, replace

CONTROL = 'com/carmore/shaded/pp.smali'
PLAYER = 'com/shilapi/xcertplay/media/w.smali'
LIMIT = Path(__file__).resolve().parents[1] / 'apple/MusicReportLimit142.smali'
W = 'Lcom/shilapi/xcertplay/media/w;'


def controller(s):
    assert sha(s.encode()) == 'ee90138dab3db2640a047ef6810b724e244eeceff3e1267662442792f328eafc'
    # Keep the existing wireless gate, strict numeric parser, logging setting,
    # exception handler and the music udp139 format. health carries the mode.
    # EngineHost uses MANUAL for the vehicle hotspot. Exclude EXISTING_WIFI.
    guard = '''    sget-object v2, Lcom/carmore/shaded/ln2;->H5:Lcom/carmore/shaded/ln2;

    if-ne v1, v2, :cond_29'''
    widened = '''    sget-object v2, Lcom/carmore/shaded/ln2;->H5:Lcom/carmore/shaded/ln2;
    if-eq v1, v2, :music142
    sget-object v2, Lcom/carmore/shaded/ln2;->J5:Lcom/carmore/shaded/ln2;
    if-eq v1, v2, :music142
    sget-object v2, Lcom/carmore/shaded/ln2;->I5:Lcom/carmore/shaded/ln2;
    if-ne v1, v2, :cond_29
    :music142'''
    return method(s, ' musicRx139(Ljava/lang/String;)V', lambda b: replace(b, guard, widened))


def player(s):
    assert sha(s.encode()) == '0014670dc4b863e9b0bb9e732341e060ab7ffb19fb3009d26770b273d073da15'
    # No polling additions. Only after pause() or play(), on the report branch.
    # Neither k7 nor l7 controls playback. j7 is the independent refill count.
    def edit(body, count, limit, target):
        anchor = f'    if-ge {count}, {limit}, {target}'
        return replace(body, anchor, f'''    if-lt {count}, {limit}, :report142
    invoke-direct {{p0}}, {W}->musicReportLimit142()I
    move-result {limit}
{anchor}
    :report142''')
    s = method(s, ' b1()V', lambda b: edit(b, 'v1', 'v2', ':cond_c6'))
    s = method(s, ' u1(Landroid/media/AudioTrack;)V', lambda b: edit(b, 'p1', 'v1', ':cond_5b'))
    return s + '\n' + LIMIT.read_text()


PATCHES = {CONTROL: controller, PLAYER: player}

# Each patch expects the register and label formatting produced by baksmali
# after the preceding version. Reassemble only classes touched again later.
# These partial DEX files are never included in the application.
STEPS = (
    (131, apple131.PATCHES), (134, apple134.PATCHES), (135, apple135.PATCHES),
    (136, apple136.PATCHES), (137, apple137.PATCHES), (138, apple138.PATCHES),
    (139, apple139.PATCHES), (140, apple140.PATCHES), (142, PATCHES),
)
EXPECTED_CLASSES = (
    {apple134.GATE, apple135.POLICY} | apple136.EXTRA | apple137.EXTRA
    | apple138.EXTRA | apple139.EXTRA | apple140.EXTRA
)
EXPECTED_TREE = (6520, '7bebdf8c91e23a6d9d42348fded711dd3a5721053ee2b51fbe2ced00c172f247')


def tree_digest(root):
    """Return the file count and SHA-256 of a path-sorted smali manifest."""
    root = Path(root)
    files = sorted(p.relative_to(root).as_posix() for p in root.rglob('*.smali'))
    def file_hash(path):
        data = path.read_bytes()
        # baksmali writes host-specific line endings. Pinned manifests use LF.
        return sha(data.replace(b'\r\n', b'\n') if os.name == 'nt' else data)
    manifest = ''.join(f'{file_hash(root / p)}  {p}\n' for p in files)
    return len(files), sha(manifest.encode('utf-8'))


def compile_helpers(work, source):
    sdk = Path(os.environ['A'])
    d8 = Path(os.environ['BT']) / 'lib/d8.jar'
    java = Path('apple')
    classes = work / 'java'
    stubs = work / 'stub'
    output = work / 'helpers'
    output.mkdir()
    # The compile-only EngineHostActivity refers to UsbPriority136, so
    # compile it alongside the helpers but do not send it to D8 as input.
    javac = ['javac', '--release', '8', '-Xlint:-options', '-encoding', 'UTF-8']
    signatures = sorted(p for p in (java / 'stub').glob('*.java')
                        if p.name != 'EngineHostActivity.java')
    subprocess.run([*javac, '-cp', sdk, '-d', stubs, *signatures], check=True)
    subprocess.run([*javac, '-cp', os.pathsep.join(map(str, (sdk, stubs))),
                    '-d', classes, *sorted(java.glob('*.java')),
                    java / 'stub/EngineHostActivity.java'], check=True)
    inputs = sorted(p for p in classes.rglob('*.class') if p.name != 'EngineHostActivity.class')
    subprocess.run(['java', '-cp', d8, 'com.android.tools.r8.D8', '--release',
                    '--min-api', '24', '--lib', sdk, '--classpath', stubs,
                    '--output', output, *inputs], check=True)
    additions = work / 'helper-smali'
    dis(output / 'classes.dex', additions)
    names = {p.relative_to(additions).as_posix() for p in additions.rglob('*.smali')}
    if names != EXPECTED_CLASSES:
        raise ValueError(f'Unexpected CarPlay helpers: {sorted(names ^ EXPECTED_CLASSES)}')
    for name in sorted(names):
        with (source / name).open('xb') as target:
            target.write((additions / name).read_bytes())


def patch_engine(work, source):
    for i, (version, changes) in enumerate(STEPS):
        for name, change in changes.items():
            path = source / name
            path.write_text(change(path.read_text(encoding='utf-8')), encoding='utf-8')
        affected = set(changes)
        if version == 138:
            apple138.ncm138.patch(source)
            affected.update(apple138.ncm138.PATCHES)
        later = {name for _, group in STEPS[i+1:] for name in group}
        if version < 138:
            later.update(apple138.ncm138.PATCHES)
        normalize = sorted(affected & later)
        if normalize:
            dex = work / f'step-{version}.dex'
            readback = work / f'step-{version}'
            # baksmali resolves synthetic accessor comments using the
            # companion class. Include it when regenerating host text.
            inputs = [source / name for name in normalize]
            if apple134.HOST in normalize:
                inputs.append(source / 'com/carmore/app/EngineHostActivity$Companion.smali')
            smali('smali', 'a', '--jobs', '4', '--api', '24', *inputs, '-o', dex)
            dis(dex, readback)
            for name in normalize:
                (source / name).write_bytes((readback / name).read_bytes())


def build_from_release(apk, work):
    if not __debug__:
        raise ValueError('Assertions must be enabled for engine patch validation')
    work = Path(work)
    with ZipFile(apk) as z:
        data = z.read('classes3.dex')
    if sha(data) != apple131.EXPECTED:
        raise ValueError('Expected V1.3 (124) classes3.dex')
    original = work / 'release.dex'
    original.write_bytes(data)
    source = work / 'apple-input'
    dis(original, source)
    patch_engine(work, source)
    compile_helpers(work, source)
    dex = work / 'classes3.dex'
    smali('smali', 'a', '--jobs', '4', '--api', '24', source, '-o', dex)
    readback = work / 'reload'
    dis(dex, readback)
    actual = tree_digest(readback)
    if actual != EXPECTED_TREE:
        raise ValueError(f'CarPlay 142 readback mismatch: {actual}')
    data = dex.read_bytes()
    assert data[:8] == b'dex\n037\0'
    print('PASS CarPlay 142 smali', *actual, flush=True)
    return data
