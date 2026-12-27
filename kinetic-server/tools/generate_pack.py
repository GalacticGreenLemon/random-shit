#!/usr/bin/env python3
"""Generates the Kinetic resource pack (models, item definitions, textures).

The output goes to src/main/resources/pack/, which the plugin zips up and
serves to players on join. Re-run this after changing any model or texture:

    python3 tools/generate_pack.py

Most models reuse vanilla textures (the client already has them), so only a
handful of custom textures are drawn here, procedurally, with Pillow.
"""
import json
import math
import random
import shutil
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
PACK = ROOT / "src" / "main" / "resources" / "pack"
NS = "kinetic"

# Resource pack format for Minecraft 26.4 (resource_major 104).
PACK_FORMAT = 104

# ---------------------------------------------------------------------------
# Texture shortcuts (vanilla textures the client already ships with)
# ---------------------------------------------------------------------------
IRON = "minecraft:block/iron_block"
SPRUCE = "minecraft:block/spruce_planks"
SPRUCE_LOG = "minecraft:block/stripped_spruce_log"
SPRUCE_LOG_TOP = "minecraft:block/stripped_spruce_log_top"
OAK_LOG = "minecraft:block/stripped_oak_log"
ANDESITE = "minecraft:block/polished_andesite"
SMOOTH_STONE = "minecraft:block/smooth_stone"
COPPER = "minecraft:block/copper_block"
WOOL = "minecraft:block/white_wool"
IRON_BARS = "minecraft:block/iron_bars"
CASING = f"{NS}:block/casing"
AXLE = f"{NS}:block/axle"
GEARBOX = f"{NS}:block/gearbox"
BELT = f"{NS}:block/belt"
BELT_REV = f"{NS}:block/belt_reverse"
BELT_IDLE = f"{NS}:block/belt_idle"
MOTOR = f"{NS}:block/motor"

FACES = ("north", "south", "east", "west", "up", "down")


def face_uv(face, frm, to):
    """UVs that follow the element's size, clamped into one texture tile."""
    x1, y1, z1 = frm
    x2, y2, z2 = to
    if face in ("north", "south"):
        w, h = x2 - x1, y2 - y1
    elif face in ("east", "west"):
        w, h = z2 - z1, y2 - y1
    else:
        w, h = x2 - x1, z2 - z1
    w = max(0.5, min(16.0, abs(w)))
    h = max(0.5, min(16.0, abs(h)))
    u0 = round((16 - w) / 2, 3)
    v0 = round((16 - h) / 2, 3)
    return [u0, v0, round(u0 + w, 3), round(v0 + h, 3)]


def pos_uv(face, frm, to):
    """UVs taken from where the face sits in the block, so neighbouring
    elements continue one texture instead of each showing its middle."""
    x1, y1, z1 = frm
    x2, y2, z2 = to
    if face in ("north", "south"):
        u0, u1, v0, v1 = x1, x2, 16 - y2, 16 - y1
    elif face in ("east", "west"):
        u0, u1, v0, v1 = z1, z2, 16 - y2, 16 - y1
    else:
        u0, u1, v0, v1 = x1, x2, z1, z2
    c = lambda v: round(max(0.0, min(16.0, v)), 3)
    return [c(u0), c(v0), c(u1), c(v1)]


def el(frm, to, tex, rot=None, faces=None, uv_full=False, tint=False, uv_pos=False):
    """Builds a model element.

    tex: texture variable name for every face, or a dict mapping face names
    (or "*" for the rest) to texture variable names.
    """
    if isinstance(tex, str):
        tex = {"*": tex}
    out = {"from": list(frm), "to": list(to), "faces": {}}
    for f in faces or FACES:
        t = tex.get(f, tex.get("*"))
        if t is None:
            continue
        uv = [0, 0, 16, 16] if uv_full else pos_uv(f, frm, to) if uv_pos else face_uv(f, frm, to)
        out["faces"][f] = {"uv": uv, "texture": "#" + t}
        if tint:
            out["faces"][f]["tintindex"] = 0
    if rot:
        axis, angle = rot
        out["rotation"] = {"origin": [8, 8, 8], "axis": axis, "angle": angle, "rescale": False}
    return out


BIG_DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.32, 0.32, 0.32]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.15, 0.15, 0.15]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.3, 0.3, 0.3]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 2.5, 0], "scale": [0.2, 0.2, 0.2]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, 0, 0], "scale": [0.22, 0.22, 0.22]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, 0, 0], "scale": [0.22, 0.22, 0.22]},
}


def model(textures, elements, big=False):
    m = {"parent": "minecraft:block/block", "textures": textures, "elements": elements}
    if big:
        m["display"] = BIG_DISPLAY
    return m


# ---------------------------------------------------------------------------
# Model geometry. Rotating parts are modelled around the Y axis (or facing
# up); the plugin rotates the display entity into place.
# ---------------------------------------------------------------------------

def axle(tex="axle", lo=0, hi=16, r=2):
    return el((8 - r, lo, 8 - r), (8 + r, hi, 8 + r), tex)


# Disc faces: one square face per side, its texture transparent outside a
# regular polygon (drawn when the pack is written).
CAPS = {}


def cap(name, sides, size, paint):
    """Registers a disc-face texture. paint(r, x, y) colours a pixel at radius
    r (1 = the polygon's edge); pixels outside the polygon are transparent."""
    CAPS[name] = (sides, size, paint)
    return f"{NS}:block/{name}"


def disc(radius, y0, y1, side, face, sides=8):
    """A disc around Y: the rim is the end faces of crossed boxes (sized so
    they meet exactly, as a regular polygon) and each flat side is a single
    face. Nothing overlaps, so nothing flickers."""
    steps = (0, 45) if sides == 8 else (0, 22.5, 45, -22.5)
    w = radius * math.tan(math.pi / sides)
    out = []
    for angle in steps:
        r = ("y", angle) if angle else None
        out.append(el((8 - radius, y0, 8 - w), (8 + radius, y1, 8 + w), side, rot=r, faces=("east", "west")))
        out.append(el((8 - w, y0, 8 - radius), (8 + w, y1, 8 + radius), side, rot=r, faces=("north", "south")))
    out.append(el((8 - radius, y1, 8 - radius), (8 + radius, y1, 8 + radius), face, faces=("up",), uv_full=True))
    out.append(el((8 - radius, y0, 8 - radius), (8 + radius, y0, 8 + radius), face, faces=("down",), uv_full=True))
    return out


def wood_face(seed, light=(124, 96, 62), dark=(102, 78, 49), edge=(84, 62, 38), rings=6):
    rng = random.Random(seed)

    def paint(r, x, y):
        if r > 0.88:
            return jitter(rng, edge, 4)
        return jitter(rng, light if int(r * rings) % 2 == 0 else dark, 4)
    return paint


def metal_face(seed, light=(196, 196, 200), edge=(128, 128, 134)):
    rng = random.Random(seed)
    return lambda r, x, y: jitter(rng, edge if r > 0.8 else light, 5)


def shaft_model():
    return model({"axle": AXLE, "particle": IRON}, [axle()])


def cogwheel_model():
    els = [axle()]
    els += disc(6, 6, 10, "disc", "face")
    for angle in (0, 45):
        r = ("y", angle) if angle else None
        els.append(el((0, 6.5, 7), (16, 9.5, 9), "teeth", rot=r))
        els.append(el((7, 6.5, 0), (9, 9.5, 16), "teeth", rot=r))
    return model({"axle": AXLE, "disc": SPRUCE_LOG, "teeth": SPRUCE, "particle": SPRUCE,
                  "face": cap("cog_face", 8, 16, wood_face(51, rings=5))}, els)


def large_cogwheel_model():
    els = [axle()]
    els += disc(12.5, 6, 10, "disc", "face", sides=16)
    els += disc(4, 5, 11, "hub", "hub_face")
    # 16 teeth from 8 bars through the centre.
    for angle in (0, 22.5, 45, -45, -22.5):
        r = ("y", angle) if angle else None
        els.append(el((-8, 6.5, 7), (24, 9.5, 9), "teeth", rot=r))
    for angle in (0, 22.5, -22.5):
        r = ("y", angle) if angle else None
        els.append(el((7, 6.5, -8), (9, 9.5, 24), "teeth", rot=r))
    return model({"axle": AXLE, "disc": SPRUCE_LOG, "hub": SPRUCE, "teeth": SPRUCE, "particle": SPRUCE,
                  "face": cap("large_cog_face", 16, 32, wood_face(52, rings=9)),
                  "hub_face": cap("cog_hub", 8, 16, wood_face(53, (150, 116, 74), (132, 100, 64), (104, 78, 48), 3))},
                 els, big=True)


