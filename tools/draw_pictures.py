# Super Wallpapers for Samsung - brings Xiaomi's and Meizu's super wallpapers to Samsung Galaxy phones
# Copyright (C) 2026 Hüseyin Yamakoğlu <huseyin@yamakoglu.com>
#
# This file is part of Super Wallpapers for Samsung.
#
# Super Wallpapers for Samsung is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, version 3.
#
# Super Wallpapers for Samsung is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with Super Wallpapers for Samsung.  If not, see <https://www.gnu.org/licenses/>.
#
# SPDX-License-Identifier: GPL-3.0-only

"""Draws the pictures for wallpapers that are not installed, with nothing but noise and light.

They only resemble the wallpapers: nothing in them comes from Xiaomi or Meizu. Needs numpy and Pillow.
"""

from pathlib import Path

import numpy as np
from PIL import Image

OUTPUT = Path(__file__).parent.parent / 'app/src/main/res/drawable-nodpi'

# The size of a picture and how many points are computed for each pixel in both directions.
W, H, S = (368, 704, 2)
rng = np.random.default_rng(7)


def lattice(p, seed):
    """Value noise on 3D points (N,3)."""
    i = np.floor(p).astype(np.int64)
    f = p - i
    f = f * f * f * (f * (f * 6 - 15) + 10)

    def h(ix, iy, iz):
        n = ix * 73856093 ^ iy * 19349663 ^ iz * 83492791 ^ seed * 2654435761
        n = (n ^ n >> 13) * 1274126177 & 2147483647
        n = (n ^ n >> 16) * 60493 & 2147483647
        return n % 65536 / 65535.0
    r = 0
    for dx in (0, 1):
        for dy in (0, 1):
            for dz in (0, 1):
                w = (f[..., 0] if dx else 1 - f[..., 0]) * (f[..., 1] if dy else 1 - f[..., 1]) * (f[..., 2] if dz else 1 - f[..., 2])
                r = r + w * h(i[..., 0] + dx, i[..., 1] + dy, i[..., 2] + dz)
    return r * 2 - 1


def fbm(p, seed, octaves=6, gain=0.5, lac=2.03):
    r = 0
    a = 1
    t = 0
    for o in range(octaves):
        r = r + a * lattice(p * lac ** o + 17.3 * o, seed + o)
        t += a
        a *= gain
    return r / t


def ridged(p, seed, octaves=6):
    r = 0
    a = 1
    t = 0
    for o in range(octaves):
        r = r + a * (1 - np.abs(lattice(p * 2.05 ** o + 9.1 * o, seed + o))) ** 2
        t += a
        a *= 0.5
    return r / t


def mix(a, b, t):
    t = np.clip(t, 0, 1)[..., None]
    return np.asarray(a, float) * (1 - t) + np.asarray(b, float) * t


def step(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def rgb(h):
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)]) / 255.0


def grid():
    y, x = np.mgrid[0:H * S, 0:W * S]
    return ((x + 0.5) / S, (y + 0.5) / S)
X, Y = grid()


def rot(ax, ay, az):
    ax, ay, az = np.radians([ax, ay, az])
    c, s = (np.cos, np.sin)
    Rx = np.array([[1, 0, 0], [0, c(ax), -s(ax)], [0, s(ax), c(ax)]])
    Ry = np.array([[c(ay), 0, s(ay)], [0, 1, 0], [-s(ay), 0, c(ay)]])
    Rz = np.array([[c(az), -s(az), 0], [s(az), c(az), 0], [0, 0, 1]])
    return Rz @ Ry @ Rx


def space(top='0b1222', bottom='020308', stars=70):
    im = mix(rgb(top), rgb(bottom), Y / H)
    for _ in range(stars):
        x, y, r, b = (rng.uniform(0, W), rng.uniform(0, H), rng.uniform(0.45, 1.0), rng.uniform(0.15, 0.8))
        im += (b * np.exp(-((X - x) ** 2 + (Y - y) ** 2) / (r * r)))[..., None] * np.array([0.9, 0.95, 1])
    return im


def sphere(cx, cy, R):
    x = (X - cx) / R
    y = (Y - cy) / R
    r2 = x * x + y * y
    z = np.sqrt(np.clip(1 - r2, 0, 1))
    r = np.sqrt(r2)
    return (np.stack([x, y, z], -1), r, np.clip((1 - r) * R * S / 1.0 + 0.5, 0, 1))


def bump(n, height, strength):
    """Tilts the normals by the slope of a height field on the picture."""
    gy, gx = np.gradient(height)
    v = n.copy()
    v[..., 0] -= strength * gx
    v[..., 1] -= strength * gy
    return v / np.linalg.norm(v, axis=-1, keepdims=True)


