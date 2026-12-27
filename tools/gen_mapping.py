#!/usr/bin/env python3
"""Generates the texture -> block mapping shipped with the mod.

Usage: gen_mapping.py OUT_JSON TARGET_ASSETS [EXTRA_ASSETS...]

*_ASSETS are folders holding an extracted client jar (assets/minecraft/...). Blocks come only from
TARGET_ASSETS; EXTRA_ASSETS (newer versions) only contribute texture names, which get mapped by colour.

Every block state is drawn orthographically from the south (wall), above (floor) and below (ceiling).
If a state really shows a texture from that side it is used, otherwise the closest-coloured solid is.
Each pixel also gets a backing block so see-through textures keep their intended colour.
"""
import json, math, os, sys, itertools
from multiprocessing import Pool
from PIL import Image

VIEWS = ('wall', 'floor', 'ceiling')
TARGET = sys.argv[2]
N = 16

SKIP = ('item_frame', 'creaking_heart', 'infested_', 'moving_piston', 'command_block', 'structure_', 'jigsaw', 'fire', 'portal', 'water',
        'lava', 'frosted_ice', 'test_', 'light', 'barrier', 'bubble_column', 'spawner', 'vault', 'end_gateway')
SKIP_OK = ('fire_coral', 'shroomlight', 'froglight', 'lightning_rod', 'light_', 'waterlily', 'daylight')
# Not usable as a plain coloured solid: falls, melts, decays, dies, oxidises, explodes or stores things.
NOT_SOLID = ('sand', 'gravel', 'powder', 'anvil', 'leaves', 'coral', 'ice', 'snow', 'tnt', 'shulker', 'spawner',
             'magma', 'farmland', 'sculk', 'bedrock', 'dragon', 'glazed', 'mycelium', 'nylium', 'grass', 'podzol',
             'piston', 'observer', 'dried_ghast', 'creaking', 'reinforced', 'slab', 'stairs', 'budding', 'path',
             'redstone_lamp', 'bulb', 'furnace', 'smoker', 'barrel', 'dispenser', 'dropper', 'crafter', 'target', 'door', 'shelf', 'jukebox', 'note_block')


def load(root, kind, name):
    with open(f'{root}/assets/minecraft/{kind}/{name}.json') as f:
        return json.load(f)


def short(n):
    return n.split(':', 1)[-1]


def tex_image(root, name):
    im = Image.open(f'{root}/assets/minecraft/textures/block/{name}.png').convert('RGBA')
    w = im.width
    im = im.crop((0, 0, w, min(w, im.height)))
    return im if im.size == (N, N) else im.resize((N, N), Image.NEAREST)


_tex, _model = {}, {}

# States that grow, decay or otherwise change by themselves, dumped from the game by the in-game test.
TICKING = {}
with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'random_ticking.txt')) as _f:
    for _line in _f:
        _block, _, _props = _line.strip()[10:].rstrip(']').partition('[')
        TICKING.setdefault(_block, []).append(set(_props.split(',')) if _props else set())


def ticking(block, props):
    want = set(props.split(',')) if props else set()
    return any(want <= t for t in TICKING.get(block, ()))


def tex_px(name):
    if name not in _tex:
        try:
            _tex[name] = list(tex_image(TARGET, name).getdata())
        except FileNotFoundError:
            _tex[name] = None
    return _tex[name]


def model(name):
    name = short(name)
    if name not in _model:
        try:
            m = load(TARGET, 'models', name)
        except FileNotFoundError:
            m = {}
        t, e = {}, None
        if 'parent' in m:
            t, e = model(m['parent'])
        _model[name] = ({**t, **m.get('textures', {})}, m.get('elements', e))
    return _model[name]


def rot(p, axis, deg, o=(8, 8, 8)):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    x, y, z = (p[i] - o[i] for i in range(3))
    if axis == 'x': y, z = y * c - z * s, y * s + z * c
    elif axis == 'y': x, z = x * c + z * s, -x * s + z * c
    else: x, y = x * c - y * s, x * s + y * c
    return (x + o[0], y + o[1], z + o[2])


def corners(face, f, t):
    """Corners in texture order: top-left, bottom-left, top-right (enough to define the plane)."""
    (a, b, c), (d, e, g) = f, t
    return {'south': ((a, e, g), (a, b, g), (d, e, g)), 'north': ((d, e, c), (d, b, c), (a, e, c)),
            'west': ((a, e, c), (a, b, c), (a, e, g)), 'east': ((d, e, g), (d, b, g), (d, e, c)),
            'up': ((a, e, c), (a, e, g), (d, e, c)), 'down': ((a, b, g), (a, b, c), (d, b, g))}[face]


def default_uv(face, f, t):
    (a, b, c), (d, e, g) = f, t
    return {'south': (a, 16 - e, d, 16 - b), 'north': (16 - d, 16 - e, 16 - a, 16 - b),
            'west': (c, 16 - e, g, 16 - b), 'east': (16 - g, 16 - e, 16 - c, 16 - b),
            'up': (a, c, d, g), 'down': (a, 16 - g, d, 16 - c)}[face]


