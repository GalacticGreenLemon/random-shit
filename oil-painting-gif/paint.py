"""Repaint a picture as a looping oil painting, one brush stroke at a time.

    python paint.py picture.webp painting.gif
    python paint.py picture.webp preview.png      (first frame only, for quick tweaks)
"""
import subprocess
import sys
import tempfile
from multiprocessing import Pool
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

N = 1024          # size the painting is worked at
OUT = 640         # size of the finished gif
FRAMES, FPS = 48, 15
DRIFT = 46        # how far a stroke travels along the flow during its life, in px
SWAY = 7          # how far the whole smoke rocks back and forth, in px

# (brush width, stroke length, spacing, detail needed before a stroke is placed, paint thickness)
LAYERS = [(46, 150, 19, 0.0, 0.6),
          (22, 84, 10, 0.0, 0.8),
          (11, 46, 6.0, 0.016, 1.0),
          (6, 26, 3.9, 0.034, 0.9),
          (3.4, 14, 2.6, 0.050, 0.7),
          (2.3, 8, 1.8, 0.050, 0.5)]

# Hand-placed for this picture, as fractions of its size: (x, y, radius x, radius y)
STILL = [(.515, .47, .225, .185), (.63, .62, .14, .10), (.555, .17, .06, .035)]  # face, cheek, red eye
FINE = [(.372, .482, .075, .042), (.590, .478, .080, .045), (.472, .530, .070, .062)]  # eyes, nose
INK = (.43, .655, .145, .085)  # the black mass over the mouth, which keeps moving

# Paint box, from darkest to lightest
RAMP_AT = [0, .14, .30, .46, .64, .84, 1]
RAMP = np.array([(12, 9, 16), (34, 24, 34), (62, 60, 70), (104, 112, 110),
                 (166, 152, 126), (228, 208, 172), (252, 243, 220)]) / 255


def blur(a, sigma):
    pad = int(3 * sigma) + 1
    a = np.pad(a, pad, mode="reflect")
    fy, fx = np.fft.fftfreq(a.shape[0])[:, None], np.fft.rfftfreq(a.shape[1])
    out = np.fft.irfft2(np.fft.rfft2(a) * np.exp(-2 * (np.pi * sigma) ** 2 * (fx**2 + fy**2)), a.shape)
    return out[pad:-pad, pad:-pad]


def blur_rgb(a, sigma):
    return np.dstack([blur(a[..., i], sigma) for i in range(3)])


def blob(x, y, rx, ry):
    gy, gx = np.mgrid[0:N, 0:N] / N
    d = np.hypot((gx - x) / rx, (gy - y) / ry)
    return np.clip((1.18 - d) / .36, 0, 1)


def mix_paint(img, rng):
    """Swap the picture's grey print colours for oil pigments."""
    lum = img @ [.3, .59, .11]
    red = np.clip((img[..., 0] - img[..., 1:].mean(-1) - .06) / .22, 0, 1)[..., None]
    lum = np.clip((lum - .13) / .74, 0, 1)
    base = np.dstack([np.interp(lum, RAMP_AT, RAMP[:, i]) for i in range(3)])
    # Large soft patches of warm and cool, strongest in the mid tones
    warm = blur(rng.standard_normal((N, N)), 70)
    warm = (warm / warm.std())[..., None] * (4 * lum * (1 - lum))[..., None]
    base *= 1 + warm * [.13, 0, -.13]
    cadmium = np.array([.93, .20, .13]) * (.30 + 1.05 * lum[..., None]) + .10 * lum[..., None]
    return np.clip(base * (1 - red) + cadmium * red, 0, 1)


def flow_field(img, sigma):
    """Unit vectors running along the lines of the picture."""
    xx = xy = yy = 0
    for c in range(3):
        gy, gx = np.gradient(blur(img[..., c], 1.5))
        xx, xy, yy = xx + gx * gx, xy + gx * gy, yy + gy * gy
    # The wide blur only takes over where there are no lines nearby
    xx, xy, yy = (blur(j, sigma) + .08 * blur(j, 24) for j in (xx, xy, yy))
    ang = .5 * np.arctan2(2 * xy, xx - yy) + np.pi / 2
    fx, fy = np.cos(ang), np.sin(ang)
    # A line has no direction of its own, so make everything turn around the face
    gy, gx = np.mgrid[0:N, 0:N] / N - .5
    sign = np.where(fx * -gy + fy * gx >= 0, 1, -1)
    return fx * sign, fy * sign