def light(n, d):
    d = np.array(d, float)
    d /= np.linalg.norm(d)
    return np.clip((n * d).sum(-1), 0, 1)


def over(im, c, a):
    return im * (1 - a[..., None]) + c * a[..., None]


def glow(im, r, R, color, width, power, d=None, n=None):
    g = np.exp(-np.clip(r - 1, 0, None) * R / width) * (r >= 1) * power
    if d is not None:
        u = np.stack([n[..., 0], n[..., 1]], -1) / np.maximum(r, 1e-06)[..., None]
        d = np.array(d[:2]) / np.linalg.norm(d)
        g = g * np.clip(0.35 + 0.75 * (u * d).sum(-1), 0, 1)
    return im + g[..., None] * rgb(color)


def craters(p, seed, count, small, big, depth):
    g = np.random.default_rng(seed)
    h = np.zeros(p.shape[:-1])
    tone = np.zeros_like(h)
    for _ in range(count):
        c = g.normal(size=3)
        c /= np.linalg.norm(c)
        R = small * (big / small) ** g.uniform() ** 2.6
        d = np.linalg.norm(p - c, axis=-1) / R
        m = d < 1.9
        if not m.any():
            continue
        q = d[m]
        bowl = np.where(q < 1, (q * q - 1) * 0.9 + 0.18, 0.18 * np.exp(-((q - 1) / 0.28) ** 2) + 0 * q)
        h[m] += depth * R * bowl
        tone[m] += 0.5 * np.exp(-((q - 1) / 0.45) ** 2) * g.uniform(0.2, 1)
    return (h, tone)


def save(im, name):
    im = np.clip(im, 0, 1)
    pixels = (im * 255 + 0.5).astype(np.uint8)
    Image.fromarray(pixels).resize((W, H), Image.LANCZOS).save(OUTPUT / f'picture_{name}.webp', quality=86, method=6)


def earth():
    R = 150
    n, r, a = sphere(W * 0.5, H * 0.5, R)
    p = n @ rot(-18, 200, -20).T
    L = (-0.55, -0.5, 0.68)
    im = space()
    f = fbm(p * 1.5 + 3, 11, 7) + 0.12 * fbm(p * 7, 4, 4)
    land = step(0.05, 0.09, f)
    lat = np.abs(p[..., 1] + 0.04 * fbm(p * 5, 8, 3))
    sea = mix(rgb('061a4a'), rgb('1c6fb8'), step(-0.35, 0.06, f))
    dry = fbm(p * 2.2 + 8, 21, 5)
    ground = mix(rgb('2f6b34'), rgb('b79a5b'), step(-0.12, 0.22, dry) - 0.8 * step(0.45, 0.75, lat))
    ground = mix(ground, rgb('6d6a4a'), step(0.2, 0.6, fbm(p * 6, 31, 4)))
    c = mix(sea, 0, np.zeros_like(r)) * (1 - land[..., None]) + ground * land[..., None]
    c = mix(c, rgb('eef4fa'), step(0.8, 0.88, lat))
    v = bump(n, f * land, 14)
    d = light(v, L)
    spec = light(n, np.array(L) / np.linalg.norm(L) + np.array([0, 0, 1])) ** 60 * (1 - land) * 0.5
    c = c * (0.05 + 1.25 * d)[..., None] + spec[..., None]
    cl = step(0.02, 0.5, fbm(p * np.array([2.1, 3.6, 2.1]) + fbm(p * 2, 61, 4)[..., None] * 0.9, 51, 7)) * 0.92
    c = over(c, np.ones(3) * (0.06 + 1.15 * light(n, L))[..., None], cl)
    rim = (1 - n[..., 2]) ** 3
    c = c + rim[..., None] * rgb('4fa3ff') * (0.15 + 1.0 * light(n, L))[..., None]
    im = glow(im, r, R, '3d8bff', 11, 0.75, L, n)
    save(over(im, c, a), 'earth')


def moon():
    R = 146
    n, r, a = sphere(W * 0.5, H * 0.5, R)
    p = n @ rot(10, 35, 12).T
    L = (-0.62, -0.42, 0.6)
    im = space(stars=60)
    mare = step(-0.1, 0.22, fbm(p * 1.25 + 5, 71, 5))
    h, t = craters(p, 3, 620, 0.012, 0.13, 0.6)
    h2 = fbm(p * 9, 77, 5) * 0.012
    v = bump(n, (h + h2) * R, 1.15)
    d = light(v, L)
    c = mix(rgb('d2d1cf'), rgb('62656e'), mare) * (1 + 0.1 * fbm(p * 14, 78, 4) + 0.16 * t)[..., None]
    c = c * (0.03 + 1.2 * d)[..., None]
    im = glow(im, r, R, '9fb2d0', 7, 0.22, L, n)
    save(over(im, c, a), 'moon')