# world position -> (screen x, screen y, depth: larger is closer to the viewer)
PROJECT = {'wall': lambda p: (p[0], 16 - p[1], p[2]), 'floor': lambda p: (p[0], p[2], p[1]),
           'ceiling': lambda p: (p[0], 16 - p[2], -p[1])}


def quads(parts):
    for part in parts:
        textures, elements = model(part['model'])
        for el in elements or ():
            r = el.get('rotation')
            for face, fd in el.get('faces', {}).items():
                ref = fd['texture']
                for _ in range(8):
                    if isinstance(ref, dict): ref = ref.get('sprite', '')
                    if not ref.startswith('#') and ref not in textures: break
                    ref = textures.get(ref.lstrip('#'), '')
                ref = short(ref)
                if not ref.startswith('block/'): continue
                pts = corners(face, el['from'], el['to'])
                if r and 'axis' in r:
                    pts = [rot(p, r['axis'], r['angle'], r['origin']) for p in pts]
                pts = [rot(rot(p, 'x', -part.get('x', 0)), 'y', -part.get('y', 0)) for p in pts]
                u0, v0, u1, v1 = fd.get('uv') or default_uv(face, el['from'], el['to'])
                yield ref[6:], pts, (u0, v0, u1, v1), fd.get('rotation', 0), 'tintindex' in fd


