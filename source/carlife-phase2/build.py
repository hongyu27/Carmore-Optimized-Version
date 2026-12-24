#!/usr/bin/env python3
"""Build 123, 123 T2, V1.3 or the local U011 revision from the signed 116 shell and a pinned engine."""
import argparse
import collections
import hashlib
import importlib
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess as sp
import sys
import tempfile
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'src/scripts'))
from pack_apk import is_signing_entry
import version118
import version124

BASE = 'e3891d07fd23d8a277e0129693e0a7ff19e24199cca0b6b291a4694f8584f9b6'
MAIN = 'e8219a41744ccae3adf75f19f3cc54b5e917cdb574fffe59d55d3a83ea9e0897'
ENGINE = 'ab816e1bd2667e16e40a2e5a852f86bcf9259663c14f2fdd08358ac445a840a9'
DEV_ENGINE = '73dc763cbe825f0a0e28a3c5ca3fbeb8caed54abdd05b901beaeec69066c17c2'
V13_ENGINE = 'e7914817d0de99e2b95a1e7e1652b53dd03990352ad2f65b347477adbb279dec'
U011_ENGINE = '5c48c558a9646fad3c037cf9fcdf540ef98ff32110d3a15f68446a718f92be1f'
R18 = 'f2a67a4ef1298302c6a080773b66739b10291be2d949b7698c987af0a5f1a535'
NS = 'com/carmore/carlife/'
MODULES = ('audio', 'touch', 'render', 'route', 'usb_io', 'usb118', 'version118',
           'pipe119', 'phone119', 'link120', 'wired120',
           'pause121', 'enum121', 'video121', 'gesture121',
           'route122', 'prompt122', 'bridge123', 'codec123', 'move123',
           'repair123', 'deadline123', 'watch123')
# The 123 reproduction path must not silently include unreleased changes.
DEVELOPMENT = ('wifi_phone', 'wireless', 'wifi_ui', 'screen_home', 'screen_connect', 'screen_settings', 'screen_projection',
               'cleanup_t2', 'output_t2', 'decoder_t2', 'input_t2')
DEV_HELPERS = {'WirelessExit', 'WirelessPrompt', 'HomeLayout', 'ConnectLayout', 'SettingsLayout',
               'CarLifeProfiles', 'PictureLayout', 'PictureGesture', 'DecodedOutput', 'AudioRetirement',
               'TouchTiming', 'MusicWrite'}
V13_MODULES = ('version124', 'wireless_v13')
# U011 retains the 124 manifest and helpers. Never mix in local code on --v13.
U011_MODULES = {'input_u011': {'qb2.smali','pb2.smali'},
                'decoder_u011': {'b70.smali','a70.smali','k.smali'}}
V13_HELPERS = {'UsbCycle', 'UsbExit', 'WirelessExit', 'WirelessPrompt'}


def engine_hash(development=False, v13=False, u011=False):
    if u011:
        return U011_ENGINE
    return V13_ENGINE if v13 else DEV_ENGINE if development else ENGINE


def verify_version(dex, v13=False):
    # Also verify the installed bytes, so a caller passing a digest from a
    # different build cannot accidentally bless a T2 primary DEX as V1.3.
    metadata = version124 if v13 else version118
    label = f'{metadata.VERSION_NAME} ({metadata.VERSION_CODE})'
    for marker in (label.removeprefix('V'), f'CarMore {label} Android connection log\nAndroid ',
                   f'engine started version={metadata.VERSION_CODE} sdk='):
        check(dex.count(marker.encode('ascii') + b'\0') == 1, 'Wrong primary DEX version: ' + marker)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def check(ok, description):
    if not ok:
        raise ValueError(description)


def run(*cmd):
    sp.run(list(map(str, cmd)), check=True)


def verify_signer(file):
    for options in ([], ['--min-sdk-version','27','--max-sdk-version','27']):
        text = sp.check_output(['apksigner','verify','--verbose','--print-certs',*options,str(file)],text=True)
        check(re.findall(r'certificate SHA-256 digest: ([0-9a-f]+)',text)==[R18], 'Expected R18 signer')
        if not options:
            for version in ('1','2','3'):
                check(re.search('Verified using v'+version+r' scheme.*: true', text), 'Missing v'+version)
    print('R18 signature verified, including Android 8.1')


def paths(archive):
    items = archive.namelist()
    check(len(items)==len(set(items)), 'Duplicate APK entries')
    return {x for x in items if not is_signing_entry(x)}