ROTATIONS = (-45, -22.5, 0, 22.5)


def around(make):
    """Sixteen copies of a box around the Y axis, one every 22.5 degrees.

    make(base) builds the box at base angle 0, 90, 180 or 270 (pointing +X,
    +Z, -X, -Z); each is then turned by the four allowed element angles."""
    out = []
    for base in range(4):
        for angle in ROTATIONS:
            e = make(base)
            if angle:
                e["rotation"] = {"origin": [8, 8, 8], "axis": "y", "angle": angle, "rescale": False}
            out.append(e)
    return out


def _at(base, r0, r1, w0, w1, y0, y1, tex):
    """A box from radius r0 to r1 and width w0..w1 (around the centre line) at a base angle."""
    if base == 0:
        return el((8 + r0, y0, 8 + w0), (8 + r1, y1, 8 + w1), tex)
    if base == 1:
        return el((8 + w0, y0, 8 + r0), (8 + w1, y1, 8 + r1), tex)
    if base == 2:
        return el((8 - r1, y0, 8 + w0), (8 - r0, y1, 8 + w1), tex)
    return el((8 + w0, y0, 8 - r1), (8 + w1, y1, 8 - r0), tex)


def crushing_wheel_model():
    # Nearly a block in radius: two wheels two blocks apart almost touch in the gap.
    els = [axle(lo=-0.5, hi=16.5)]
    els += disc(14.5, 1, 15, "rim", "face", sides=16)
    els += disc(4.5, 0.4, 15.6, "hub", "hub_face")
    return model({"rim": f"{NS}:block/crushing_rim", "face": cap("crushing_face", 16, 32, crushing_face()),
                  "hub": IRON, "hub_face": cap("crushing_hub", 8, 16, metal_face(54)), "axle": AXLE,
                  "particle": ANDESITE}, els, big=True)


def large_water_wheel_model():
    # Three blocks across. Sixteen paddles between two rims, spokes on both sides.
    els = [axle(lo=-0.5, hi=16.5, r=2.5)]
    els += disc(5, 0.5, 15.5, "hub", "hub_face")
    # Paddles stop just inside the rims' outer face; neighbouring rim pieces
    # alternate a hair in thickness where their ends overlap.
    els += around(lambda b: _at(b, 13.5, 23.3, -0.75, 0.75, 1.5, 14.5, "paddle"))
    for y0, y1 in ((0.5, 2.5), (13.5, 15.5)):
        rim = around(lambda b, y0=y0, y1=y1: _at(b, 21.5, 23.5, -4.5, 4.5, y0, y1, "rim"))
        for k, e in enumerate(rim):
            if k % 2:
                e["from"][1] -= 0.03
                e["to"][1] += 0.03
                e["from"][0 if e["to"][0] - e["from"][0] < 3 else 2] -= 0.03
                e["to"][0 if e["to"][0] - e["from"][0] < 3 else 2] += 0.03
        els += rim
        for angle in (0, 45):
            r = ("y", angle) if angle else None
            els.append(el((-13, y0 + 0.25, 7), (29, y1 - 0.25, 9), "spoke", rot=r))
            els.append(el((7, y0 + 0.25, -13), (9, y1 - 0.25, 29), "spoke", rot=r))
    return model({"axle": AXLE, "hub": SPRUCE_LOG, "paddle": SPRUCE, "rim": SPRUCE_LOG,
                  "hub_face": cap("water_wheel_hub", 8, 16, wood_face(55, rings=3)),
                  "spoke": "minecraft:block/stripped_dark_oak_log", "particle": SPRUCE}, els, big=True)


def cart_assembler_model(band):
    """A casing with an iron deck for the rail to sit on and a lamp band."""
    return model({"side": CASING, "top": f"{NS}:block/cart_assembler_top", "band": band, "trim": IRON,
                  "particle": IRON}, [
        el((0, 0, 0), (16, 15, 16), {"*": "side", "up": "top", "down": "side"}),
        el((0, 15, 0), (16, 16, 16), {"*": "trim", "up": "top"}),
        el((-0.01, 5, -0.01), (16.01, 8, 16.01), "band", faces=("north", "south", "east", "west")),
    ])


def gearbox_model():
    return model({"all": GEARBOX, "particle": GEARBOX}, [el((0, 0, 0), (16, 16, 16), "all", uv_full=True)])


def chassis_model(mask):
    plain, sticky = f"{NS}:block/chassis", f"{NS}:block/chassis_sticky"
    sides = {f: "sticky" if mask & (1 << i) else "plain" for i, f in enumerate(FACES)}
    return model({"plain": plain, "sticky": sticky, "particle": plain},
                 [el((0, 0, 0), (16, 16, 16), sides, uv_full=True)])


def casing_model():
    return model({"all": CASING, "particle": CASING}, [el((0, 0, 0), (16, 16, 16), "all", uv_full=True)])


def crank_base():
    return [el((3, 0, 3), (13, 2, 13), "base"), el((6.5, 2, 6.5), (9.5, 4, 9.5), "axle")]


def crank_handle():
    return [
        el((6, 3, 6), (10, 7, 10), "axle"),
        el((6.5, 5, 7), (15, 6.75, 9), "arm"),
        el((12.5, 7, 7), (14.5, 14, 9), "grip"),
    ]


CRANK_TEX = {"base": ANDESITE, "axle": AXLE, "arm": SPRUCE, "grip": OAK_LOG, "particle": SPRUCE}


def water_wheel_model():
    els = [axle()]
    for angle in (0, 45):
        r = ("y", angle) if angle else None
        els.append(el((0, 1, 7.25), (16, 15, 8.75), "paddle", rot=r))
        els.append(el((7.25, 1, 0), (8.75, 15, 16), "paddle", rot=r))
    els += disc(5.5, 0.5, 1.5, "rim", "face")
    els += disc(5.5, 14.5, 15.5, "rim", "face")
    return model({"axle": AXLE, "paddle": SPRUCE, "rim": SPRUCE_LOG, "particle": SPRUCE,
                  "face": cap("water_wheel_face", 8, 16, wood_face(56, rings=4))}, els)


def bearing_base(trim=False):
    # Facing up. The top 4 px are the plate, a separate part that turns.
    els = [el((0, 0, 0), (16, 12, 16), {"*": "casing", "up": "inner"})]
    if trim:
        els.append(el((-0.01, 1, -0.01), (16.01, 3, 16.01), "trim", faces=("north", "south", "east", "west")))
    return els


def bearing_plate():
    return [
        el((1, 12, 1), (15, 16, 15), {"*": "plate_side", "up": "plate"}),
        el((6, 11, 6), (10, 12, 10), "axle"),
    ]


WINDMILL_TEX = {"casing": CASING, "inner": SPRUCE_LOG_TOP, "plate_side": SPRUCE_LOG,
                "plate": f"{NS}:block/windmill_plate", "axle": AXLE, "particle": SPRUCE}
MECH_BEARING_TEX = {"casing": CASING, "inner": SMOOTH_STONE, "trim": ANDESITE, "plate_side": AXLE,
                    "plate": f"{NS}:block/bearing_plate", "axle": AXLE, "particle": ANDESITE}


def shaft_half(lo, hi):
    return model({"axle": AXLE, "particle": IRON}, [axle(lo=lo, hi=hi)])


def switch_body(face_tex, band_tex):
    """Clutch / gearshift: a casing around the shaft (along Y) with a lamp band."""
    return model({"side": face_tex, "end": CASING, "band": band_tex, "particle": CASING}, [
        el((1, 2, 1), (15, 14, 15), {"*": "side", "up": "end", "down": "end"}),
        el((0.5, 7, 0.5), (15.5, 9, 15.5), "band", faces=("north", "south", "east", "west")),
    ])


def gauge_body(dial):
    # Shaft along X; dials on the north and south faces.
    return model({"dial": dial, "side": CASING, "particle": CASING}, [
        el((1, 1, 1), (15, 15, 15), {"*": "side", "north": "dial", "south": "dial"}),
    ])


def gauge_needle():
    # On the north face, pointing up from the centre; turned around Z by the plugin.
    return model({"needle": "minecraft:block/red_concrete", "hub": "minecraft:block/black_concrete",
                  "particle": "minecraft:block/red_concrete"}, [
        el((7.5, 8, 0.45), (8.5, 13.5, 0.75), "needle"),
        el((7, 7, 0.3), (9, 9, 0.9), "hub"),
    ])


