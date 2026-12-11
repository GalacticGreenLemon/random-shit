#!/usr/bin/env python3
"""Renders rough isometric previews of the pack's block models.

Faces are flat-shaded with each texture's average colour, so this is for
checking shapes and proportions, not looks. Vanilla textures are read from a
Minecraft client jar:

    python3 tools/preview_models.py path/to/client.jar out.png [model ...]
"""
import io
import json
import math
import sys
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src" / "main" / "resources" / "pack" / "assets"

FACE_NORMALS = {
    "north": (0, 0, -1), "south": (0, 0, 1), "east": (1, 0, 0),
    "west": (-1, 0, 0), "up": (0, 1, 0), "down": (0, -1, 0),
}


def box_face(face, f, t):
    x1, y1, z1 = f
    x2, y2, z2 = t
    return {
        "north": [(x2, y2, z1), (x1, y2, z1), (x1, y1, z1), (x2, y1, z1)],
        "south": [(x1, y2, z2), (x2, y2, z2), (x2, y1, z2), (x1, y1, z2)],
        "east": [(x2, y2, z2), (x2, y2, z1), (x2, y1, z1), (x2, y1, z2)],
        "west": [(x1, y2, z1), (x1, y2, z2), (x1, y1, z2), (x1, y1, z1)],
        "up": [(x1, y2, z1), (x2, y2, z1), (x2, y2, z2), (x1, y2, z2)],
        "down": [(x1, y1, z2), (x2, y1, z2), (x2, y1, z1), (x1, y1, z1)],
    }[face]


def rotate(p, rot):
    if not rot:
        return p
    ox, oy, oz = rot["origin"]
    a = math.radians(rot["angle"])
    x, y, z = p[0] - ox, p[1] - oy, p[2] - oz
    c, s = math.cos(a), math.sin(a)
    if rot["axis"] == "x":
        y, z = y * c - z * s, y * s + z * c
    elif rot["axis"] == "y":
        x, z = x * c + z * s, -x * s + z * c
    else:
        x, y = x * c - y * s, x * s + y * c
    return (x + ox, y + oy, z + oz)


class Textures:
    def __init__(self, jar):
        self.jar = zipfile.ZipFile(jar)
        self.cache = {}

    def colour(self, ref):
        if ref in self.cache:
            return self.cache[ref]
        ns, path = ref.split(":", 1) if ":" in ref else ("minecraft", ref)
        rel = f"{ns}/textures/{path}.png"
        local = ASSETS / rel
        try:
            img = Image.open(local) if local.exists() else Image.open(io.BytesIO(self.jar.read("assets/" + rel)))
            img = img.convert("RGBA").crop((0, 0, img.width, img.width))
            px = [p for p in img.get_flattened_data() if p[3] > 128]
            col = tuple(sum(p[i] for p in px) // max(1, len(px)) for i in range(3))
        except KeyError:
            col = (255, 0, 255)
        self.cache[ref] = col
        return col


def load_model(name):
    data = json.loads((ASSETS / "kinetic" / "models" / "block" / f"{name}.json").read_text())
    return data


def render(model, tex, size=220):
    textures = model["textures"]
    polys = []
    for el in model["elements"]:
        for face, fd in el["faces"].items():
            ref = fd["texture"].lstrip("#")
            while ref in textures and not ":" in ref and ref != textures[ref]:
                ref = textures[ref].lstrip("#")
            pts = [rotate(p, el.get("rotation")) for p in box_face(face, el["from"], el["to"])]
            n = FACE_NORMALS[face]
            n = rotate((n[0] + 8, n[1] + 8, n[2] + 8), el.get("rotation"))
            n = (n[0] - 8, n[1] - 8, n[2] - 8)
            polys.append((pts, n, tex.colour(ref)))
    # isometric camera looking from (+x, +y, +z) towards the origin
    yaw, pitch = math.radians(45), math.radians(-30)

    def project(p):
        x, y, z = p[0] - 8, p[1] - 8, p[2] - 8
        x, z = x * math.cos(yaw) - z * math.sin(yaw), x * math.sin(yaw) + z * math.cos(yaw)
        y, z = y * math.cos(pitch) - z * math.sin(pitch), y * math.sin(pitch) + z * math.cos(pitch)
        return x, y, z

    view = project((8 + 1, 8 + 1, 8 + 1))
    out = []
    for pts, n, col in polys:
        pn = project((n[0] + 8, n[1] + 8, n[2] + 8))
        if pn[2] > 0:  # facing away
            continue
        shade = 0.55 + 0.45 * max(0, (n[1] * 0.8 + n[0] * 0.3 + n[2] * 0.5) / 1.0)
        proj = [project(p) for p in pts]
        depth = sum(p[2] for p in proj) / 4
        out.append((depth, proj, tuple(int(c * min(1, shade)) for c in col)))
    out.sort(key=lambda o: -o[0])
    img = Image.new("RGB", (size, size), (34, 36, 42))
    d = ImageDraw.Draw(img)
    scale = size / 34
    for _, proj, col in out:
        d.polygon([(size / 2 + p[0] * scale, size / 2 - p[1] * scale) for p in proj], fill=col, outline=(20, 20, 20))
    return img


def main():
    jar, out = sys.argv[1], sys.argv[2]
    names = sys.argv[3:] or sorted(p.stem for p in (ASSETS / "kinetic" / "models" / "block").glob("*.json"))
    tex = Textures(jar)
    cols = 6
    tile = 220
    rows = (len(names) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * tile, rows * (tile + 18)), (24, 25, 30))
    d = ImageDraw.Draw(sheet)
    for i, name in enumerate(names):
        img = render(load_model(name), tex, tile)
        x, y = (i % cols) * tile, (i // cols) * (tile + 18)
        sheet.paste(img, (x, y))
        d.text((x + 6, y + tile + 2), name, fill=(220, 220, 220))
    sheet.save(out)
    print(f"Wrote {out} ({len(names)} models)")


if __name__ == "__main__":
    main()