def descriptors(dex):
    check(dex[:4]==b'dex\n' and hashlib.sha1(dex[32:]).digest()==dex[12:32], 'Invalid DEX')
    def uint(i):
        return struct.unpack_from('<I',dex,i)[0]
    strings,types,count,defs=map(uint,(60,68,96,100))
    for i in range(count):
        pos=uint(strings+4*uint(types+4*uint(defs+32*i)))
        while dex[pos] >= 128:
            pos+=1
        yield dex[pos+1:dex.index(b'\0',pos+1)]


def manifest(original, development=False, v13=False):
    data = version118.manifest(original)
    if not (development or v13):
        return data
    # Both digests are pinned by version118. Reuse EngineHost's binary Android
    # screenOrientation=landscape attribute, including its namespace and type.
    # Insert in descending order so all offsets refer to the verified 123 XML.
    result = bytearray(data)
    landscape = data[24420:24440]
    check(landscape == bytes.fromhex('a80000000e000000ffffffff0800001000000000'),
          'Expected the existing EngineHost landscape lock')
    # WirelessSettings, Diagnostics, Tutorial, Settings. Their last attribute is
    # android:exported, ordered before screenOrientation in the resource map.
    for pos in (24924, 24824, 24724, 24604):
        kind, header, length = struct.unpack_from('<HHI', data, pos)
        start, stride, count = struct.unpack_from('<HHH', data, pos + 24)
        check((kind, header, start, stride) == (0x102, 16, 20, 20) and
              header + start + stride * count == length, 'Unexpected settings activity')
        struct.pack_into('<I', result, pos + 4, length + stride)
        struct.pack_into('<H', result, pos + 28, count + 1)
        result[pos + length:pos + length] = landscape
    struct.pack_into('<I', result, 4, len(result))
    check(digest(result) == '33b6e05bf926d677ad3ac6c14fcf97b7d03eb78a8bc3c4fa1061d8ed3c0e0916',
          'Unexpected settings orientation manifest')
    return version124.manifest(result) if v13 else bytes(result)


def verify_apk(base, file, main_sha, signed=False, development=False, v13=False, u011=False):
    v13 = v13 or u011
    check(digest(base.read_bytes())==BASE,'Use the official signed 116')
    if signed:
        verify_signer(file)
    run('zipalign','-c','-P','16','4',file)
    with ZipFile(base) as old, ZipFile(file) as new:
        names=paths(old)
        check(paths(new)==names and len(names)==1273,'APK file list mismatch')
        changes={n for n in names if old.read(n)!=new.read(n)}
        check(changes=={'classes.dex','classes3.dex','AndroidManifest.xml'},'Unexpected changes '+repr(changes))
        check(new.read('AndroidManifest.xml')==manifest(old.read('AndroidManifest.xml'), development, v13),
              'Unexpected manifest or permissions')
        check(digest(new.read('classes3.dex'))==engine_hash(development, v13, u011),'Incorrect entry engine')
        primary=new.read('classes.dex')
        check(digest(primary)==main_sha,'Incorrect main DEX')
        verify_version(primary, v13)
        orig=set(descriptors(old.read('classes.dex')))
        main=set(descriptors(primary))
        check(len(orig)==4528 and orig<main,'Original class missing or no helpers')
        check(all(d.startswith(b'L'+NS.encode()) for d in main-orig),'Extra class outside helper package')
        all_classes=collections.Counter(c for n in names if re.fullmatch(r'classes\d*\.dex',n)
                                        for c in descriptors(new.read(n)))
        check(max(all_classes.values())==1, 'Duplicate DEX classes')
        print('Compared against 116: 1270 identical entries, manifest and two DEX files changed.')
        print('Original classes:',len(orig),'New helper classes:',len(main-orig))
        print('Main DEX SHA-256:',main_sha)
        print('APK SHA-256:',digest(file.read_bytes()))


def tool_classpath(directory):
    jars=[]
    for line in (HERE/'tools.lock').read_text().splitlines():
        expected, artifact = line.split()
        jar=directory/Path(artifact).name
        check(digest(jar.read_bytes())==expected,'Tool hash mismatch '+jar.name)
        jars.append(str(jar))
    return os.pathsep.join(jars)


def dex_tool(cp, cmd, source, output):
    # API 23 keeps DEX 035, including on the original Android 7.0 targets.
    lib='baksmali' if cmd=='d' else 'smali'
    # Parallel assembly can reorder DEX data sections even when every class is identical.
    workers = '1' if cmd == 'a' else '3'
    run('java','-Xmx1600m','-cp',cp,'org.jf.'+lib+'.Main',cmd,'-a','23','-j',workers,source,'-o',output)
    check(output.exists() and (cmd=='d' or output.read_bytes()[:8]==b'dex\n035\0'),'DEX tool failed')