def saw_body():
    return [el((0, 0, 0), (16, 10, 16), {"*": "casing", "up": "slot"}),
            el((-0.01, 7, -0.01), (16.01, 9, 16.01), "trim", faces=("north", "south", "east", "west"))]


def saw_blade():
    # A flat toothed disc in the YZ plane (its texture is cut out round),
    # turning around X, half hidden in the body.
    return [el((7.5, 1, 1), (8.5, 15, 15), "blade", faces=("east", "west"), uv_full=True),
            el((7, 6.5, 6.5), (9, 9.5, 9.5), "hub")]


SAW_TEX = {"casing": CASING, "slot": f"{NS}:block/saw_top", "trim": IRON, "blade": f"{NS}:block/saw_blade",
           "hub": ANDESITE, "particle": IRON}


def funnel_model(rim):
    # Mouth facing up; the base sits against the inventory. It fills the whole
    # block (the collision is a full block): a narrow neck widening in two
    # steps to a full-width rim.
    def ring(lo, hi, y0, y1, w, tex):
        return [el((lo, y0, lo), (hi, y1, lo + w), tex), el((lo, y0, hi - w), (hi, y1, hi), tex),
                el((lo, y0, lo + w), (lo + w, y1, hi - w), tex), el((hi - w, y0, lo + w), (hi, y1, hi - w), tex)]
    return model({"frame": ANDESITE, "rim": rim, "mouth": f"{NS}:block/funnel_mouth", "particle": ANDESITE}, [
        el((2, 0, 2), (14, 3, 14), "frame"),
        el((3, 3, 3), (13, 6, 13), {"*": "frame", "up": "mouth"}),
        *ring(1, 15, 6, 11, 2, "rim"),
        *ring(0, 16, 11, 16, 2, "rim"),
    ])


def sail_elements(upright=False):
    """A canvas panel in a spruce frame, with a batten across the middle and
    steel corner brackets. Facing up (thin along Y); upright for the item icon.
    Only the canvas takes the dye tint."""
    def box(frm, to, tex, tint=False):
        if upright:  # lie the panel in the XY plane instead
            frm, to = (frm[0], frm[2], frm[1]), (to[0], to[2], to[1])
        return el(frm, to, tex, tint=tint)
    els = [
        box((2, 7.5, 2), (14, 8.5, 14), "canvas", tint=True),
        box((0, 6.75, 0), (16, 9.25, 2), "frame"),
        box((0, 6.75, 14), (16, 9.25, 16), "frame"),
        box((0, 6.75, 2), (2, 9.25, 14), "frame"),
        box((14, 6.75, 2), (16, 9.25, 14), "frame"),
        box((2, 7.25, 7.25), (14, 8.75, 8.75), "batten"),
    ]
    for x in (0, 13):
        for z in (0, 13):
            els.append(box((x - 0.25, 6.5, z - 0.25), (x + 3.25, 9.5, z + 3.25), "bracket"))
    return els


SAIL_TEX = {"canvas": f"{NS}:block/sail_canvas", "frame": SPRUCE_LOG, "batten": OAK_LOG,
            "bracket": AXLE, "particle": WOOL}


def motor_body():
    return [el((2, 0, 2), (14, 12, 14), {"*": "body", "up": "top", "down": "top"}),
            el((1, 2, 1), (15, 4, 15), "trim"), el((1, 8, 1), (15, 10, 15), "trim")]


def motor_shaft():
    return [axle(lo=10, hi=16)]


MOTOR_TEX = {"body": MOTOR, "top": IRON, "trim": COPPER, "axle": AXLE, "particle": IRON}


def mill_base():
    return [el((0, 0, 0), (16, 6, 16), "casing")]


def mill_stone():
    return [el((1, 6, 1), (15, 14, 15), {"*": "stone_side", "up": "stone_top", "down": "stone_top"}),
            el((6, 14, 6), (10, 15, 10), "axle")]


MILL_TEX = {"casing": CASING, "stone_side": ANDESITE, "stone_top": SMOOTH_STONE, "axle": AXLE,
            "particle": ANDESITE}


def press_frame():
    # Modelled with the drive shaft along X.
    return [
        el((0, 6, 0), (16, 16, 16), {"*": "casing", "up": "top"}),
        el((-0.25, 6.5, 6), (16.25, 10, 10), "axle"),
    ]


def press_head():
    return [
        el((3, 0, 3), (13, 6, 13), {"*": "head", "down": "plate"}),
        el((7, 6, 7), (9, 15, 9), "rod"),
    ]


PRESS_TEX = {"casing": CASING, "top": SPRUCE_LOG_TOP, "axle": AXLE, "head": IRON,
             "plate": SMOOTH_STONE, "rod": AXLE, "particle": IRON}


def drill_body():
    return [el((0, 0, 0), (16, 9, 16), "casing"), el((2, 9, 2), (14, 10, 14), "trim")]


def drill_head():
    return [
        el((3, 10, 3), (13, 12, 13), "bit"),
        el((4.5, 12, 4.5), (11.5, 14, 11.5), "bit"),
        el((6, 14, 6), (10, 15.5, 10), "bit"),
        el((7.25, 15.5, 7.25), (8.75, 16, 8.75), "bit"),
        el((2.5, 10.1, 7.5), (13.5, 13, 8.5), "flute", rot=("y", 45)),
        el((7.5, 10.2, 2.5), (8.5, 12.9, 13.5), "flute", rot=("y", 45)),
    ]


DRILL_TEX = {"casing": CASING, "trim": COPPER, "bit": IRON, "flute": ANDESITE, "particle": IRON}


def fan_casing():
    return [
        el((0, 0, 0), (2, 16, 16), "casing"),
        el((14, 0, 0), (16, 16, 16), "casing"),
        el((2, 0, 0), (14, 16, 2), "casing"),
        el((2, 0, 14), (14, 16, 16), "casing"),
        el((2, 0, 2), (14, 2, 14), "casing"),
        el((2, 15, 2), (14, 15.5, 14), "grill", faces=("up", "down"), uv_full=True),
    ]


def fan_blades():
    return [
        el((6.5, 5, 6.5), (9.5, 10, 9.5), "hub"),
        el((1.5, 7.5, 6), (14.5, 8.5, 10), "blade", rot=("x", 22.5)),
        el((6, 7.5, 1.5), (10, 8.5, 14.5), "blade", rot=("z", 22.5)),
        el((6.5, 2, 6.5), (9.5, 5, 9.5), "axle"),
    ]


FAN_TEX = {"casing": CASING, "grill": IRON_BARS, "hub": IRON, "blade": COPPER, "axle": AXLE,
           "particle": CASING}


def conveyor_model(belt_tex):
    # Facing north (items move towards -Z). Half a block tall: the collision
    # block is a bottom slab, so things ride at y + 0.5. It covers its whole
    # footprint down to y=0, because the invisible slab hides the top of the
    # block below.
    return model(
        {"casing": CASING, "belt": belt_tex, "roller": AXLE, "frame": ANDESITE, "particle": CASING},
        [
            el((1.5, 0, 1.5), (14.5, 7, 14.5), "frame"),
            el((1.5, 7, 0), (14.5, 8, 16), {"up": "belt", "*": "roller"}),
            el((1.5, 0, 0), (14.5, 7, 1.5), "roller"),
            el((1.5, 0, 14.5), (14.5, 7, 16), "roller"),
            el((0, 0, 0), (1.5, 9, 16), "casing"),
            el((14.5, 0, 0), (16, 9, 16), "casing"),
        ],
    )


def belt_middle_model(belt_tex):
    # A stretch of a belt connected between shafts: continuous, with low side
    # rails and no end rollers. Its ends are left open (the next part of the
    # belt covers them), so it also works stretched and tipped for slopes.
    # Level, it covers its whole footprint down to y=0: the invisible slab
    # under it hides the top of the block below.
    sides = ("up", "down", "east", "west")
    return model(
        {"casing": CASING, "belt": belt_tex, "roller": AXLE, "frame": ANDESITE, "particle": CASING},
        [
            el((1.5, 0, 0), (14.5, 7, 16), "frame", faces=("down", "east", "west")),
            el((1.5, 7, 0), (14.5, 8, 16), {"up": "belt", "*": "roller"}, faces=("up", "east", "west")),
            el((0, 0, 0), (1.5, 7.5, 16), "casing", faces=sides),
            el((14.5, 0, 0), (16, 7.5, 16), "casing", faces=sides),
        ],
    )


