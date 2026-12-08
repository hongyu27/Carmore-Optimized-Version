#!/usr/bin/env python3
"""Minimal pure-Python Android binary XML (AXML) decoder + resources.arsc string resolver."""
import json
import struct
import sys

CHUNK_NULL = 0x0000
CHUNK_STR_POOL = 0x0001
CHUNK_TABLE = 0x0002
CHUNK_XML = 0x0003
CHUNK_XML_START_NS = 0x0100
CHUNK_XML_END_NS = 0x0101
CHUNK_XML_START_EL = 0x0102
CHUNK_XML_END_EL = 0x0103
CHUNK_XML_CDATA = 0x0104
CHUNK_TABLE_PKG = 0x0200
CHUNK_TABLE_TYPE = 0x0201
CHUNK_RES_MAP = 0x0180

UTF8_FLAG = 0x100


def read_string_pool(buf, off):
    """Return (list_of_strings, end_offset)."""
    typ, hsz, size = struct.unpack_from('<HHI', buf, off)
    count, styles, flags, strings_start, styles_start = struct.unpack_from('<IIIII', buf, off + 8)
    utf8 = bool(flags & UTF8_FLAG)
    offsets = list(struct.unpack_from('<%dI' % count, buf, off + hsz))
    base = off + strings_start
    out = []
    for so in offsets:
        p = base + so
        try:
            if utf8:
                # utf16 length (skipped), then utf8 byte length, both uleb128-ish
                n = buf[p]; p += 1
                if n & 0x80:
                    p += 1
                ln = buf[p]; p += 1
                if ln & 0x80:
                    ln = ((ln & 0x7f) << 8) | buf[p]; p += 1
                out.append(buf[p:p + ln].decode('utf-8', 'replace'))
            else:
                n = struct.unpack_from('<H', buf, p)[0]; p += 2
                if n & 0x8000:
                    n = ((n & 0x7fff) << 16) | struct.unpack_from('<H', buf, p)[0]; p += 2
                out.append(buf[p:p + n * 2].decode('utf-16-le', 'replace'))
        except Exception:
            out.append('')
    return out, off + size


def parse_axml(data, arsc=None):
    typ, hsz, size = struct.unpack_from('<HHI', data, 0)
    if typ != CHUNK_XML:
        raise ValueError('not an AXML chunk: 0x%04x' % typ)
    strings = []
    resmap = []
    pos = hsz
    root = None
    stack = []
    ns_stack = []
    elements = []

    while pos + 8 <= len(data):
        ctyp, chsz, csize = struct.unpack_from('<HHI', data, pos)
        if csize <= 0:
            break
        if ctyp == CHUNK_STR_POOL:
            strings, _ = read_string_pool(data, pos)
        elif ctyp == CHUNK_RES_MAP:
            n = (csize - chsz) // 4
            resmap = list(struct.unpack_from('<%dI' % n, data, pos + chsz))
        elif ctyp == CHUNK_XML_START_NS:
            _, _, pfx, uri = struct.unpack_from('<IIII', data, pos + chsz)
            ns_stack.append((strings[pfx] if pfx < len(strings) else '',
                             strings[uri] if uri < len(strings) else ''))
        elif ctyp == CHUNK_XML_END_NS:
            if ns_stack:
                ns_stack.pop()
        elif ctyp == CHUNK_XML_START_EL:
            ns_i, name_i, attr_start, attr_size, attr_count = struct.unpack_from('<IIHHH', data, pos + chsz)
            attrs = []
            ap = pos + chsz + attr_start
            for _ in range(attr_count):
                a_ns, a_name, a_raw, a_vsize, a_res0, a_dtype, a_data = struct.unpack_from('<IIIHBBI', data, ap)
                nm = strings[a_name] if a_name < len(strings) else '#%d' % a_name
                ns = strings[a_ns] if a_ns and a_ns < len(strings) else None
                raw = strings[a_raw] if a_raw and a_raw < len(strings) else None
                if a_dtype == 0x03:
                    val = strings[a_data] if a_data < len(strings) else None
                elif a_dtype == 0x01:
                    rid = resmap[a_data] if a_data < len(resmap) else a_data
                    val = arsc.resolve(rid) if arsc else '@0x%08x' % rid
                    if val is None:
                        val = '@0x%08x' % rid
                elif a_dtype == 0x02:
                    val = '?0x%08x' % a_data
                elif a_dtype == 0x12:
                    val = 'true' if a_data else 'false'
                elif a_dtype == 0x11:
                    val = '0x%x' % a_data
                elif a_dtype == 0x10:
                    val = str(a_data)
                elif a_dtype == 0x04:
                    val = repr(struct.unpack('<f', struct.pack('<I', a_data))[0])
                else:
                    val = '0x%x' % a_data
                attrs.append((ns, nm, val, raw))
                ap += attr_size
            el = {
                'tag': strings[name_i] if name_i < len(strings) else '?',
                'attrs': attrs,
                'ns': ns_stack[-1] if ns_stack else None,
                'children': [],
            }
            if stack:
                stack[-1]['children'].append(el)
            else:
                root = el
            stack.append(el)
            elements.append(el)
        elif ctyp == CHUNK_XML_END_EL:
            if stack:
                stack.pop()
        pos += csize
    return root, elements


