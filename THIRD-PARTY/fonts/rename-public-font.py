"""Reproduce the DMLauncherComfort identifying names; no outlines are edited."""
import struct
from pathlib import Path
import sys


def checksum(data):
    padded = data + b'\0' * (-len(data) % 4)
    return sum(struct.unpack('>' + 'I' * (len(padded) // 4), padded)) & 0xffffffff


def rename(path):
    data = path.read_bytes()
    count = struct.unpack_from('>H', data, 4)[0]
    tables = {}
    for i in range(count):
        tag, _, offset, length = struct.unpack_from('>4sIII', data, 12 + i * 16)
        tables[tag] = data[offset:offset + length]
    assert b'DSIG' not in tables, 'Signed fonts require an explicit signature-removal step'
    old = tables[b'name']
    format, records, string_offset = struct.unpack_from('>HHH', old)
    assert format == 0
    # Read the source family instead of tying the migration to an earlier app brand.
    # This accepts either the upstream font or a previously renamed public subset.
    families = set()
    for i in range(records):
        platform, encoding, language, id, length, offset = struct.unpack_from('>HHHHHH', old, 6 + i * 12)
        if id in {1, 16, 21}:
            codec = 'utf-16-be' if platform in {0, 3} else 'mac_roman'
            families.add(old[string_offset + offset:string_offset + offset + length].decode(codec))
    assert families, 'No source family name found'
    entries = []; strings = bytearray(); changed = 0
    for i in range(records):
        platform, encoding, language, id, length, offset = struct.unpack_from('>HHHHHH', old, 6 + i * 12)
        text = old[string_offset + offset:string_offset + offset + length]
        if id in {1, 3, 4, 6, 16, 17, 21, 22, 25}:
            codec = 'utf-16-be' if platform in {0, 3} else 'mac_roman'
            decoded = text.decode(codec)
            replacement = decoded
            for family in sorted(families, key=len, reverse=True):
                replacement = replacement.replace(family, 'DMLauncherComfort')
            if replacement != decoded:
                changed += 1; text = replacement.encode(codec)
        entries.append(struct.pack('>HHHHHH', platform, encoding, language, id, len(text), len(strings)))
        strings.extend(text)
    assert changed > 0, 'No identifying names required a change'
    tables[b'name'] = struct.pack('>HHH', 0, records, 6 + records * 12) + b''.join(entries) + strings
    head = bytearray(tables[b'head']); head[8:12] = b'\0\0\0\0'; tables[b'head'] = bytes(head)
    header = bytearray(data[:12]); entries = bytearray(); payload = bytearray(); offset = 12 + count * 16
    offsets = {}
    for tag, body in sorted(tables.items()):
        offsets[tag] = offset
        entries.extend(struct.pack('>4sIII', tag, checksum(body), offset, len(body)))
        padded = body + b'\0' * (-len(body) % 4)
        payload.extend(padded); offset += len(padded)
    output = header + entries + payload
    adjustment = (0xb1b0afba - checksum(output)) & 0xffffffff
    struct.pack_into('>I', output, offsets[b'head'] + 8, adjustment)
    assert checksum(output) == 0xb1b0afba
    # The glyph outlines, shaping, variation axes and all unrelated tables remain byte exact.
    for tag, body in tables.items():
        if tag in {b'name', b'head'}: continue
        at = offsets[tag]; assert output[at:at + len(body)] == body
    path.write_bytes(output)
    print('Public font identifying records renamed:', changed)


if __name__ == '__main__':
    rename(Path(sys.argv[1]))