def inventory(root):
    return {f.relative_to(root).as_posix():digest(f.read_bytes()) for f in root.rglob('*.smali')}


def expected_targets(development=False, v13=False):
    expected=set((HERE/'targets.txt').read_text().splitlines())
    if development or v13:
        expected.update((HERE/'targets-development.txt').read_text().splitlines())
    if v13:
        expected.update((HERE/'targets-v13.txt').read_text().splitlines())
    return expected


def helper_sources(development=False, v13=False):
    development = development or v13
    sources=sorted(f for f in (HERE/'java').rglob('*.java')
                   if development or f.stem not in DEV_HELPERS)
    if development:
        check(DEV_HELPERS <= {f.stem for f in sources}, 'Development helpers incomplete')
    else:
        # Keep the official path byte-identical. New idle checks are development only.
        sources = [HERE/'baseline123'/f.name if f.name in ('SessionHealth.java', 'TouchGuard.java') else f for f in sources]
    if v13:
        # Replace only reviewed helpers. Keep the T2 and released 123 sources intact.
        overrides = sorted((HERE/'java-v13').glob('*.java'))
        check({f.stem for f in overrides} == V13_HELPERS, 'Unexpected V1.3 helper list')
        sources = [f for f in sources if f.stem not in V13_HELPERS] + overrides
    return sources


def helpers(tmp, cp, development=False, v13=False):
    classes=tmp/'classes'
    dex=tmp/'d8'
    classes.mkdir()
    dex.mkdir()
    sdk=Path(os.environ['ANDROID_HOME'])/'platforms/android-37.0/android.jar'
    sources=helper_sources(development, v13)
    run('javac','--release','8','-encoding','UTF-8','-cp',sdk,'-d',classes,*sources)
    run('d8','--release','--min-api','23','--lib',sdk,'--output',dex,*sorted(classes.rglob('*.class')))
    check([f.name for f in dex.glob('*.dex')]==['classes.dex'], 'Unexpected helper dex files')
    generated=tmp/'generated'
    dex_tool(cp,'d',dex/'classes.dex',generated)
    items=inventory(generated)
    check(items and all(n.startswith(NS) for n in items),'Unexpected generated classes')
    return generated,items