def mars():
    R = 146
    n, r, a = sphere(W * 0.5, H * 0.5, R)
    p = n @ rot(-14, 120, 18).T
    L = (-0.6, -0.45, 0.62)
    im = space('140d12', '030203', 60)
    b = fbm(p * 1.6 + 2, 81, 6) + 0.25 * fbm(p * np.array([2, 5, 2]), 85, 5)
    dark = step(0.02, 0.34, b)
    h, t = craters(p, 9, 420, 0.014, 0.13, 0.8)
    can = ridged(p * 2.1 + 4, 88, 6)
    v = bump(n, (h + fbm(p * 7, 90, 6) * 0.02 + can * 0.02) * R, 1.0)
    d = light(v, L)
    c = mix(rgb('d4743b'), rgb('7a2f17'), dark)
    c = mix(c, rgb('e9a56b'), step(0.15, 0.5, fbm(p * 2.7 + 9, 95, 5)))
    c = c * (1 + 0.12 * t + 0.1 * fbm(p * 16, 99, 4))[..., None]
    lat = -p[..., 1] + 0.05 * fbm(p * 6, 97, 4)
    c = mix(c, rgb('f4ece4'), step(0.895, 0.935, lat))
    c = c * (0.04 + 1.25 * d)[..., None]
    rim = (1 - n[..., 2]) ** 4
    c = c + rim[..., None] * rgb('ffb27d') * (0.65 * light(n, L))[..., None]
    im = glow(im, r, R, 'ff7a3c', 7, 0.38, L, n)
    save(over(im, c, a), 'mars')


def saturn():
    R = 86
    cx, cy = (W * 0.5, H * 0.5)
    n, r, a = sphere(cx, cy, R)
    tilt, roll = (np.radians(21), np.radians(-24))
    L = (-0.62, -0.38, 0.68)
    im = space('0a1a1c', '010405', 60)
    x = (X - cx) / R
    y = (Y - cy) / R
    u = x * np.cos(roll) + y * np.sin(roll)
    w = -x * np.sin(roll) + y * np.cos(roll)
    q = np.hypot(u, w / np.sin(tilt))
    front = w > 0

    def rings(q):
        z = np.zeros_like(q)
        pts = np.stack([q * 9, z, z], -1)
        fine = np.stack([q * 46, z + 3, z], -1)
        o = (0.62 + 0.34 * fbm(pts, 5, 4) + 0.28 * fbm(fine, 6, 3)) * step(1.24, 1.3, q) * (1 - step(2.16, 2.2, q))
        o *= 1 - 0.92 * step(1.905, 1.925, q) * (1 - step(1.975, 1.995, q))
        o *= 0.45 + 0.55 * step(1.45, 1.56, q)
        col = mix(rgb('6f8f72'), rgb('e8dcae'), step(1.3, 1.85, q) + 0.5 * fbm(pts + 4, 8, 3))
        col = mix(col, rgb('9fb59a'), step(1.97, 2.15, q))
        return (col, np.clip(o, 0, 1) * 0.95)
    col, o = rings(q)
    d = np.array(L) / np.linalg.norm(L)
    shade = np.ones_like(q)
    # The planet's shadow lies on the rings on the side away from the sun.
    away = x * d[0] + y * d[1] < 0
    across = np.abs(x * d[1] - y * d[0]) / np.hypot(d[0], d[1])
    shade = np.where(away & ~front, 1 - 0.93 * (1 - step(0.93, 1.03, across)), 1)
    c_ring = col * (0.95 * shade)[..., None]
    im = over(im, c_ring, np.where(front, 0, o))
    R3 = rot(-21, 0, 0)
    ax = np.stack([n[..., 0] * np.cos(roll) + n[..., 1] * np.sin(roll), -n[..., 0] * np.sin(roll) + n[..., 1] * np.cos(roll), n[..., 2]], -1) @ R3.T
    lat = ax[..., 1] + 0.01 * fbm(ax * np.array([3, 9, 3]), 41, 4)
    z = np.zeros_like(lat)
    band = fbm(np.stack([z + 1.5, lat * 7, z], -1), 44, 4)
    fine = fbm(np.stack([z + 4, lat * 30, z], -1), 47, 3)
    c = mix(rgb('f1e6b8'), rgb('b9a56c'), 0.5 + 1.1 * band)
    c = mix(c, rgb('86a58a'), step(0.35, 1.0, np.abs(lat)) * 0.75)
    c = c * (1 + 0.1 * fine)[..., None]
    l = light(n, L)
    c = c * (0.03 + 1.18 * l)[..., None]
    wr = -(n[..., 0] * -np.sin(roll) + n[..., 1] * np.cos(roll))
    sh = np.exp(-((wr - 0.16) / 0.045) ** 2) * 0.55
    c = c * (1 - sh * step(0, 0.3, l))[..., None]
    rim = (1 - n[..., 2]) ** 3
    c = c + rim[..., None] * rgb('6fd0c8') * (0.5 * l)[..., None]
    im = over(im, c, a)
    im = over(im, c_ring * 1.05, np.where(front, o, 0))
    save(im, 'saturn')