def draw(parts, view):
    """Returns ([(rgba, texture) or None] * 256, tinted)."""
    proj = PROJECT[view]; hits = [[] for _ in range(N * N)]; tinted = False
    for name, pts, uv, turn, tint in quads(parts):
        px = tex_px(name)
        if px is None: continue
        (ox, oy, oz), (ax, ay, az), (bx, by, bz) = map(proj, pts)
        ax, ay, az, bx, by, bz = ax - ox, ay - oy, az - oz, bx - ox, by - oy, bz - oz
        det = bx * ay - by * ax
        if det < 1e-6: continue  # edge-on, or facing away from the viewer
        tinted |= tint
        xs = (ox, ox + ax, ox + bx, ox + ax + bx); ys = (oy, oy + ay, oy + by, oy + ay + by)
        for y in range(max(0, math.floor(min(ys))), min(N, math.ceil(max(ys)))):
            for x in range(max(0, math.floor(min(xs))), min(N, math.ceil(max(xs)))):
                dx, dy = x + .5 - ox, y + .5 - oy
                s, t = (dx * ay - dy * ax) / det, (bx * dy - by * dx) / det
                if not (0 <= s < 1 and 0 <= t < 1): continue
                z = oz + s * bz + t * az
                for _ in range(turn // 90): s, t = t, 1 - s
                u = min(15, max(0, int(uv[0] + (uv[2] - uv[0]) * s))); v = min(15, max(0, int(uv[1] + (uv[3] - uv[1]) * t)))
                c = px[v * N + u]
                if c[3]: hits[y * N + x].append((z, c, name))
    out = []
    for h in hits:
        if not h: out.append(None); continue
        h.sort(key=lambda q: -q[0])
        r = g = b = a = 0.0
        for _, c, _n in h:
            k = (1 - a) * c[3] / 255; r += k * c[0]; g += k * c[1]; b += k * c[2]; a += k
            if a > .999: break
        out.append(((r / a, g / a, b / a, a * 255), h[0][2]))
    return out, tinted


def states(name):
    """Yields (property string, parts) for every distinct look of a block."""
    d = load(TARGET, 'blockstates', name)
    first = lambda v: v[0] if isinstance(v, list) else v
    if 'variants' in d:
        for k, v in d['variants'].items(): yield k, [first(v)]
        return
    vals = {}
    def conds(w):
        if 'OR' in w or 'AND' in w:
            for c in w.get('OR', w.get('AND')): yield from conds(c)
        else: yield from w.items()
    for p in d['multipart']:
        for k, v in conds(p.get('when', {})): vals.setdefault(k, set()).update(str(v).lower().split('|'))
    for k, v in vals.items():
        if v & {'true', 'false'}: v |= {'true', 'false'}
        elif v & {'low', 'tall'}: v |= {'none', 'low', 'tall'}
    def ok(w, s):
        if 'OR' in w: return any(ok(c, s) for c in w['OR'])
        if 'AND' in w: return all(ok(c, s) for c in w['AND'])
        return all(s[k] in str(v).lower().split('|') for k, v in w.items())
    keys = sorted(vals)
    for combo in itertools.islice(itertools.product(*(sorted(vals[k]) for k in keys)), 512):
        s = dict(zip(keys, combo))
        yield ','.join(f'{k}={v}' for k, v in s.items()), [first(p['apply']) for p in d['multipart'] if ok(p.get('when', {}), s)]


def render_block(name):
    res, seen = [], set()
    for props, parts in states(name):
        if ticking(name, props): continue
        for view in VIEWS:
            key = (view, json.dumps(parts, sort_keys=True))
            if key in seen: continue
            seen.add(key)
            img, tinted = draw(parts, view)
            if any(img): res.append((view, f'minecraft:{name}' + (f'[{props}]' if props else ''), img, tinted))
    return res


def mean(px):
    a = sum(p[3] for p in px)
    return tuple(sum(p[i] * p[3] for p in px) / a for i in range(3)) if a else (0, 0, 0)


def lab(c):
    r, g, b = ((v / 255 / 12.92) if v <= 10 else ((v / 255 + .055) / 1.055) ** 2.4 for v in c)
    l, m, s = ((.4122 * r + .5363 * g + .0515 * b) ** (1 / 3), (.2119 * r + .6807 * g + .1074 * b) ** (1 / 3),
               (.0883 * r + .2817 * g + .6300 * b) ** (1 / 3))
    return (.2105 * l + .7936 * m - .0041 * s, 1.978 * l - 2.4286 * m + .4506 * s, .0259 * l + .7828 * m - .8087 * s)


def dist(a, b):
    """Lightness, chroma and hue difference, with hue errors (red turning orange) costing the most."""
    (l, a1, b1), (m, a2, b2) = lab(a), lab(b)
    dc = math.hypot(a1, b1) - math.hypot(a2, b2)
    dh2 = max(0, (a1 - a2) ** 2 + (b1 - b2) ** 2 - dc * dc)
    return math.sqrt((l - m) ** 2 + dc * dc + 16 * dh2)


def main():
    out = sys.argv[1]
    names = sorted(f[:-5] for f in os.listdir(f'{TARGET}/assets/minecraft/blockstates'))
    names = [n for n in names if not any(s in n for s in SKIP) or any(s in n for s in SKIP_OK)]
    with Pool(max(1, (os.cpu_count() or 2) // 2)) as pool:
        rendered = [r for rs in pool.imap(render_block, names, chunksize=8) for r in rs]

    textures = {}
    for root in sys.argv[2:]:
        for f in sorted(os.listdir(f'{root}/assets/minecraft/textures/block')):
            if f.endswith('.png') and f[:-4] not in textures: textures[f[:-4]] = list(tex_image(root, f[:-4]).getdata())

    colours, glassy = {}, set()
    for t, px in textures.items():
        vis = [p for p in px if p[3]]
        if not vis: continue
        c = mean(px)
        if sum(p[3] < 250 for p in vis) > len(vis) / 2:  # translucent (stained glass, ice): seen over black
            c = tuple(sum(p[i] * p[3] for p in vis) / 255 / len(vis) for i in range(3))
            if len(vis) == len(px): glassy.add(t)
        colours[t] = c

    result = {'colors': {t: '%02x%02x%02x' % tuple(round(v) for v in c) for t, c in colours.items()}}
    waxed = set(names)
    for view in VIEWS:
        shows, solids = {}, {}
        for v, state, img, tinted in rendered:
            if v != view or tinted: continue
            block = state[10:].split('[')[0]
            vis = [p for p in img if p]
            count = {}
            for p in vis: count[p[1]] = count.get(p[1], 0) + 1
            for t, n in count.items():
                if t in colours and n >= .6 * len(vis): shows.setdefault(t, []).append((state, block, img))
            if len(vis) == 256 and all(p[0][3] > 254 for p in vis) and not any(s in block for s in NOT_SOLID) \
                    and 'waxed_' + block not in waxed:
                c = mean([p[0] for p in vis])
                noise = sum(math.dist(p[0][:3], c) for p in vis) / 256 / 255
                if noise < .2 and (block not in solids or noise < solids[block][2]): solids[block] = (state, c, noise)
        solids = list(solids.values())

        def solid(c):
            return min(solids, key=lambda s: dist(s[1], c) + s[2] * .15)
        black = 'minecraft:black_concrete'
        glass = [(f'minecraft:{t}', colours[t]) for t in glassy if t.endswith('stained_glass')]
        table = {}
        for t, c in colours.items():
            want = textures[t]; need = sum(p[3] > 0 for p in want); best = None
            for state, block, img in shows.get(t, ()):
                if sum(1 for p in img if p and p[1] == t) < .5 * need: continue
                err = sum((sum(abs(p[0][i] * p[0][3] - q[i] * q[3]) for i in range(3)) / 255 + abs(p[0][3] - q[3])) if p
                          else sum(q[i] * q[3] for i in range(3)) / 255 + q[3] for p, q in zip(img, want))
                key = (round(err), 'waxed_' + block in waxed, len(state), state)
                if best is None or key < best[0]: best = (key, state)
            back = black if t in glassy else solid(c)[0]
            if best: table[t] = [best[1], back]
            else:
                g = min(glass, key=lambda s: dist(s[1], c)); s = solid(c)
                table[t] = [g[0], black] if dist(g[1], c) < dist(s[1], c) else [s[0], s[0]]
            table[t].append(1 if best else 0)
        result[view] = table
        print(view, len(table), 'textures,', sum(v[2] for v in table.values()), 'shown by a real block,', len(solids), 'solids')
    with open(out, 'w') as f: json.dump(result, f, separators=(',', ':'), sort_keys=True)


if __name__ == '__main__':
    main()