def build(args):
    base=args.base
    v13 = args.v13 or args.u011
    development=args.development or v13
    check(digest(base.read_bytes())==BASE,'Original 116 fingerprint mismatch')
    verify_signer(base)
    check(not args.output.exists(),'Use a fresh output path')
    cp=tool_classpath(args.tools.resolve())
    with tempfile.TemporaryDirectory(dir=args.output.parent) as folder:
        tmp=Path(folder)
        with ZipFile(base) as z:
            checked_manifest=manifest(z.read('AndroidManifest.xml'), development, v13)
            print('Checked manifest SHA-256:', digest(checked_manifest))
            main=z.read('classes.dex')
            secondary=set(descriptors(z.read('classes2.dex')))
        if args.engine.suffix=='.dex':
            entry=args.engine.read_bytes()
        else:
            with ZipFile(args.engine) as engine:
                entry=engine.read('classes3.dex' if 'classes3.dex' in engine.namelist() else 'classes.dex')
        expected_engine=engine_hash(development, v13, args.u011)
        check(digest(main)==MAIN and digest(entry)==expected_engine,'Wrong official 116 or engine fingerprint')
        (tmp/'orig.dex').write_bytes(main)
        (tmp/'entry.dex').write_bytes(entry)
        root=tmp/'main'
        dex_tool(cp,'d',tmp/'orig.dex',root)
        original=inventory(root)
        check(len(original)==4528,'Incomplete disassembly')
        changed=set()
        modules = MODULES + (DEVELOPMENT if development else ()) + (V13_MODULES if v13 else ())
        if args.u011:
            modules += tuple(U011_MODULES)
        for name in modules:
            before=inventory(root)
            patch=importlib.import_module(name)
            targets=set(patch.patch(root))
            after=inventory(root)
            verify={k for k in before if before[k]!=after.get(k)}
            check(targets==verify and targets and before.keys()==after.keys(),name+' target mismatch')
            print(name,sorted(targets),flush=True)
            if name in U011_MODULES:
                check(targets==U011_MODULES[name],name+' unexpected U011 targets')
            changed.update(targets)
        expected=expected_targets(development, v13)
        check(changed==expected, 'Review changed classes: '+repr(changed^expected))
        generated,additions=helpers(tmp,cp,development,v13)
        check(not (original.keys() & additions.keys()),'Helper name collision')
        shutil.copytree(generated,root,dirs_exist_ok=True)
        out=tmp/'classes.dex'
        dex_tool(cp,'a',root,out)
        dex_classes=list(descriptors(out.read_bytes()))+list(descriptors(entry))+list(secondary)
        check(len(set(dex_classes))==len(dex_classes),'Duplicate DEX classes')
        # Verify again from actual output, not the staged source. Branch labels may
        # move in patched methods, so only unchanged classes must be byte-identical.
        dex_tool(cp,'d',out,tmp/'readback')
        actual=inventory(tmp/'readback')
        check(actual.keys()==original.keys()|additions.keys(),'Output class list mismatch')
        diff={n for n in original if original[n]!=actual[n]}
        check(diff==expected, 'Unexpected class changes: '+repr(diff^expected))
        check(all(actual[n]==h for n,h in additions.items()),'Changed helper after assembly')
        run(sys.executable,'-B',HERE/'tests/Release118Test.py',tmp/'readback')
        run(sys.executable,'-B',HERE/'tests/Usb119Test.py',tmp/'readback')
        run(sys.executable,'-B',HERE/'tests/Phone119Test.py',tmp/'readback',*(['--v13'] if v13 else []))
        run(sys.executable,'-B',HERE/'tests/Link120Test.py',tmp/'readback')
        run(sys.executable,'-B',HERE/'tests/Wired120Test.py',tmp/'readback')
        for test in ('Pause121Test', 'Enum121Test', 'Video121Test', 'Gesture121Test',
                     'Stage122Test', 'Route122Test', 'Prompt122Test',
                     'Bridge123Test', 'Codec123Test', 'Move123Test',
                     'Repair123Test', 'Deadline123Test', 'Health123Test'):
            run(sys.executable,'-B',HERE/('tests/'+test+'.py'),tmp/'readback',
                *(['--u011'] if args.u011 and test=='Video121Test' else []))
        print('Unchanged original classes after re-disassembly:',len(original)-len(diff))
        if development:
            for test in ('PhoneExitTest', 'WirelessReconnectTest', 'HomeLayoutTest',
                         'ConnectLayoutTest', 'SettingsLayoutTest', 'ProjectionTest', 'CleanupT2Test',
                         'WiredExitTest'):
                run(sys.executable,'-B',HERE/('tests/'+test+'.py'),tmp/'readback',
                    *(['--u011'] if args.u011 and test=='ProjectionTest' else []))
            run(sys.executable,'-B',HERE/'tests/DecoderT2Test.py',tmp/'readback',
                *(['--u011'] if args.u011 else []))
        if args.u011:
            for test in ('InputU011Test','DisplayU011Test'):
                run(sys.executable,'-B',HERE/('tests/'+test+'.py'),tmp/'readback')
        if v13:
            run(sys.executable,'-B',HERE/'tests/WirelessV13Test.py',tmp/'readback')
        if args.dex_only:
            check(args.output.suffix == '.dex', 'Expected a .dex output path')
            print('Checked primary DEX SHA-256:', digest(out.read_bytes()))
            out.rename(args.output)
            return
        raw=tmp/'raw.apk'
        with ZipFile(base) as z, ZipFile(raw,'w') as dest:
            for info in z.infolist():
                name=info.filename
                if is_signing_entry(name):
                    continue
                data=out.read_bytes() if name=='classes.dex' else entry if name=='classes3.dex' else z.read(name)
                if name=='AndroidManifest.xml':
                    data=checked_manifest
                dest.writestr(info,data)
        aligned=tmp/'aligned.apk'
        run('zipalign','-P','16','4',raw,aligned)
        verify_apk(base,aligned,digest(out.read_bytes()),development=development,v13=v13,u011=args.u011)
        aligned.rename(args.output)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('base',type=Path,help='Official, R18 signed 116')
    parser.add_argument('engine',type=Path,help='Pinned engine DEX, enginehost release or verified merged APK')
    parser.add_argument('tools',type=Path,help='Jars from tools.lock')
    parser.add_argument('output',type=Path,help='New unsigned APK or checked primary DEX')
    mode=parser.add_mutually_exclusive_group()
    mode.add_argument('--development',action='store_true',help='Reproduce the 123 T2 development build')
    mode.add_argument('--v13',action='store_true',help='Build V1.3 (124) with the V1.3 engine')
    mode.add_argument('--u011',action='store_true',help='Local U011 projection checks with pinned U011 engine (124)')
    parser.add_argument('--dex-only',action='store_true',help='Verify the primary DEX without creating an APK')
    args=parser.parse_args()
    if not __debug__:
        raise SystemExit('Run without Python -O so patch assertions are active')
    build(args)