def make_brushes(rng, count=12, h=40, w=160):
    """Opacity and paint-ridge textures for a handful of bristle brushes."""
    u, v = np.linspace(0, 1, w), np.linspace(-1, 1, h)[:, None]
    brushes = []
    for _ in range(count):
        hair = np.convolve(rng.random(h + 4), [.2, .6, .2], "same")[2:-2, None]
        hair = (hair - hair.min()) / np.ptp(hair)
        start, end = .03 + .07 * rng.random((h, 1)), .74 + .24 * hair  # ragged tip
        a = np.clip((u - start) / .05, 0, 1) * np.clip((end - u) / .10, 0, 1)
        a *= np.clip((1 - np.abs(v)) / .22, 0, 1) * (1 - .55 * (1 - hair) * u)  # runs dry
        ridge = (.35 + .65 * hair) * (.8 + .5 * np.abs(v) ** 3) + .35 * np.exp(-((u - .8) / .1) ** 2)
        a[0] = a[-1] = a[:, 0] = a[:, -1] = 0  # lookups are clamped, so the rim must be empty
        brushes.append((a.astype("f4"), (ridge * np.ones_like(a)).astype("f4")))
    return brushes


def at(field, x, y):
    return field[np.clip(y, 0, N - 1).astype(int), np.clip(x, 0, N - 1).astype(int)]


def plan(path):
    """Decide every stroke once: where it lives, its colour and the path it drifts along."""
    rng = np.random.default_rng(7)
    pic = Image.open(path).convert("RGB").resize((N, N), Image.LANCZOS)
    img = blur_rgb(np.asarray(pic) / 255, 1.3)  # drop the print grain
    fine = np.max([blob(*b) for b in FINE], axis=0)
    face, ink = blob(*STILL[0]), blob(*INK)
    # Thin pen lines on the skin would turn into wrinkles, so wipe them off
    skin = (face * (1 - fine) * (1 - ink))[..., None]
    smooth = blur_rgb(np.asarray(pic.filter(ImageFilter.MedianFilter(13))) / 255, 2)
    img = img * (1 - skin) + smooth * skin
    broad, close = flow_field(img, 5), flow_field(img, 2.2)
    fx, fy = (np.where(fine > .5, c, b) for b, c in zip(broad, close))
    ref = mix_paint(img, rng)
    still = np.max([blob(*b) for b in STILL], axis=0) * (1 - .75 * ink)
    move = blur(1 - still, 8).clip(0, 1)

    layers = []
    for width, length, gap, need, thick in LAYERS:
        target = blur_rgb(ref, width * .16)
        # Moving strokes spend part of their life faded out, so moving areas get extra ones
        n = int((N / gap) ** 2 * 1.5)
        x, y = rng.uniform(-10, N + 10, (2, n))
        detail = blur(np.abs(ref - blur_rgb(ref, width * .9)).mean(-1), width * .3)
        keep = (at(detail, x, y) > need) & (rng.random(n) < .67 + .33 * at(move, x, y))
        x, y = x[keep], y[keep]
        n, m = len(x), at(move, x, y)

        track = np.zeros((9, 2, n))
        for way in (1, -1):
            px, py = x.copy(), y.copy()
            for k in range(5):
                track[4 + way * k] = px, py
                for _ in range(4):
                    step = way * DRIFT / 32 * m
                    px, py = px + step * at(fx, px, py), py + step * at(fy, px, py)

        colour = at(target, x, y) * (1 + .09 * rng.standard_normal((n, 1)) + .035 * rng.standard_normal((n, 3)))
        layers.append(dict(track=track, move=m, birth=rng.random(n), colour=colour.clip(0, 1).astype("f4"),
                           width=width * rng.uniform(.75, 1.25, n), length=length * rng.uniform(.7, 1.25, n),
                           brush=rng.integers(0, 12, n), thick=thick * (.45 + .55 * m)))
    return dict(layers=layers, fx=fx, fy=fy, brushes=make_brushes(rng), weave=rng.random((N, N)))


def pose(p, layer, t):
    """Position, angle, bend and opacity of a layer's strokes at time t (0..1, repeating)."""
    age = (layer["birth"] + t) % 1
    m = layer["move"]
    k = np.minimum((age * 8).astype(int), 7)
    i = np.arange(len(m))
    f = age * 8 - k
    x, y = layer["track"][k, :, i].T * (1 - f) + layer["track"][k + 1, :, i].T * f
    dx, dy = at(p["fx"], x, y), at(p["fy"], x, y)
    # Bend: how much the flow turns between the two ends of the stroke
    r = layer["length"] * .35
    ax, ay = at(p["fx"], x + dx * r, y + dy * r), at(p["fy"], x + dx * r, y + dy * r)
    bx, by = at(p["fx"], x - dx * r, y - dy * r), at(p["fy"], x - dx * r, y - dy * r)
    turn = np.arcsin(np.clip(bx * ay - by * ax, -1, 1))
    bend = np.clip(turn / (2 * r), -1.6 / layer["length"], 1.6 / layer["length"])
    wave = 2 * np.pi * (t + x / N * 1.3 + y / N * .9)
    x, y = x + SWAY * m * np.sin(wave), y + SWAY * m * np.cos(wave)
    fade = np.clip(np.minimum(age, 1 - age) / .22, 0, 1)
    return x, y, dx, dy, bend, 1 - m.clip(0, 1) * (1 - fade)


