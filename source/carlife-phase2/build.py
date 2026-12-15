#!/usr/bin/env python3
"""Build the checked 123 APK from official 116 and the verified diagnostics engine."""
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

BASE = 'e3891d07fd23d8a277e0129693e0a7ff19e24199cca0b6b291a4694f8584f9b6'
MAIN = 'e8219a41744ccae3adf75f19f3cc54b5e917cdb574fffe59d55d3a83ea9e0897'
ENGINE = 'ab816e1bd2667e16e40a2e5a852f86bcf9259663c14f2fdd08358ac445a840a9'
R18 = 'f2a67a4ef1298302c6a080773b66739b10291be2d949b7698c987af0a5f1a535'
NS = 'com/carmore/carlife/'
MODULES = ('audio', 'touch', 'render', 'route', 'usb_io', 'usb118', 'version118',
           'pipe119', 'phone119', 'link120', 'wired120',
           'pause121', 'enum121', 'video121', 'gesture121',
           'route122', 'prompt122', 'bridge123', 'codec123', 'move123',
           'repair123', 'deadline123', 'watch123')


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


def verify_apk(base, file, main_sha, signed=False):
    check(digest(base.read_bytes())==BASE,'Use the official signed 116')
    if signed:
        verify_signer(file)
    run('zipalign','-c','-P','16','4',file)
    with ZipFile(base) as old, ZipFile(file) as new:
        names=paths(old)
        check(paths(new)==names and len(names)==1273,'APK file list mismatch')
        changes={n for n in names if old.read(n)!=new.read(n)}
        check(changes=={'classes.dex','classes3.dex','AndroidManifest.xml'},'Unexpected changes '+repr(changes))
        check(new.read('AndroidManifest.xml')==version118.manifest(old.read('AndroidManifest.xml')),
              'Unexpected 123 manifest or permissions')
        check(digest(new.read('classes3.dex'))==ENGINE,'Incorrect entry engine')
        check(digest(new.read('classes.dex'))==main_sha,'Incorrect main DEX')
        orig=set(descriptors(old.read('classes.dex')))
        main=set(descriptors(new.read('classes.dex')))
        check(len(orig)==4528 and orig<main,'Original class missing or no helpers')
        check(all(d.startswith(b'L'+NS.encode()) for d in main-orig),'Extra class outside helper package')
        all_classes=collections.Counter(c for n in names if re.fullmatch(r'classes\d*\.dex',n)
                                        for c in descriptors(new.read(n)))
        check(max(all_classes.values())==1, 'Duplicate DEX classes')
        print('Compared against 116: 1270 identical entries, version fields and two DEX files changed.')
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


def helpers(tmp, cp):
    classes=tmp/'classes'
    dex=tmp/'d8'
    classes.mkdir()
    dex.mkdir()
    sdk=Path(os.environ['ANDROID_HOME'])/'platforms/android-37.0/android.jar'
    sources=sorted((HERE/'java').rglob('*.java'))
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
    check(digest(base.read_bytes())==BASE,'Original 116 fingerprint mismatch')
    verify_signer(base)
    check(not args.output.exists(),'Use a fresh output path')
    cp=tool_classpath(args.tools.resolve())
    with tempfile.TemporaryDirectory(dir=args.output.parent) as folder:
        tmp=Path(folder)
        with ZipFile(base) as z, ZipFile(args.engine) as engine:
            main=z.read('classes.dex')
            entry=engine.read('classes3.dex' if 'classes3.dex' in engine.namelist() else 'classes.dex')
        check(digest(main)==MAIN and digest(entry)==ENGINE,'Wrong official 116 or 123 entry engine')
        (tmp/'orig.dex').write_bytes(main)
        (tmp/'entry.dex').write_bytes(entry)
        root=tmp/'main'
        dex_tool(cp,'d',tmp/'orig.dex',root)
        original=inventory(root)
        check(len(original)==4528,'Incomplete disassembly')
        changed=set()
        for name in MODULES:
            before=inventory(root)
            patch=importlib.import_module(name)
            targets=set(patch.patch(root))
            after=inventory(root)
            verify={k for k in before if before[k]!=after.get(k)}
            check(targets==verify and targets and before.keys()==after.keys(),name+' target mismatch')
            print(name,sorted(targets),flush=True)
            changed.update(targets)
        expected=set((HERE/'targets.txt').read_text().splitlines())
        check(changed==expected, 'Review changed classes: '+repr(changed^expected))
        generated,additions=helpers(tmp,cp)
        check(not (original.keys() & additions.keys()),'Helper name collision')
        shutil.copytree(generated,root,dirs_exist_ok=True)
        out=tmp/'classes.dex'
        dex_tool(cp,'a',root,out)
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
        run(sys.executable,'-B',HERE/'tests/Phone119Test.py',tmp/'readback')
        run(sys.executable,'-B',HERE/'tests/Link120Test.py',tmp/'readback')
        run(sys.executable,'-B',HERE/'tests/Wired120Test.py',tmp/'readback')
        for test in ('Pause121Test', 'Enum121Test', 'Video121Test', 'Gesture121Test',
                     'Stage122Test', 'Route122Test', 'Prompt122Test',
                     'Bridge123Test', 'Codec123Test', 'Move123Test',
                     'Repair123Test', 'Deadline123Test', 'Health123Test'):
            run(sys.executable,'-B',HERE/('tests/'+test+'.py'),tmp/'readback')
        print('Unchanged original classes after re-disassembly:',len(original)-len(diff))
        raw=tmp/'raw.apk'
        with ZipFile(base) as z, ZipFile(raw,'w') as dest:
            for info in z.infolist():
                name=info.filename
                if is_signing_entry(name):
                    continue
                data=out.read_bytes() if name=='classes.dex' else entry if name=='classes3.dex' else z.read(name)
                if name=='AndroidManifest.xml':
                    data=version118.manifest(data)
                dest.writestr(info,data)
        aligned=tmp/'aligned.apk'
        run('zipalign','-P','16','4',raw,aligned)
        verify_apk(base,aligned,digest(out.read_bytes()))
        aligned.rename(args.output)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('base',type=Path,help='Official, R18 signed 116')
    parser.add_argument('engine',type=Path,help='123 enginehost release or verified merged APK')
    parser.add_argument('tools',type=Path,help='Jars from tools.lock')
    parser.add_argument('output',type=Path,help='New unsigned APK')
    args=parser.parse_args()
    if not __debug__:
        raise SystemExit('Run without Python -O so patch assertions are active')
    build(args)