def geometry():
    im = mix(rgb('a9c4ff'), rgb('5f86ee'), Y / H * 0.7 + X / W * 0.3)

    def disc(im, cx, cy, rx, ry, ang, c1, c2, alpha, th=0, side=None, soft=1.2):
        t = np.radians(ang)
        x = X - cx
        y = Y - cy
        u = x * np.cos(t) + y * np.sin(t)
        w = -x * np.sin(t) + y * np.cos(t)

        def inside(w):
            k = np.hypot(u / rx, w / ry)
            return np.clip((1 - k) * min(rx, ry) / soft, 0, 1)
        if th:
            body = np.maximum(inside(w - th), np.clip((rx - np.abs(u)) / soft, 0, 1) * (w > 0) * (w < th))
            g = mix(rgb(side[0]), rgb(side[1]), (u / rx + 1) / 2)
            im = over(im, g, body * alpha)
        f = inside(w)
        g = mix(rgb(c1), rgb(c2), (u / rx * 0.5 + w / ry * 0.5 + 1) / 2)
        im = over(im, g, f * alpha)
        edge = np.exp(-((np.hypot(u / rx, w / ry) - 1) * min(rx, ry) / 1.6) ** 2)
        return im + (edge * 0.22 * alpha)[..., None]

    def shadow(im, cx, cy, rx, ry, ang, s):
        t = np.radians(ang)
        x = X - cx
        y = Y - cy
        u = x * np.cos(t) + y * np.sin(t)
        w = -x * np.sin(t) + y * np.cos(t)
        return im * (1 - s * np.exp(-np.clip(np.hypot(u / rx, w / ry) - 0.55, 0, None) ** 2 * 7))[..., None]

    def ball(im, cx, cy, R, c1, c2):
        n, r, a = sphere(cx, cy, R)
        l = light(n, (-0.45, -0.65, 0.6))
        c = mix(rgb(c1), rgb(c2), l) + (light(n, (-0.3, -0.5, 0.85)) ** 40 * 0.35)[..., None]
        return over(shadow(im, cx + R * 0.22, cy + R * 0.45, R * 1.25, R * 1.1, 0, 0.3), c, a)
    im = disc(im, W * 0.36, H * 0.36, 150, 150, 0, 'd6e4ff', '86a8f8', 0.7)
    im = shadow(im, W * 0.62, H * 0.36, 90, 90, 0, 0.28)
    im = disc(im, W * 0.6, H * 0.27, 62, 30, 16, 'ffa3bd', 'e0557f', 1, 96, ('b5315f', 'ee6f97'))
    im = disc(im, W * 0.16, H * 0.6, 120, 28, -24, '9a94e6', '5f58b8', 1, 16, ('3b377f', '7771d2'))
    im = ball(im, W * 0.56, H * 0.66, 84, '5b1f74', 'ff7fa6')
    im = ball(im, W * 0.2, H * 0.86, 38, '2b3a9c', '8fb4ff')
    im = disc(im, W * 0.86, H * 0.83, 120, 120, 0, 'e6eeff', '9dbbff', 0.55)
    save(im, 'geometry')