def paint(p, t):
    canvas = np.full((N, N, 3), (.16, .12, .11), "f4")
    weave = np.sin(np.arange(N) * 1.25)
    height = (.10 * weave[:, None] * weave + .08 * p["weave"]).astype("f4")
    grid = np.arange(N, dtype="f4")
    for layer in p["layers"]:
        strokes = zip(*(a.tolist() for a in pose(p, layer, t)), layer["length"].tolist(),
                      layer["width"].tolist(), layer["colour"], layer["brush"].tolist(), layer["thick"].tolist())
        for x, y, c, s, bend, alpha, ln, wd, colour, b, thick in strokes:
            if alpha < .03:
                continue
            hl, hw = ln / 2, wd / 2
            sag = hw + abs(bend) * hl * hl / 2 + 1
            rx, ry = abs(c) * hl + abs(s) * sag, abs(s) * hl + abs(c) * sag
            x0, x1 = max(int(x - rx), 0), min(int(x + rx) + 2, N)
            y0, y1 = max(int(y - ry), 0), min(int(y + ry) + 2, N)
            if x0 >= x1 or y0 >= y1:
                continue
            gx, gy = grid[x0:x1] - x, grid[y0:y1, None] - y
            u = gx * c + gy * s
            v = gy * c - gx * s - bend * .5 * u * u
            tex_a, tex_h = p["brushes"][b]
            iu = np.clip((u / ln + .5) * 160, 0, 159).astype(np.intp)
            iv = np.clip((v / wd + .5) * 40, 0, 39).astype(np.intp)
            a, ridge = tex_a[iv, iu] * alpha, tex_h[iv, iu]
            spot, h = canvas[y0:y1, x0:x1], height[y0:y1, x0:x1]
            spot += a[..., None] * (colour * (.86 + .22 * ridge)[..., None] - spot)
            h += a * (ridge * thick + .25 * h - h)
    return light(canvas, height)


def light(canvas, height):
    """Raking light from the top left over the ridges of the paint, plus varnish shine."""
    gy, gx = np.gradient(blur(height, .8))
    nz = 1 / np.sqrt(1 + (1.5 * gx) ** 2 + (1.5 * gy) ** 2)
    slope = (gx * .55 + gy * .70) * 1.5 * nz
    shade = np.clip(1 + .95 * slope + .5 * (nz - 1), .45, 1.6)
    shine = np.clip(slope - .20, 0, 1) ** 1.5 * .55
    out = canvas * shade[..., None] + shine[..., None] * [1, .96, .88]
    d = np.hypot(*(np.mgrid[0:N, 0:N] / N - .5))
    out *= (1 - .55 * np.clip(d - .38, 0, 1) ** 1.3 * 2)[..., None]
    img = Image.fromarray((out.clip(0, 1) * 255).astype("u1"))
    return img.resize((OUT, OUT), Image.LANCZOS)


def _start(p):
    global PLAN
    PLAN = p


def _frame(job):
    i, folder = job
    paint(PLAN, i / FRAMES).save(f"{folder}/{i:03}.png")


def main(source, target):
    p = plan(source)
    for layer in p["layers"]:  # the loop has to close: the end must be the start again
        assert np.allclose(pose(p, layer, 0), pose(p, layer, 1), atol=1e-6)
    print(sum(len(layer["move"]) for layer in p["layers"]), "strokes")
    if Path(target).suffix != ".gif":
        return paint(p, 0).save(target)
    with tempfile.TemporaryDirectory() as tmp:
        with Pool(initializer=_start, initargs=(p,)) as pool:
            for n, _ in enumerate(pool.imap_unordered(_frame, [(i, tmp) for i in range(FRAMES)]), 1):
                print(f"\rframe {n}/{FRAMES}", end="", flush=True)
        print()
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-framerate", str(FPS), "-i", f"{tmp}/%03d.png", "-vf",
                        "split[a][b];[a]palettegen=stats_mode=full[p];[b][p]paletteuse=dither=bayer:bayer_scale=4",
                        "-loop", "0", target], check=True)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(*sys.argv[1:])