def belt_pulley_model(belt_tex, front=0.0):
    # The end of a connected belt, where its shaft was: the belt wraps a
    # roller behind the shaft, and housings either side carry the shaft.
    # Facing north: the belt carries on towards -Z. On slopes the belt reaches
    # out to the block's corner (front < 0) once the model is tipped 45°.
    rails = ("up", "down", "east", "west")
    return model(
        {"casing": CASING, "belt": belt_tex, "roller": AXLE, "frame": ANDESITE, "particle": CASING},
        [
            el((1.5, 0, front), (14.5, 7, 13), "frame", faces=("down", "east", "west")),
            el((1.5, 7, front), (14.5, 8, 13), {"up": "belt", "*": "roller"}, faces=("up", "east", "west")),
            el((1.5, 0, 13), (14.5, 7.5, 16), "roller"),
            el((0, 0, front), (1.5, 7.5, 3), "casing", faces=rails),
            el((14.5, 0, front), (16, 7.5, 3), "casing", faces=rails),
            el((0, 0, 3), (1.5, 11, 13), "casing"),
            el((14.5, 0, 3), (16, 11, 13), "casing"),
            el((0, 0, 13), (1.5, 7.5, 16), "casing", faces=("up", "down", "east", "west", "south")),
            el((14.5, 0, 13), (16, 7.5, 16), "casing", faces=("up", "down", "east", "west", "south")),
        ],
    )


def belt_base_model():
    # A mounting plate under a sloped belt part standing on a block: covers
    # the top of that block, which the invisible slab hides.
    return model({"frame": ANDESITE, "casing": CASING, "particle": CASING},
                 [el((0, 0, 0), (16, 1.5, 16), {"up": "frame", "*": "casing"})])


def depot_model():
    return model(
        {"side": CASING, "top": f"{NS}:block/depot_top", "rim": ANDESITE, "particle": ANDESITE},
        [
            el((0, 0, 0), (16, 8, 16), {"*": "side", "up": "top"}),
            el((0, 8, 0), (16, 9, 1.5), "rim"),
            el((0, 8, 14.5), (16, 9, 16), "rim"),
            el((0, 8, 1.5), (1.5, 9, 14.5), "rim"),
            el((14.5, 8, 1.5), (16, 9, 14.5), "rim"),
        ],
    )


def basin_model():
    # Half a block of solid base (the collision is a bottom slab, so things
    # thrown in land on its floor) with walls rising around it. The walls meet
    # without overlapping, so no two faces share a plane.
    wall = {"*": "side", "up": "rim"}
    return model(
        {"side": CASING, "floor": SMOOTH_STONE, "inner": ANDESITE, "rim": IRON, "particle": ANDESITE},
        [
            el((0, 0, 0), (16, 8, 16), {"*": "side", "up": "floor"}, uv_pos=True),
            el((0, 8, 0), (16, 12, 2), {**wall, "south": "inner"}, uv_pos=True),
            el((0, 8, 14), (16, 12, 16), {**wall, "north": "inner"}, uv_pos=True),
            el((0, 8, 2), (2, 12, 14), {**wall, "east": "inner"}, uv_pos=True),
            el((14, 8, 2), (16, 12, 14), {**wall, "west": "inner"}, uv_pos=True),
        ],
    )


def mixer_body():
    return [
        el((0, 7, 0), (16, 8.5, 16), "trim"),
        el((1, 8.5, 1), (15, 15, 15), "casing"),
        el((0, 15, 0), (16, 16, 16), {"*": "casing", "up": "top"}),
    ]


def mixer_head():
    # A whisk: two crossed loops under a collar, on a rod long enough to stay
    # inside the housing when the head drops into the basin. Bars only touch
    # end to end, so no faces overlap.
    return [
        # loop across X
        el((2.5, 0, 7.5), (3.5, 6, 8.5), "whisk"),
        el((12.5, 0, 7.5), (13.5, 6, 8.5), "whisk"),
        el((3.5, 0, 7.5), (12.5, 1, 8.5), "whisk"),
        el((3.5, 5, 7.5), (12.5, 6, 8.5), "whisk"),
        # loop across Z, its bottom bar a step higher so the two never share a face
        el((7.5, 1, 2.5), (8.5, 5, 3.5), "whisk"),
        el((7.5, 1, 12.5), (8.5, 5, 13.5), "whisk"),
        el((7.5, 1, 3.5), (8.5, 2, 12.5), "whisk"),
        el((7.5, 4, 3.5), (8.5, 5, 12.5), "whisk"),
        el((6, 6, 6), (10, 7.5, 10), "collar"),
        el((7, 7.5, 7), (9, 15.5, 9), "rod"),
        el((7, 2, 7), (9, 4, 9), "rod"),
    ]


def deployer_body():
    # Facing up: the arm comes out of the top. A coloured band shows the mode.
    return [
        el((0, 0, 0), (16, 10, 16), {"*": "casing", "down": "back"}),
        el((0, 10, 0), (16, 11, 16), "band"),
        el((0, 11, 0), (16, 12, 16), {"*": "plate", "up": "front"}),
    ]


def deployer_arm():
    # The rod runs deep into the body so it never leaves a gap when the arm reaches out.
    return [
        el((7, 0.5, 7), (9, 14, 9), "rod"),
        el((4.5, 14, 4.5), (11.5, 15, 11.5), "palm"),
        el((4.5, 15, 7), (5.5, 16.5, 9), "finger"),
        el((10.5, 15, 7), (11.5, 16.5, 9), "finger"),
    ]


DEPLOYER_TEX = {"casing": CASING, "back": SPRUCE_LOG_TOP, "band": COPPER, "plate": ANDESITE,
                "front": SMOOTH_STONE, "rod": AXLE, "palm": COPPER, "finger": IRON, "particle": CASING}


def harvester_model():
    # Facing up: a row of blades standing on a base, tied by a crossbar.
    out = [el((1, 0, 1), (15, 3, 15), "casing")]
    for x in (1.5, 4.5, 7.5, 10.5, 13.5):
        out.append(el((x, 3, 6), (x + 1, 12, 10), {"*": "blade", "up": "edge"}))
    out.append(el((1, 7, 7), (15, 8, 9), "bar"))
    return model({"casing": CASING, "blade": IRON, "edge": SMOOTH_STONE, "bar": ANDESITE, "particle": IRON}, out)


# Linear movers. Like the bearings, modelled facing up: the head plate is the
# top 4 px of the block and slides out along the facing; the pole (or rope)
# is one block long and is stretched by the plugin to fill the gap.

def piston_base():
    return [
        el((0, 0, 0), (16, 12, 16), {"*": "casing", "up": "inner"}),
        el((-0.01, 1, -0.01), (16.01, 3, 16.01), "trim", faces=("north", "south", "east", "west")),
        # Where shafts go in: any side.
        el((6, 5, -0.02), (10, 9, 16.02), "axle", faces=("north", "south")),
        el((-0.02, 5, 6), (16.02, 9, 10), "axle", faces=("east", "west")),
    ]


def piston_head():
    return [
        el((0, 12, 0), (16, 16, 16), {"*": "head_side", "up": "head", "down": "head_back"}),
    ]


def piston_pole():
    return [el((6, 0, 6), (10, 16, 10), {"*": "pole", "up": "pole_end", "down": "pole_end"})]


PISTON_TEX = {"casing": CASING, "inner": f"{NS}:block/piston_inner", "trim": ANDESITE, "axle": AXLE,
              "head_side": IRON, "head": SPRUCE, "head_back": ANDESITE,
              "pole": SPRUCE_LOG, "pole_end": SPRUCE_LOG_TOP, "particle": ANDESITE}


def extension_pole_model():
    return model({"pole": SPRUCE_LOG, "end": SPRUCE_LOG_TOP, "band": IRON, "particle": SPRUCE_LOG}, [
        el((5, 0, 5), (11, 16, 11), {"*": "pole", "up": "end", "down": "end"}),
        el((4.5, 1, 4.5), (11.5, 3, 11.5), "band"),
        el((4.5, 13, 4.5), (11.5, 15, 11.5), "band"),
    ])


def pulley_base():
    # Upright, drum along X; the magnet hangs in the bottom 4 px.
    return [
        el((0, 4, 0), (16, 16, 16), {"*": "casing", "down": "slot"}),
        el((-0.01, 7, 5), (16.01, 13, 11), "axle", faces=("east", "west")),
        el((2.5, 6, -0.02), (13.5, 14, 16.02), "coil", faces=("north", "south")),
    ]