def snow():
    s = H * S
    sky = mix(rgb('3d5f8c'), rgb('f3b183'), step(0.05, 0.58, Y / H))
    sky = mix(sky, rgb('ffd9ae'), np.exp(-(((X - W * 0.8) / 150) ** 2 + ((Y - H * 0.5) / 120) ** 2)) * 0.8)
    c0 = fbm(np.stack([X / 170, Y / 46, X * 0], -1), 12, 5)
    sky = mix(sky, rgb('ffe6cf'), step(0.05, 0.6, c0) * step(0.1, 0.4, Y / H) * 0.5)
    im = sky
    # A height field seen from the front and a little above: near rows hide those behind them. One unit has the same
    # length in all directions, or the mountain looks squeezed.
    nx, nz = (W * S, 2000)
    unit = 250
    above = np.radians(24)
    xs = (np.arange(nx) + 0.5 - nx / 2) / S / unit
    zs = np.linspace(-1.6, 1.7, nz)
    gx, gz = np.meshgrid(xs, zs)
    dx = gx - 0.04
    dz = gz - 1.0
    d = np.hypot(dx, dz)
    ang = np.arctan2(dz, dx)
    o = np.zeros_like(gx)
    warp = fbm(np.stack([gx * 2.2, gz * 2.2, o + 7], -1), 3, 4) * 0.16
    ridge = ridged(np.stack([gx * 1.7 + warp, gz * 1.7 + warp, o + 2], -1), 5, 8)
    cone = np.clip(1 - d * (1.02 + 0.2 * np.cos(3 * ang + 2.2 + 1.5 * warp)), 0, None)
    h = cone ** 1.12 * (0.8 + 0.34 * (ridge - 0.5)) + 0.28 * np.clip(1 - d / 0.6, 0, None) ** 1.2 + 0.15 * ridge * np.clip(d, 0, 1) ** 0.8 + 0.006 * fbm(np.stack([gx * 18, gz * 18, o], -1), 9, 4)
    hz, hx = np.gradient(h, zs, xs)
    no = np.stack([-hx, np.ones_like(h), -hz], -1)
    no /= np.linalg.norm(no, axis=-1, keepdims=True)
    sun = np.array([0.8, 0.38, -0.3])
    sun /= np.linalg.norm(sun)
    li = np.clip((no * sun).sum(-1), 0, 1)
    sn = step(0.4, 0.6, no[..., 1] + 0.22 * fbm(np.stack([gx * 9, gz * 9, o + 5], -1), 15, 5) + 0.1 * h)
    rock = mix(rgb('2f3650'), rgb('6a5960'), 0.5 + fbm(np.stack([gx * 12, gz * 12, o], -1), 19, 4))
    col = rock * (1 - sn[..., None]) + rgb('e4ecf9') * sn[..., None]
    col = col * (rgb('6583b8') * 0.62 + np.array([1.25, 0.8, 0.5]) * (0.95 * li)[..., None])
    out = np.zeros((s, nx, 3))
    al = np.zeros((s, nx))
    top = np.full(nx, s)
    for k in range(nz):
        yi = np.clip((H * 0.84 - (np.sin(above) * zs[k] + np.cos(above) * h[k]) * unit) * S, 0, s - 1).astype(int)
        cc = mix(col[k], rgb('c9a9a6'), np.full(nx, np.clip((zs[k] - 0.9) * 0.5, 0, 1)))
        for i in np.nonzero(yi < top)[0]:
            out[yi[i]:top[i], i] = cc[i]
            al[yi[i]:top[i], i] = 1
        top = np.minimum(top, yi)
    im = over(im, out, al)
    fog = step(0.74, 1.05, Y / H + 0.07 * fbm(np.stack([X / 90, Y / 50, X * 0], -1), 33, 4))
    im = mix(im, rgb('7c8fb8'), fog * 0.8)
    save(im, 'snowmountain')


def flyme():
    im = mix(rgb('0a0410'), rgb('020104'), Y / H)
    R = 196
    cx, cy = (W * 0.86, H * 0.5)
    n, r, a = sphere(cx, cy, R)
    t = np.clip((Y - (cy - R)) / (2 * R), 0, 1)
    c = mix(rgb('ff2a3c'), rgb('7a1fd0'), step(0.3, 0.85, t))
    c = mix(c, rgb('3a0fb0'), step(0.8, 1.0, t))
    L = (-0.72, -0.35, 0.45)
    e = np.clip(1 - n[..., 2], 0, 1) ** 1.6
    c = c * (0.1 + 0.75 * light(n, L) ** 1.2 + 0.85 * e * np.clip(-n[..., 0] * 1.1 + 0.35, 0, 1))[..., None]
    im = glow(im, r, R, 'ff2a55', 22, 0.3, (-1, -0.4, 0), n)
    im = over(im, c, a)
    g = (rng.random(im.shape[:2]) - 0.5) * 0.012
    save(im + g[..., None], 'flyme')


if __name__ == '__main__':
    for draw in (earth, moon, mars, saturn, geometry, snow, flyme):
        draw()