class Arsc:
    """Resolve resource id -> string value for simple string resources."""

    def __init__(self, data):
        self.data = data
        typ, hsz, size = struct.unpack_from('<HHI', data, 0)
        self.global_pool = []
        self.entries = {}  # rid -> (type, value)
        self.packages = {}
        pos = hsz
        while pos + 8 <= len(data):
            ctyp, chsz, csize = struct.unpack_from('<HHI', data, pos)
            if csize <= 0:
                break
            if ctyp == CHUNK_STR_POOL:
                self.global_pool, _ = read_string_pool(data, pos)
            elif ctyp == CHUNK_TABLE_PKG:
                pkg_id = struct.unpack_from('<I', data, pos + 8)[0]
                self._parse_package(pos, chsz, csize, pkg_id)
            pos += csize

    def _parse_package(self, base, chsz, csize, pkg_id):
        p = base + chsz
        end = base + csize
        type_names = []
        while p + 8 <= end:
            ctyp, cch, csz = struct.unpack_from('<HHI', self.data, p)
            if csz <= 0:
                break
            if ctyp == CHUNK_STR_POOL:
                type_names, _ = read_string_pool(self.data, p)
            elif ctyp == CHUNK_TABLE_TYPE:
                type_id = self.data[p + 8]
                flags = self.data[p + 9]
                entry_count = struct.unpack_from('<I', self.data, p + 12)[0]
                entries_start = struct.unpack_from('<I', self.data, p + 16)[0]
                cfg_size = struct.unpack_from('<I', self.data, p + 20)[0]
                offs = struct.unpack_from('<%dI' % entry_count, self.data, p + cch)
                idx_base = p + entries_start
                for i, eo in enumerate(offs):
                    if eo == 0xFFFFFFFF:
                        continue
                    ep = idx_base + eo
                    esize, eflags = struct.unpack_from('<HH', self.data, ep)
                    rid = (pkg_id << 24) | (type_id << 16) | i
                    if eflags & 0x0001:  # complex
                        continue
                    val = struct.unpack_from('<I', self.data, ep + esize)[0]
                    dtype = self.data[ep + esize + 3]
                    if dtype == 0x03 and val < len(self.global_pool):
                        self.entries[rid] = self.global_pool[val]
            p += csz

    def resolve(self, rid):
        return self.entries.get(rid)


def emit_xml(el, out, depth=0):
    ind = '  ' * depth
    a = ' '.join('%s="%s"' % (n, (v or '').replace('&', '&amp;').replace('"', '&quot;').replace('<', '&lt;').replace('>', '&gt;'))
                  for (_ns, n, v, _r) in el['attrs'])
    if el['children']:
        out.append('%s<%s%s>' % (ind, el['tag'], (' ' + a) if a else ''))
        for c in el['children']:
            emit_xml(c, out, depth + 1)
        out.append('%s</%s>' % (ind, el['tag']))
    else:
        out.append('%s<%s%s/>' % (ind, el['tag'], (' ' + a) if a else ''))


def main():
    base = r"D:\REA-Projects\Carmore\_extracted"
    with open(base + r"\AndroidManifest.xml", 'rb') as f:
        mdata = f.read()
    arsc = None
    try:
        with open(base + r"\resources.arsc", 'rb') as f:
            arsc = Arsc(f.read())
    except Exception as e:
        print('arsc failed: %s' % e, file=sys.stderr)
    root, els = parse_axml(mdata, arsc)
    out = []
    if root:
        emit_xml(root, out)
    txt = '\n'.join(out)
    with open(base + r"\_AndroidManifest.decoded.xml", 'w', encoding='utf-8') as f:
        f.write(txt)
    print('elements: %d' % len(els))
    print(txt[:6000])


if __name__ == '__main__':
    main()