def pulley_magnet():
    # Facing up (the plugin turns it to face down): its top is the face the build hangs from.
    return [
        el((1, 12, 1), (15, 16, 15), {"*": "magnet_side", "up": "magnet", "down": "magnet_back"}),
        el((6.5, 11, 6.5), (9.5, 12, 9.5), "magnet_side"),
    ]


def pulley_rope():
    return [el((7, 0, 7), (9, 16, 9), "rope")]


PULLEY_TEX = {"casing": CASING, "slot": f"{NS}:block/pulley_slot", "axle": AXLE, "coil": f"{NS}:block/rope_coil",
              "magnet_side": IRON, "magnet": SMOOTH_STONE, "magnet_back": ANDESITE,
              "rope": f"{NS}:block/rope", "particle": SPRUCE}


def gantry_shaft_model():
    # Along Y: a square bar with a rack cut into every side.
    return model({"rack": f"{NS}:block/gantry_rack", "end": ANDESITE, "particle": ANDESITE}, [
        el((4, 0, 4), (12, 16, 12), {"*": "rack", "up": "end", "down": "end"}),
    ])


def gantry_carriage_model():
    # Facing up, away from the shaft below it: a pinion bites into the rack.
    return model({"casing": CASING, "top": SPRUCE, "trim": ANDESITE, "pinion": SPRUCE_LOG_TOP,
                  "pinion_side": SPRUCE_LOG, "particle": CASING}, [
        el((1, 3, 1), (15, 12, 15), "casing"),
        el((0, 12, 0), (16, 16, 16), {"*": "trim", "up": "top"}),
        # Reaches 4 pixels into the shaft's block so it meets the bar
        el((4, -4, 4), (12, 3, 12), {"*": "pinion_side", "down": "pinion", "up": "pinion"}),
    ])


# Mechanical Arm. The plugin poses each part itself; every moving part is
# modelled with its joint at the middle of the model (8, 8, 8), pointing up.
ARM_TEX = {"casing": CASING, "stone": ANDESITE, "trim": COPPER, "axle": AXLE, "claw": IRON,
           "top": SMOOTH_STONE, "particle": ANDESITE}


def arm_base():
    return [
        el((1, 0, 1), (15, 3, 15), {"*": "stone", "up": "top", "down": "stone"}),
        el((3, 3, 3), (13, 4, 13), "trim"),
    ]


def arm_swivel():
    # The turntable, and the two cheeks holding the shoulder pin (at y = 11).
    return [
        el((4, 4, 4), (12, 7, 12), {"*": "stone", "up": "casing"}),
        el((4.5, 7, 6), (6, 13, 10), "trim"),
        el((10, 7, 6), (11.5, 13, 10), "trim"),
        el((4, 10, 7), (12, 12, 9), "axle"),
    ]


def arm_lower():
    return [
        el((6.25, 6.5, 6.5), (9.75, 9.5, 9.5), "trim"),
        el((6.5, 8, 6.75), (9.5, 26, 9.25), "stone"),
    ]


def arm_upper():
    return [
        el((6, 6.75, 6.75), (10, 9.25, 9.25), "trim"),
        el((7, 8, 7.25), (9, 26, 8.75), "trim"),
    ]


def arm_head():
    return [
        el((6, 6.5, 6), (10, 10.5, 10), {"*": "stone", "up": "trim"}),
        el((6, 10.5, 7.25), (7.25, 15, 8.75), "claw"),
        el((8.75, 10.5, 7.25), (10, 15, 8.75), "claw"),
    ]


def arm_icon():
    """The arm raised and reaching forward, for the item icon."""
    def tilt(e, origin, angle):
        e["rotation"] = {"origin": list(origin), "axis": "x", "angle": angle, "rescale": False}
        return e
    reach = (8, 17, 8)
    return arm_base() + arm_swivel() + [
        el((6.5, 11, 6.75), (9.5, 18, 9.25), "stone"),
        tilt(el((7, 17, 7.25), (9, 25, 8.75), "trim"), reach, 45),
        tilt(el((6, 25, 6), (10, 27, 10), {"*": "stone", "up": "trim"}), reach, 45),
        tilt(el((6, 27, 7.25), (7.25, 30, 8.75), "claw"), reach, 45),
        tilt(el((8.75, 27, 7.25), (10, 30, 8.75), "claw"), reach, 45),
    ]


ARM_DISPLAY = {
    "gui": {"rotation": [30, 225, 0], "translation": [0, -3, 0], "scale": [0.42, 0.42, 0.42]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.2, 0.2, 0.2]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, -2, 0], "scale": [0.4, 0.4, 0.4]},
    "thirdperson_righthand": {"rotation": [75, 45, 0], "translation": [0, 1.5, 0], "scale": [0.25, 0.25, 0.25]},
    "firstperson_righthand": {"rotation": [0, 45, 0], "translation": [0, -2, 0], "scale": [0.3, 0.3, 0.3]},
    "firstperson_lefthand": {"rotation": [0, 225, 0], "translation": [0, -2, 0], "scale": [0.3, 0.3, 0.3]},
}

# Item Vault: one model per combination of neighbouring vault blocks (bit
# order matches ItemVault.MASK_ORDER). Faces against a neighbour aren't drawn,
# and the brass frame runs only along outside edges, so joined blocks read as
# one big vault.
VAULT_FACES = ("up", "down", "north", "south", "west", "east")
VAULT_TEX = {"side": f"{NS}:block/vault_side", "frame": f"{NS}:block/vault_frame",
             "particle": f"{NS}:block/vault_side"}


def vault_elements(mask):
    near = {f for i, f in enumerate(VAULT_FACES) if mask & (1 << i)}
    open_faces = [f for f in FACES if f not in near]
    els = []
    if open_faces:
        els.append(el((0, 0, 0), (16, 16, 16), "side", faces=open_faces, uv_full=True))

    def span(face, o):
        # The bar's extent across the edge on the side of ``face``.
        return {"up": (14, 16 + o), "down": (-o, 2), "north": (-o, 2), "south": (14, 16 + o),
                "west": (-o, 2), "east": (14, 16 + o)}[face]

    # Bars a little proud of the faces, each direction by a different amount
    # so no two faces ever lie in the same plane.
    for a in ("up", "down"):
        for b in ("north", "south"):
            if a in near or b in near:
                continue
            (y0, y1), (z0, z1) = span(a, 0.2), span(b, 0.2)
            els.append(el((0, y0, z0), (16, y1, z1), "frame"))
        for b in ("west", "east"):
            if a in near or b in near:
                continue
            (y0, y1), (x0, x1) = span(a, 0.3), span(b, 0.3)
            els.append(el((x0, y0, 0), (x1, y1, 16), "frame"))
    for a in ("north", "south"):
        for b in ("west", "east"):
            if a in near or b in near:
                continue
            (z0, z1), (x0, x1) = span(a, 0.4), span(b, 0.4)
            els.append(el((x0, 0, z0), (x1, 16, z1), "frame"))
    return els


MIXER_TEX = {"casing": CASING, "top": SPRUCE_LOG_TOP, "trim": COPPER, "whisk": IRON, "collar": ANDESITE,
             "rod": AXLE, "particle": CASING}


# ---------------------------------------------------------------------------
# Textures
# ---------------------------------------------------------------------------

def cap_texture(sides, size, paint):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = img.load()
    half = size / 2
    normals = [(math.cos(2 * math.pi * k / sides), math.sin(2 * math.pi * k / sides)) for k in range(sides)]
    for y in range(size):
        for x in range(size):
            dx, dy = x + 0.5 - half, y + 0.5 - half
            if all(dx * c + dy * s <= half + 1e-9 for c, s in normals):
                px[x, y] = paint(math.hypot(dx, dy) / half, x * 32 // size, y * 32 // size)
    return img


def save(img, rel):
    path = PACK / "assets" / NS / "textures" / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)


def jitter(rng, rgb, amount):
    return tuple(max(0, min(255, c + rng.randint(-amount, amount))) for c in rgb) + (255,)


