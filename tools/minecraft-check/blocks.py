#!/usr/bin/env python3
"""Compares two Minecraft worlds block by block. By Maddie/Matta (E_DX). MIT licence.

    blocks.py compare BEFORE AFTER     fails unless nearly every block is the same
    blocks.py size WORLD               prints how many chunks it is, east and south

It reads the files by itself, with none of RBI Terrain's own code, so a mistake in one can't hide in the other.
"""
import collections
import pathlib
import struct
import sys
import zlib


class Nbt:
    """Reads Minecraft's own data format."""

    NUMBERS = {1: 'b', 2: 'h', 3: 'i', 4: 'q', 5: 'f', 6: 'd'}

    def __init__(self, data):
        self.data, self.at = data, 0

    def take(self, form):
        out = struct.unpack_from('>' + form, self.data, self.at)
        self.at += struct.calcsize('>' + form)
        return out if len(out) > 1 else out[0]

    def text(self):
        n = self.take('H')
        self.at += n
        return self.data[self.at - n:self.at].decode('utf-8', 'replace')

    def value(self, kind):
        if kind in self.NUMBERS:
            return self.take(self.NUMBERS[kind])
        if kind in (7, 11, 12):
            n = self.take('i')
            form = f'>{n}' + {7: 'b', 11: 'i', 12: 'q'}[kind]
            out = struct.unpack_from(form, self.data, self.at)
            self.at += struct.calcsize(form)
            return out
        if kind == 8:
            return self.text()
        if kind == 9:
            inner, n = self.take('b'), self.take('i')
            return [self.value(inner) for _ in range(n)]
        if kind == 10:
            out = {}
            while (k := self.take('b')) != 0:
                name = self.text()
                out[name] = self.value(k)
            return out
        raise ValueError(f'unknown kind {kind}')

    @classmethod
    def read(cls, data):
        n = cls(data)
        assert n.take('b') == 10
        n.text()
        return n.value(10)


def regions(world):
    """The overworld's region folder: newer versions of the game keep it somewhere else."""
    world = pathlib.Path(world)
    for p in ('dimensions/minecraft/overworld/region', 'region'):
        files = sorted((world / p).glob('r.*.mca'))
        if files:
            return files
    sys.exit(f'there is no land in {world}')


def chunks(world):
    for f in regions(world):
        data = f.read_bytes()
        for i in range(1024):
            at = struct.unpack_from('>I', data, i * 4)[0]
            if not at:
                continue
            start = (at >> 8) * 4096
            n, how = struct.unpack_from('>IB', data, start)
            body = data[start + 5:start + 4 + n]
            if how == 2:
                body = zlib.decompress(body)
            elif how != 3:
                sys.exit(f'{f.name} is packed in a way this cannot read ({how})')
            c = Nbt.read(body)
            yield (c['xPos'], c['zPos']), c


def blocks(section):
    """The names of a section's 4096 blocks."""
    b = section.get('block_states')
    if not b:
        return ['minecraft:air'] * 4096
    names = [p if isinstance(p, str) else p['Name'] for p in b['palette']]
    data = b.get('data')
    if not data:
        return [names[0]] * 4096
    bits = max(4, (len(names) - 1).bit_length())
    each, mask = 64 // bits, (1 << bits) - 1
    return [names[(data[k // each] >> (k % each * bits)) & mask] for k in range(4096)]


def compare(before, after):
    new = dict(chunks(after))
    same = total = 0
    changed = collections.Counter()
    missing = 0
    for where, c in chunks(before):
        other = new.get(where)
        if other is None or other.get('Status', '').split(':')[-1] != 'full':
            missing += 1
            continue
        theirs = {s['Y']: s for s in other['sections']}
        for s in c['sections']:
            a, b = blocks(s), blocks(theirs.get(s['Y'], {}))
            total += 4096
            if a == b:
                same += 4096
                continue
            for x, y in zip(a, b):
                if x == y:
                    same += 1
                else:
                    changed[x, y] += 1
    print(f'{same:,} of {total:,} blocks are the same; {missing} chunks are missing')
    for (x, y), n in changed.most_common(25):
        print(f'{n:>9,}  {x}  became  {y}')
    if missing or not total or same / total < 0.999:
        sys.exit('The game changed the world too much.')


def size(world):
    at = [w for w, _ in chunks(world)]
    print(max(x for x, _ in at) + 1, max(z for _, z in at) + 1)


if __name__ == '__main__':
    if sys.argv[1:2] == ['compare'] and len(sys.argv) == 4:
        compare(sys.argv[2], sys.argv[3])
    elif sys.argv[1:2] == ['size'] and len(sys.argv) == 3:
        size(sys.argv[2])
    else:
        sys.exit(__doc__)