def casing_texture():
    rng = random.Random(7)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            # Spruce-ish planks inside, gray stone frame outside.
            plank = (112, 82, 52) if (y // 4) % 2 == 0 else (104, 76, 48)
            c = jitter(rng, plank, 6)
            if y % 4 == 3:
                c = jitter(rng, (84, 60, 36), 4)
            if x < 2 or x > 13 or y < 2 or y > 13:
                c = jitter(rng, (138, 140, 140), 8)
                if x in (0, 15) or y in (0, 15):
                    c = jitter(rng, (98, 100, 102), 6)
            px[x, y] = c
    for (x, y) in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px[x, y] = (200, 200, 196, 255)
    return img


def vault_side_texture():
    """Dark steel plate: a seam along the top and left (so joined blocks show
    a grid of panels) and a rivet in each corner."""
    rng = random.Random(41)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            c = jitter(rng, (66, 70, 78), 4)
            if y % 2 == 0:
                c = tuple(min(255, v + 3) for v in c[:3]) + (255,)
            if x == 0 or y == 0:
                c = jitter(rng, (42, 44, 50), 3)
            elif x == 1 or y == 1:
                c = jitter(rng, (84, 88, 96), 3)
            px[x, y] = c
    for (x, y) in ((3, 3), (12, 3), (3, 12), (12, 12)):
        px[x, y] = (150, 156, 164, 255)
        px[x + 1, y + 1] = (40, 42, 48, 255)
    return img


def vault_frame_texture():
    """Brass trim: lit along the top, shaded along the bottom, rivets every 4 pixels."""
    rng = random.Random(42)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            c = jitter(rng, (198, 152, 62), 6)
            if y < 3:
                c = jitter(rng, (232, 192, 96), 5)
            elif y > 12:
                c = jitter(rng, (148, 106, 40), 5)
            px[x, y] = c
    for x in range(2, 16, 4):
        px[x, 7] = (250, 222, 140, 255)
        px[x, 8] = (120, 84, 30, 255)
    return img


def chassis_texture(sticky):
    """Log frame round a dark recess; a sticky side has a slime pad in it."""
    rng = random.Random(43)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            edge = min(x, y, 15 - x, 15 - y)
            if edge == 0:
                c = jitter(rng, (74, 52, 32), 5)
            elif edge < 3:
                c = jitter(rng, (134, 100, 62), 7)
            elif edge == 3:
                c = jitter(rng, (58, 42, 28), 4)
            elif sticky:
                c = jitter(rng, (142, 206, 120) if edge == 4 else (112, 184, 92), 6)
            else:
                c = jitter(rng, (96, 72, 46) if (x + y) % 6 else (76, 56, 36), 5)
            px[x, y] = c
    for (x, y) in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px[x, y] = (196, 198, 200, 255)
    return img


def gearbox_texture():
    img = casing_texture()
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            ang = math.atan2(y - 7.5, x - 7.5)
            tooth = 4.4 + (0.9 if math.cos(ang * 8) > 0 else 0)
            if d < 2.2:
                px[x, y] = (170, 172, 176, 255)
            elif d < tooth:
                px[x, y] = (48, 40, 32, 255)
            elif d < tooth + 0.8:
                px[x, y] = (122, 124, 126, 255)
    return img


def motor_texture():
    rng = random.Random(3)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            c = jitter(rng, (70, 74, 82), 5)
            if x % 3 == 1 and 3 <= y <= 12:
                c = jitter(rng, (40, 42, 48), 3)
            if y in (0, 15) or x in (0, 15):
                c = jitter(rng, (150, 152, 156), 6)
            px[x, y] = c
    px[7, 7] = px[8, 7] = (230, 80, 40, 255)
    return img


def belt_frames(reverse=False, frames=8):
    """Animated belt: dark rubber with chevrons scrolling towards -Z (texture
    top), pointing the way they move; the reverse belt scrolls and points the
    other way."""
    rng = random.Random(11)
    noise = [[rng.randint(-4, 4) for _ in range(16)] for _ in range(16)]
    img = Image.new("RGBA", (16, 16 * frames))
    px = img.load()
    for f in range(frames):
        shift = f if not reverse else -f
        for y in range(16):
            for x in range(16):
                base = 40 + noise[y][x]
                c = (base, base, base + 3, 255)
                if x in (0, 15):
                    c = (70, 72, 76, 255)
                else:
                    # The chevron's tip (the middle) leads: it sits further
                    # along the direction of travel than its arms.
                    lead = -1 if not reverse else 1
                    yy = (y + shift + lead * abs(x - 7.5) * 0.6) % 8
                    if yy < 1.6:
                        c = (92, 92, 96, 255)
                px[x, y + 16 * f] = c
    return img


def depot_top_texture():
    rng = random.Random(5)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            d = max(abs(x - 7.5), abs(y - 7.5))
            if d > 6:
                c = jitter(rng, (132, 134, 134), 6)
            elif d > 5:
                c = jitter(rng, (88, 90, 92), 4)
            else:
                c = jitter(rng, (58, 56, 54), 4)
                if (x + y) % 4 == 0:
                    c = jitter(rng, (66, 64, 60), 3)
            px[x, y] = c
    return img


def axle_texture():
    """Brushed steel with a couple of grooves, darker than an iron block."""
    rng = random.Random(9)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            base = 150 + int(18 * math.sin(x * 0.9)) + rng.randint(-5, 5)
            c = (base, base + 2, base + 6, 255)
            if y in (3, 11):
                c = (96, 98, 104, 255)
            px[x, y] = c
    return img


def plate_texture(wood):
    """Front plate of a bearing: planks (windmill) or steel (mechanical), with a bolted hub."""
    rng = random.Random(13 if wood else 17)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            if wood:
                plank = (118, 86, 54) if (y // 4) % 2 == 0 else (108, 78, 49)
                c = jitter(rng, plank, 6)
                if y % 4 == 3:
                    c = jitter(rng, (80, 57, 34), 4)
            else:
                base = 132 + int(10 * math.sin(y * 0.8)) + rng.randint(-5, 5)
                c = (base, base + 2, base + 5, 255)
                if x in (7, 8) or y in (7, 8):
                    c = (104, 106, 112, 255)
            if x in (0, 15) or y in (0, 15):
                c = jitter(rng, (72, 60, 46) if wood else (86, 88, 94), 4)
            px[x, y] = c
    for y in range(5, 11):
        for x in range(5, 11):
            px[x, y] = jitter(rng, (92, 94, 100), 4) if wood else jitter(rng, (164, 166, 172), 4)
    for (x, y) in ((5, 5), (10, 5), (5, 10), (10, 10)):
        px[x, y] = (210, 210, 204, 255)
    for (x, y) in ((7, 7), (8, 7), (7, 8), (8, 8)):
        px[x, y] = (54, 54, 58, 255)
    return img


def sail_canvas_texture():
    """Nearly white woven canvas (the dye tint multiplies it) with stitched edges."""
    rng = random.Random(21)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            v = 232 + rng.randint(-5, 5)
            if (x + y) % 2 == 0:
                v -= 7  # weave
            if x in (2, 13) or y in (2, 13):
                v = 206 if (x + y) % 3 else 224  # stitching inside the frame
            v = max(0, min(255, v))
            px[x, y] = (v, v, v - 2, 255)
    return img


def dial_texture(bezel):
    """Gauge face: dark dial, coloured scale from bottom-left round to bottom-right."""
    rng = random.Random(31)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = jitter(rng, bezel, 5)
    for y in range(2, 14):
        for x in range(2, 14):
            d = math.hypot(x - 7.5, y - 7.5)
            if d <= 6.2:
                px[x, y] = jitter(rng, (34, 34, 38), 3)
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if not 4.3 <= d <= 5.9:
                continue
            # Angle clockwise from straight up, as seen on the face.
            ang = math.degrees(math.atan2(x - 7.5, -(y - 7.5)))
            if ang < -135 or ang > 135:
                continue
            t = (ang + 135) / 270
            if t < 0.5:
                c = (int(80 + 300 * t), 200, 70)
            else:
                c = (230, int(200 - 300 * (t - 0.5)), 50)
            px[x, y] = c + (255,)
    for (x, y) in ((7, 7), (8, 7), (7, 8), (8, 8)):
        px[x, y] = (200, 200, 200, 255)
    return img


def saw_top_texture():
    img = casing_texture()
    px = img.load()
    for y in range(3, 13):
        for x in range(7, 9):
            px[x, y] = (24, 22, 20, 255)
    return img


def saw_blade_texture():
    """A round steel blade with sixteen hooked teeth; transparent outside."""
    rng = random.Random(41)
    size = 32
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px = img.load()
    for y in range(size):
        for x in range(size):
            dx, dy = x + 0.5 - size / 2, y + 0.5 - size / 2
            r = math.hypot(dx, dy) / (size / 2)
            a = (math.atan2(dy, dx) / (2 * math.pi)) % 1
            tooth = (a * 16) % 1
            edge = 0.84 + 0.16 * (1 - tooth)  # sawtooth outline
            if r > edge:
                continue
            v = 182 + int(16 * math.sin(a * 2 * math.pi * 3 + r * 6)) + rng.randint(-5, 5)
            c = (v, v + 2, v + 6, 255)
            if r > 0.8:
                c = (128, 130, 136, 255)
            elif 0.55 < r < 0.6:
                c = (150, 152, 158, 255)
            px[x, y] = c
    return img


def crushing_rim_texture():
    """Stone with deep grooves running along the axle: the wheel's grip."""
    rng = random.Random(31)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            band = x % 4
            base = (128, 128, 124) if band in (1, 2) else (92, 92, 90) if band == 3 else (150, 150, 146)
            px[x, y] = jitter(rng, base, 7)
    return img


def crushing_face():
    """The flat side: dark stone with a lighter ring and four bolts."""
    rng = random.Random(32)

    def paint(r, x, y):
        a = math.atan2(y - 15.5, x - 15.5)
        if r > 0.92:
            return jitter(rng, (80, 80, 78), 5)
        if 0.6 < r < 0.72:
            return jitter(rng, (142, 142, 138), 5)
        if abs(r - 0.42) < 0.06 and abs(((a + math.pi / 4) % (math.pi / 2)) - math.pi / 4) < 0.2:
            return (196, 196, 192, 255)
        return jitter(rng, (104, 104, 102), 6)
    return paint


def cart_assembler_top_texture():
    """Dark riveted steel with a lighter cross plate where the rail sits."""
    rng = random.Random(41)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            base = (70, 72, 76)
            if 5 <= x <= 10 or 5 <= y <= 10:
                base = (110, 112, 116)
            if x in (0, 15) or y in (0, 15):
                base = (150, 150, 152)
            px[x, y] = jitter(rng, base, 5)
    for (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
        px[x, y] = (200, 200, 196, 255)
    return img


def funnel_mouth_texture():
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            c = (28, 26, 24, 255)
            if x % 4 == 1 or y % 4 == 1:
                c = (70, 72, 76, 255)
            px[x, y] = c
    return img


def piston_inner_texture():
    """The top of a piston's body (seen when the head is out): andesite with a socket."""
    rng = random.Random(31)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            c = jitter(rng, (136, 138, 136), 7)
            if 5 <= x <= 10 and 5 <= y <= 10:
                c = jitter(rng, (58, 52, 46), 4)
            if x in (0, 15) or y in (0, 15):
                c = jitter(rng, (104, 106, 104), 5)
            px[x, y] = c
    return img


def rope_texture():
    """Rope seen from the side: brown strands running along it (it gets stretched along its length)."""
    rng = random.Random(33)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    shades = [(150, 112, 70), (128, 94, 58), (170, 130, 84), (118, 86, 52)]
    for y in range(16):
        for x in range(16):
            px[x, y] = jitter(rng, shades[x % 4], 5)
    return img


def rope_coil_texture():
    """Rope wound on a drum: diagonal turns."""
    rng = random.Random(35)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            band = (x + y // 2) % 4
            c = (150, 112, 70) if band < 2 else (120, 88, 54)
            if band == 3:
                c = (96, 70, 42)
            px[x, y] = jitter(rng, c, 5)
    return img


def pulley_slot_texture():
    """The underside of a rope pulley: casing frame with a slot the rope runs through."""
    img = casing_texture()
    px = img.load()
    for y in range(3, 13):
        for x in range(6, 10):
            px[x, y] = (40, 34, 28, 255)
    return img


def gantry_rack_texture():
    """Steel bar with rack teeth across it."""
    rng = random.Random(37)
    img = Image.new("RGBA", (16, 16))
    px = img.load()
    for y in range(16):
        for x in range(16):
            c = jitter(rng, (150, 152, 158), 5)
            if y % 4 in (0, 1) and 3 <= x <= 12:
                c = jitter(rng, (104, 106, 112), 4) if y % 4 == 0 else jitter(rng, (176, 178, 184), 4)
            if x in (0, 15):
                c = jitter(rng, (118, 120, 126), 4)
            px[x, y] = c
    return img


def glue_texture():
    """A squeeze tube of glue: green body, white cap, a drip at the nozzle."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    body, light, dark = (108, 186, 84), (156, 226, 118), (62, 120, 52)
    # Tube body on a diagonal, from bottom-left to top-right.
    for i in range(3, 11):
        for w in range(-2, 3):
            x, y = i + w, 14 - i + w
            if 0 <= x < 16 and 0 <= y < 16:
                px[x, y] = (light if w == -2 else dark if w == 2 else body) + (255,)
    # Crimped end.
    for w in range(-2, 3):
        px[2 + w, 13 + w] = (190, 190, 196, 255)
    # Cap and nozzle.
    for (x, y) in ((11, 3), (12, 3), (11, 2), (12, 2), (13, 2), (12, 1)):
        px[x, y] = (236, 236, 240, 255)
    px[13, 1] = (200, 200, 206, 255)
    px[14, 0] = (156, 226, 118, 255)
    return img


def wrench_texture():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    handle = (122, 82, 48, 255)
    dark = (78, 52, 30, 255)
    steel = (196, 198, 202, 255)
    steel_d = (128, 130, 136, 255)
    # diagonal handle
    for i in range(3, 12):
        px[i, 15 - i] = handle
        px[i + 1, 15 - i] = dark if i % 3 == 0 else handle
    # open jaw at the top right
    for (x, y) in [(10, 3), (11, 3), (12, 3), (12, 4), (13, 4), (13, 5), (12, 6), (11, 6),
                   (10, 2), (11, 1), (12, 1), (13, 2), (14, 3), (14, 4), (10, 5), (11, 5), (9, 4), (9, 5)]:
        px[x, y] = steel
    for (x, y) in [(11, 4), (12, 5), (10, 4)]:
        px[x, y] = (0, 0, 0, 0)
    for (x, y) in [(13, 3), (14, 5), (9, 6), (10, 6)]:
        px[x, y] = steel_d
    # bolt on the handle
    px[5, 10] = steel_d
    return img


def sheet_texture(light, mid, dark):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y in range(3, 13):
        for x in range(2, 14):
            sx = x + (y - 3) // 4  # slight skew for a "lying flat" look
            if sx > 14:
                continue
            c = mid
            if y == 3 or sx == 2 + (y - 3) // 4:
                c = light
            if y == 12 or sx == 13 + (y - 3) // 4 or sx == 14:
                c = dark
            px[sx, y] = c + (255,)
    px[5, 6] = light + (255,)
    px[9, 8] = light + (255,)
    return img


# ---------------------------------------------------------------------------
# Assembly
# ---------------------------------------------------------------------------

def write_json(rel, data):
    path = PACK / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


def item_def(name, model_path, dyed=False):
    m = {"type": "minecraft:model", "model": f"{NS}:{model_path}"}
    if dyed:
        # Tinted by the item's dyed_color component; plain white without one.
        m["tints"] = [{"type": "minecraft:dye", "default": -1}]
    write_json(f"assets/{NS}/items/{name}.json", {"model": m})


def block_model(name, data, item_name=None, dyed=False):
    write_json(f"assets/{NS}/models/block/{name}.json", data)
    item_def(item_name or name, f"block/{name}", dyed)


def flat_item(name, texture):
    write_json(f"assets/{NS}/models/item/{name}.json",
               {"parent": "minecraft:item/handheld" if name == "wrench" else "minecraft:item/generated",
                "textures": {"layer0": f"{NS}:item/{name}"}})
    save(texture, f"item/{name}.png")
    item_def(name, f"item/{name}")


def main():
    if PACK.exists():
        shutil.rmtree(PACK)
    PACK.mkdir(parents=True)

    write_json("pack.mcmeta", {
        "pack": {
            "description": "Kinetic: server-side machinery",
            "min_format": PACK_FORMAT,
            "max_format": PACK_FORMAT,
        }
    })

    # Textures
    save(casing_texture(), "block/casing.png")
    save(gearbox_texture(), "block/gearbox.png")
    save(motor_texture(), "block/motor.png")
    for name, rev in (("belt", False), ("belt_reverse", True)):
        save(belt_frames(rev), f"block/{name}.png")
        write_json(f"assets/{NS}/textures/block/{name}.png.mcmeta", {"animation": {"frametime": 2}})
    save(belt_frames(False, frames=1), "block/belt_idle.png")
    save(depot_top_texture(), "block/depot_top.png")
    save(axle_texture(), "block/axle.png")
    save(plate_texture(True), "block/windmill_plate.png")
    save(plate_texture(False), "block/bearing_plate.png")
    save(sail_canvas_texture(), "block/sail_canvas.png")
    save(dial_texture((178, 110, 70)), "block/gauge_speed.png")
    save(dial_texture((150, 154, 160)), "block/gauge_stress.png")
    save(saw_top_texture(), "block/saw_top.png")
    save(saw_blade_texture(), "block/saw_blade.png")
    save(funnel_mouth_texture(), "block/funnel_mouth.png")
    save(crushing_rim_texture(), "block/crushing_rim.png")
    save(cart_assembler_top_texture(), "block/cart_assembler_top.png")
    save(piston_inner_texture(), "block/piston_inner.png")
    save(rope_texture(), "block/rope.png")
    save(rope_coil_texture(), "block/rope_coil.png")
    save(pulley_slot_texture(), "block/pulley_slot.png")
    save(gantry_rack_texture(), "block/gantry_rack.png")
    save(vault_side_texture(), "block/vault_side.png")
    save(vault_frame_texture(), "block/vault_frame.png")
    save(chassis_texture(False), "block/chassis.png")
    save(chassis_texture(True), "block/chassis_sticky.png")

    # Half-height machines stand on a petrified oak slab, a block that never
    # generates; draw its bottom half as nothing so only our model shows.
    write_json("assets/minecraft/blockstates/petrified_oak_slab.json", {"variants": {
        "type=bottom": {"model": f"{NS}:block/invisible_low"},
        "type=double": {"model": "minecraft:block/oak_planks"},
        "type=top": {"model": "minecraft:block/petrified_oak_slab_top"},
    }})
    write_json(f"assets/{NS}/models/block/invisible_low.json",
               {"textures": {"particle": CASING}, "elements": []})

    # Simple machines (one model each)
    block_model("shaft", shaft_model())
    block_model("cogwheel", cogwheel_model())
    block_model("large_cogwheel", large_cogwheel_model())
    block_model("gearbox", gearbox_model())
    block_model("machine_casing", casing_model())
    block_model("water_wheel", water_wheel_model())
    block_model("large_water_wheel", large_water_wheel_model())
    block_model("crushing_wheel", crushing_wheel_model())
    block_model("cart_assembler", cart_assembler_model("minecraft:block/redstone_lamp"))
    block_model("cart_assembler_on", cart_assembler_model("minecraft:block/redstone_lamp_on"))
    block_model("depot", depot_model())
    block_model("basin", basin_model())
    block_model("harvester", harvester_model())
    block_model("sail", model(SAIL_TEX, sail_elements(upright=True)), dyed=True)
    block_model("piston_pole", extension_pole_model())
    block_model("gantry_shaft", gantry_shaft_model())
    block_model("gantry_carriage", gantry_carriage_model())
    for part, els in (("base", pulley_base()), ("head", pulley_magnet()), ("pole", pulley_rope())):
        block_model(f"rope_pulley_{part}", model(PULLEY_TEX, els))
    # The item icon: the pulley with its magnet hanging just below.
    hanging = [el((1, 0, 1), (15, 4, 15), {"*": "magnet_side", "down": "magnet", "up": "magnet_back"})]
    block_model("rope_pulley", model(PULLEY_TEX, pulley_base() + hanging))
    block_model("shaft_half_neg", shaft_half(0, 8))
    block_model("shaft_half_pos", shaft_half(8, 16))
    lamp, lamp_on = "minecraft:block/redstone_lamp", "minecraft:block/redstone_lamp_on"
    block_model("clutch_body", switch_body(CASING, lamp), item_name="clutch_body")
    block_model("clutch_body_on", switch_body(CASING, lamp_on))
    block_model("gearshift_body", switch_body(GEARBOX, lamp))
    block_model("gearshift_body_on", switch_body(GEARBOX, lamp_on))
    for name in ("clutch", "gearshift"):
        body = json.loads((PACK / f"assets/{NS}/models/block/{name}_body.json").read_text())
        body["elements"].append(axle())
        body["textures"]["axle"] = AXLE
        block_model(name, body)
    block_model("gauge_needle", gauge_needle())
    for name, dial in (("speedometer", f"{NS}:block/gauge_speed"), ("stressometer", f"{NS}:block/gauge_stress")):
        body = gauge_body(dial)
        block_model(name + "_body", body)
        icon = json.loads(json.dumps(body))
        icon["textures"]["axle"] = AXLE
        icon["elements"].append(el((0, 6, 6), (16, 10, 10), "axle"))
        block_model(name, icon)
    block_model("funnel", funnel_model(COPPER))
    block_model("funnel_push", funnel_model("minecraft:block/oxidized_copper"))
    block_model("sail_panel", model(SAIL_TEX, sail_elements()), dyed=True)
    for name, tex in (("conveyor", BELT_IDLE), ("conveyor_forward", BELT), ("conveyor_reverse", BELT_REV)):
        block_model(name, conveyor_model(tex))
    for suffix, tex in (("", BELT_IDLE), ("_forward", BELT), ("_reverse", BELT_REV)):
        block_model("belt_middle" + suffix, belt_middle_model(tex))
        block_model("belt_pulley" + suffix, belt_pulley_model(tex))
        block_model("belt_pulley_slope" + suffix, belt_pulley_model(tex, front=8 - 8 * math.sqrt(2)))
    block_model("belt_base", belt_base_model())

    # Multi-part machines: one model per part, plus a combined model for the item icon.
    multipart = {
        "hand_crank": (CRANK_TEX, {"base": crank_base(), "handle": crank_handle()}, False),
        "windmill": (WINDMILL_TEX, {"base": bearing_base(), "plate": bearing_plate()}, False),
        "mechanical_bearing": (MECH_BEARING_TEX, {"base": bearing_base(trim=True), "plate": bearing_plate()}, False),
        "infinite_motor": (MOTOR_TEX, {"body": motor_body(), "shaft": motor_shaft()}, False),
        "mill": (MILL_TEX, {"base": mill_base(), "stone": mill_stone()}, False),
        "press": (PRESS_TEX, {"frame": press_frame(), "head": press_head()}, False),
        "drill": (DRILL_TEX, {"body": drill_body(), "head": drill_head()}, False),
        "fan": (FAN_TEX, {"casing": fan_casing(), "blades": fan_blades()}, False),
        "saw": (SAW_TEX, {"body": saw_body(), "blade": saw_blade()}, False),
        "mixer": (MIXER_TEX, {"body": mixer_body(), "head": mixer_head()}, False),
        "deployer": (DEPLOYER_TEX, {"body": deployer_body(), "arm": deployer_arm()}, False),
        "mechanical_piston": (PISTON_TEX, {"base": piston_base(), "head": piston_head(), "pole": piston_pole()}, False),
    }
    for name, (tex, parts, big) in multipart.items():
        combined = []
        for part, els in parts.items():
            block_model(f"{name}_{part}", model(tex, els))
            combined += els
        block_model(name, model(tex, combined, big=big))

    for part, els in (("base", arm_base()), ("swivel", arm_swivel()), ("lower", arm_lower()),
                      ("upper", arm_upper()), ("head", arm_head())):
        block_model(f"mechanical_arm_{part}", model(ARM_TEX, els))
    icon = model(ARM_TEX, arm_icon())
    icon["display"] = ARM_DISPLAY
    block_model("mechanical_arm", icon)

    for mask in range(64):
        block_model(f"item_vault_{mask}", model(VAULT_TEX, vault_elements(mask)))
    block_model("item_vault", model(VAULT_TEX, vault_elements(0)))

    # A chassis has one model per set of sticky sides (bits in the order of
    # Orient.SIX, which FACES matches).
    for mask in range(64):
        block_model(f"chassis_{mask}", chassis_model(mask))
    block_model("chassis", chassis_model(0b011111))

    block_model("deployer_body_punch", model({**DEPLOYER_TEX, "band": "minecraft:block/redstone_block"}, deployer_body()))

    # Flat items
    flat_item("wrench", wrench_texture())
    flat_item("super_glue", glue_texture())
    flat_item("iron_sheet", sheet_texture((230, 230, 230), (190, 190, 192), (120, 120, 126)))
    flat_item("copper_sheet", sheet_texture((240, 160, 120), (200, 110, 76), (140, 70, 50)))
    flat_item("gold_sheet", sheet_texture((255, 246, 150), (240, 200, 60), (180, 120, 30)))

    for name, (sides, size, paint) in CAPS.items():
        save(cap_texture(sides, size, paint), f"block/{name}.png")

    count = sum(1 for _ in PACK.rglob("*") if _.is_file())
    print(f"Wrote {count} files to {PACK}")


if __name__ == "__main__":
    main()
