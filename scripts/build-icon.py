#!/usr/bin/env python3
"""Build the NetRadio launcher icon from a single set of geometry.

Art direction: a warm cream-and-coral tabletop receiver on the app's dark navy,
built from the radio's own furniture -- slotted speaker grille, backlit tuning
dial with a needle, volume knob, telescopic antenna with broadcast arcs.

The same geometry is emitted as:
  * an Android adaptive-icon vector (108dp, content inside the safe zone),
  * a monochrome (themed-icon) vector,
  * a 1024px master SVG plus PNG/ICNS/ICO exports for desktop and stores.

Run:  python3 scripts/build-icon.py
Requires: rsvg-convert, Pillow, iconutil (macOS) for the ICNS step.
"""

from __future__ import annotations

import math
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ANDROID_RES = ROOT / "composeApp/src/androidMain/res"
DESKTOP_RES = ROOT / "composeApp/src/desktopMain/resources"
ICON_DIR = ROOT / "icons"
PNG_DIR = ICON_DIR / "png"
PREVIEW_DIR = ICON_DIR / "preview"

# ---------------------------------------------------------------- palette ----
BG_INNER = "#182634"
BG_OUTER = "#0B1015"
BODY_TOP = "#FF8A63"
BODY_BOTTOM = "#EF5027"
SLOT = "#0D1117"          # speaker-grille cut-outs, the app's own background
CREAM = "#FFF3EA"
NEEDLE = "#E2512A"
WAVE = "#FFB86C"

# --------------------------------------------------------------- geometry ----
# Everything is laid out on a 1024x1024 canvas and, for the master artwork, is
# centred on it: the cabinet is the visual mass, so it -- not the bounding box of
# some antenna -- defines the optical centre. Equal margins left/right and
# top/bottom are what make a launcher icon look settled inside any mask.
CABINET = (82.0, 214.0, 860.0, 596.0, 158.0)    # x, y, w, h, corner radius
GRILLE_X, GRILLE_W = 146.0, 444.0
GRILLE_H, GRILLE_R = 100.0, 50.0
GRILLE_YS = (278.0, 462.0, 646.0)

PANEL = (626.0, 278.0, 252.0, 262.0, 46.0)
NEEDLE_FROM = (668.0, 508.0)
NEEDLE_TO = (832.0, 372.0)
NEEDLE_W = 26.0
PIVOT_R = 22.0

KNOB_CENTER = (752.0, 688.0)
KNOB_R = 58.0
KNOB_DOT_R = 18.0

# Adaptive icon: the cabinet is 60 dp wide inside the 72 dp visible window and
# sits on the exact centre of the 108 dp layer.
ART_SCALE = 62.0 / CABINET[2]
BODY_CENTER = (CABINET[0] + CABINET[2] / 2, CABINET[1] + CABINET[3] / 2)
ANCHOR = (54.0, 54.0)
TX = ANCHOR[0] - BODY_CENTER[0] * ART_SCALE
TY = ANCHOR[1] - BODY_CENTER[1] * ART_SCALE


# ------------------------------------------------------------ path helpers ----
def n(value: float) -> str:
    text = f"{value:.2f}".rstrip("0").rstrip(".")
    return text if text not in ("-0", "") else "0"


def rrect(x: float, y: float, w: float, h: float, r: float) -> str:
    return (
        f"M{n(x + r)},{n(y)} H{n(x + w - r)} "
        f"A{n(r)},{n(r)} 0 0 1 {n(x + w)},{n(y + r)} "
        f"V{n(y + h - r)} "
        f"A{n(r)},{n(r)} 0 0 1 {n(x + w - r)},{n(y + h)} "
        f"H{n(x + r)} "
        f"A{n(r)},{n(r)} 0 0 1 {n(x)},{n(y + h - r)} "
        f"V{n(y + r)} "
        f"A{n(r)},{n(r)} 0 0 1 {n(x + r)},{n(y)} Z"
    )


def circle(cx: float, cy: float, r: float) -> str:
    return (
        f"M{n(cx - r)},{n(cy)} "
        f"a{n(r)},{n(r)} 0 1 0 {n(2 * r)},0 "
        f"a{n(r)},{n(r)} 0 1 0 {n(-2 * r)},0 Z"
    )


def arc(cx: float, cy: float, r: float, a0: float, a1: float) -> str:
    """Clockwise screen-space arc between two angles (degrees)."""
    x0 = cx + r * math.cos(math.radians(a0))
    y0 = cy + r * math.sin(math.radians(a0))
    x1 = cx + r * math.cos(math.radians(a1))
    y1 = cy + r * math.sin(math.radians(a1))
    large = 1 if (a1 - a0) > 180 else 0
    return f"M{n(x0)},{n(y0)} A{n(r)},{n(r)} 0 {large} 1 {n(x1)},{n(y1)}"


def line(p0, p1) -> str:
    return f"M{n(p0[0])},{n(p0[1])} L{n(p1[0])},{n(p1[1])}"


def body_path() -> str:
    return rrect(*CABINET)


def color_layers() -> list[dict]:
    """Paint order for the full-colour icon, in design coordinates."""
    return [
        # Cabinet
        {"kind": "fill", "d": body_path(), "gradient": (BODY_TOP, BODY_BOTTOM)},
        # Speaker grille slots
        *[
            {
                "kind": "fill",
                "d": rrect(GRILLE_X, gy, GRILLE_W, GRILLE_H, GRILLE_R),
                "color": SLOT,
            }
            for gy in GRILLE_YS
        ],
        # Backlit tuning dial
        {"kind": "fill", "d": rrect(*PANEL), "color": CREAM},
        {
            "kind": "stroke",
            "d": line(NEEDLE_FROM, NEEDLE_TO),
            "color": NEEDLE,
            "width": NEEDLE_W,
        },
        {"kind": "fill", "d": circle(*NEEDLE_FROM, PIVOT_R), "color": NEEDLE},
        # Volume knob
        {"kind": "fill", "d": circle(*KNOB_CENTER, KNOB_R), "color": CREAM},
        {"kind": "fill", "d": circle(*KNOB_CENTER, KNOB_DOT_R), "color": NEEDLE},
    ]


def mono_layers() -> list[dict]:
    """Single-ink line art for Android 13 themed icons (tint is applied by the OS)."""
    ink = "#FFFFFFFF"
    x, y, w, h, r = PANEL
    return [
        {"kind": "stroke", "d": body_path(), "color": ink, "width": 30},
        *[
            {
                "kind": "fill",
                "d": rrect(GRILLE_X, gy, GRILLE_W, GRILLE_H, GRILLE_R),
                "color": ink,
            }
            for gy in GRILLE_YS
        ],
        {"kind": "stroke", "d": rrect(*PANEL), "color": ink, "width": 26},
        {
            "kind": "stroke",
            "d": line(NEEDLE_FROM, NEEDLE_TO),
            "color": ink,
            "width": NEEDLE_W,
        },
        {"kind": "fill", "d": circle(*NEEDLE_FROM, PIVOT_R), "color": ink},
        {"kind": "stroke", "d": circle(*KNOB_CENTER, KNOB_R - 13), "color": ink, "width": 26},
        {"kind": "fill", "d": circle(*KNOB_CENTER, KNOB_DOT_R), "color": ink},
    ]


# --------------------------------------------------------------------- SVG ----
def svg_mono_document(size: int = 1024) -> str:
    parts = []
    for layer in mono_layers():
        width = layer.get("width")
        stroke_attrs = (
            f' stroke="{layer["color"]}" stroke-width="{n(width)}" '
            'stroke-linecap="round" stroke-linejoin="round"'
            if width
            else ""
        )
        fill = "none" if width else layer["color"]
        parts.append(f'  <path d="{layer["d"]}" fill="{fill}"{stroke_attrs}/>')
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" '
        f'viewBox="0 0 1024 1024">\n' + "\n".join(parts) + "\n</svg>\n"
    )


def svg_adaptive_document() -> str:
    """108dp adaptive-icon preview: background layer plus the safe-zone foreground."""
    layers = []
    for layer in color_layers():
        width = layer.get("width")
        if "gradient" in layer:
            fill = "url(#cabinet)"
            stroke_attrs = ""
        elif width:
            fill = "none"
            stroke_attrs = (
                f' stroke="{layer["color"]}" stroke-width="{n(width)}" '
                'stroke-linecap="round" stroke-linejoin="round"'
            )
        else:
            fill = layer["color"]
            stroke_attrs = ""
        layers.append(f'    <path d="{layer["d"]}" fill="{fill}"{stroke_attrs}/>')
    return f"""<svg xmlns="http://www.w3.org/2000/svg" width="108" height="108" viewBox="0 0 108 108">
  <defs>
    <radialGradient id="plate" cx="50%" cy="40%" r="72%">
      <stop offset="0%" stop-color="{BG_INNER}"/>
      <stop offset="100%" stop-color="{BG_OUTER}"/>
    </radialGradient>
    <linearGradient id="cabinet" x1="0" y1="{n(CABINET[1])}" x2="0" y2="{n(CABINET[1] + CABINET[3])}" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="{BODY_TOP}"/>
      <stop offset="100%" stop-color="{BODY_BOTTOM}"/>
    </linearGradient>
  </defs>
  <rect width="108" height="108" fill="url(#plate)"/>
  <g transform="translate({TX:.3f},{TY:.3f}) scale({ART_SCALE})">
{chr(10).join(layers)}
  </g>
</svg>
"""


def svg_document(with_background: bool = True, size: int = 1024, rounded: bool = True) -> str:
    defs = f"""
  <defs>
    <radialGradient id="plate" cx="50%" cy="40%" r="72%">
      <stop offset="0%" stop-color="{BG_INNER}"/>
      <stop offset="100%" stop-color="{BG_OUTER}"/>
    </radialGradient>
    <linearGradient id="cabinet" x1="0" y1="{n(CABINET[1])}" x2="0" y2="{n(CABINET[1] + CABINET[3])}" gradientUnits="userSpaceOnUse">
      <stop offset="0%" stop-color="{BODY_TOP}"/>
      <stop offset="100%" stop-color="{BODY_BOTTOM}"/>
    </linearGradient>
  </defs>"""
    parts = []
    if with_background:
        rx = ' rx="224"' if rounded else ""
        parts.append(f'  <rect width="1024" height="1024"{rx} fill="url(#plate)"/>')
    for layer in color_layers():
        fill = "url(#cabinet)" if "gradient" in layer else layer["color"]
        stroke = layer["color"] if layer["kind"] == "stroke" else "none"
        width = layer.get("width")
        stroke_attrs = (
            f' stroke="{stroke}" stroke-width="{n(width)}" stroke-linecap="round" '
            f'stroke-linejoin="round"'
            if width
            else ""
        )
        parts.append(
            f'  <path d="{layer["d"]}" fill="{fill}"{stroke_attrs}/>'
        )
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" '
        f'viewBox="0 0 1024 1024">\n'
        + defs
        + "\n"
        + "\n".join(parts)
        + "\n</svg>\n"
    )


# ---------------------------------------------------------------- Android ----
ANDROID_HEADER = """<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by scripts/build-icon.py; edit the geometry there, not here. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">"""


def android_foreground() -> str:
    out = [ANDROID_HEADER]
    out.append(
        f'    <group android:translateX="{n(TX)}" android:translateY="{n(TY)}" '
        f'android:scaleX="{ART_SCALE:.5f}" android:scaleY="{ART_SCALE:.5f}">'
    )
    for layer in color_layers():
        if "gradient" in layer:
            top, bottom = layer["gradient"]
            out.append(f'        <path android:pathData="{layer["d"]}">')
            out.append('            <aapt:attr name="android:fillColor">')
            out.append(
                '                <gradient android:type="linear" '
                f'android:startX="0" android:startY="{n(CABINET[1])}" '
                f'android:endX="0" android:endY="{n(CABINET[1] + CABINET[3])}" '
                f'android:startColor="{top}" android:endColor="{bottom}"/>'
            )
            out.append("            </aapt:attr>")
            out.append("        </path>")
            continue
        width = layer.get("width")
        if width:
            out.append(
                f'        <path android:pathData="{layer["d"]}" '
                f'android:strokeColor="{layer["color"]}" '
                f'android:strokeWidth="{n(width)}" '
                'android:strokeLineCap="round" android:strokeLineJoin="round"/>'
            )
        else:
            out.append(
                f'        <path android:pathData="{layer["d"]}" '
                f'android:fillColor="{layer["color"]}"/>'
            )
    out.append("    </group>")
    out.append("</vector>")
    return "\n".join(out) + "\n"


def android_monochrome() -> str:
    out = [ANDROID_HEADER]
    out.append(
        f'    <group android:translateX="{n(TX)}" android:translateY="{n(TY)}" '
        f'android:scaleX="{ART_SCALE:.5f}" android:scaleY="{ART_SCALE:.5f}">'
    )
    for layer in mono_layers():
        width = layer.get("width")
        if width:
            out.append(
                f'        <path android:pathData="{layer["d"]}" '
                f'android:strokeColor="{layer["color"]}" '
                f'android:strokeWidth="{n(width)}" '
                'android:strokeLineCap="round" android:strokeLineJoin="round"/>'
            )
        else:
            out.append(
                f'        <path android:pathData="{layer["d"]}" '
                f'android:fillColor="{layer["color"]}"/>'
            )
    out.append("    </group>")
    out.append("</vector>")
    return "\n".join(out) + "\n"


def android_background() -> str:
    return f"""<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by scripts/build-icon.py; edit the geometry there, not here. -->
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <gradient
        android:type="radial"
        android:centerX="0.5"
        android:centerY="0.4"
        android:gradientRadius="86dp"
        android:startColor="{BG_INNER}"
        android:endColor="{BG_OUTER}" />
</shape>
"""


ADAPTIVE = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
"""


# ------------------------------------------------------------------ raster ----
def write_text(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    print(f"  wrote {path.relative_to(ROOT)}")


def rasterize(svg: Path, out: Path, size: int) -> None:
    subprocess.run(
        ["rsvg-convert", "-w", str(size), "-h", str(size), str(svg), "-o", str(out)],
        check=True,
    )


def main() -> int:
    if not shutil.which("rsvg-convert"):
        print("rsvg-convert is required", file=sys.stderr)
        return 1

    ICON_DIR.mkdir(parents=True, exist_ok=True)
    PNG_DIR.mkdir(parents=True, exist_ok=True)

    master = ICON_DIR / "netradio-icon.svg"
    write_text(master, svg_document(with_background=True))
    write_text(ICON_DIR / "netradio-icon-mono.svg", svg_mono_document())
    square = ICON_DIR / "netradio-square.svg"
    write_text(square, svg_document(with_background=True, rounded=False))
    adaptive_svg = ICON_DIR / "preview/adaptive.svg"
    write_text(adaptive_svg, svg_adaptive_document())
    write_text(ANDROID_RES / "drawable/ic_launcher_foreground.xml", android_foreground())
    write_text(ANDROID_RES / "drawable/ic_launcher_monochrome.xml", android_monochrome())
    write_text(ANDROID_RES / "drawable/ic_launcher_background.xml", android_background())
    for name in ("ic_launcher.xml", "ic_launcher_round.xml"):
        write_text(ANDROID_RES / "mipmap-anydpi-v26" / name, ADAPTIVE)

    sizes = (16, 32, 48, 64, 72, 96, 128, 192, 256, 512, 1024)
    for size in sizes:
        target = PNG_DIR / f"netradio-{size}.png"
        rasterize(master, target, size)
        print(f"  rendered {target.relative_to(ROOT)}")
    rasterize(master, ICON_DIR / "netradio-1024.png", 1024)
    print("  rendered icons/netradio-1024.png")

    # Opaque, full-bleed square exports: Play Store, App Store and iOS AppIcon slots
    # reject transparency and pre-rounded corners.
    for size in (1024, 512, 180):
        target = PNG_DIR / f"netradio-square-{size}.png"
        rasterize(square, target, size)
        print(f"  rendered {target.relative_to(ROOT)}")

    # Desktop runtime icon: the JVM has no bundle of its own when launched with `gradlew run`,
    # so the app reads this classpath resource for the Dock/taskbar/window icon.
    desktop_icon = DESKTOP_RES / "netradio-icon.png"
    desktop_icon.parent.mkdir(parents=True, exist_ok=True)
    rasterize(master, desktop_icon, 512)
    print(f"  rendered {desktop_icon.relative_to(ROOT)}")

    # macOS .icns
    if shutil.which("iconutil") and sys.platform == "darwin":
        iconset = ICON_DIR / "NetRadio.iconset"
        iconset.mkdir(parents=True, exist_ok=True)
        for base in (16, 32, 128, 256, 512):
            rasterize(master, iconset / f"icon_{base}x{base}.png", base)
            rasterize(master, iconset / f"icon_{base}x{base}@2x.png", base * 2)
        subprocess.run(
            ["iconutil", "-c", "icns", str(iconset), "-o", str(ICON_DIR / "netradio.icns")],
            check=True,
        )
        shutil.rmtree(iconset)
        print("  rendered icons/netradio.icns")

    # Windows .ico (multi-resolution, PNG-compressed entries are fine on Vista+)
    from PIL import Image

    big = ICON_DIR / "netradio-1024.png"
    Image.open(big).save(
        ICON_DIR / "netradio.ico",
        sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
    )
    print("  rendered icons/netradio.ico")
    build_previews(master, adaptive_svg, ICON_DIR / "netradio-icon-mono.svg")
    return 0


# ---------------------------------------------------------------- previews ----
def _rounded_mask(size: int, radius: float) -> "Image.Image":
    from PIL import Image, ImageDraw

    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size - 1, size - 1), radius, fill=255)
    return mask


def _glyph(image, size: int):
    from PIL import Image

    return image.resize((size, size), Image.LANCZOS)


def build_previews(master: Path, adaptive_svg: Path, mono_svg: Path) -> None:
    """Contact sheets: brand tile, mask previews, real-size ladder, framing check."""
    from PIL import Image, ImageChops, ImageDraw, ImageFont

    PREVIEW_DIR.mkdir(parents=True, exist_ok=True)
    adaptive_png = PREVIEW_DIR / "adaptive-432.png"
    mono_png = PREVIEW_DIR / "mono-432.png"
    rasterize(adaptive_svg, adaptive_png, 432)
    rasterize(mono_svg, mono_png, 432)

    def font(size: int):
        return ImageFont.load_default(size=size)

    def scaled(image, size: int):
        return image.resize((size, size), Image.LANCZOS)

    dark = (13, 17, 23, 255)
    card = (22, 28, 36, 255)
    ink = (233, 236, 241, 255)
    muted = (138, 148, 162, 255)

    # Android tints the monochrome layer itself; show it in a warm tonal colour.
    mono = Image.open(mono_png).convert("RGBA")
    themed = Image.new("RGBA", mono.size, (59, 9, 0, 255))
    themed.putalpha(mono.split()[3])

    W, H = 1600, 900
    hero = Image.new("RGBA", (W, H), (246, 245, 243, 255))
    d = ImageDraw.Draw(hero)
    d.rounded_rectangle((56, 56, 676, 844), 48, fill=dark)
    hero.alpha_composite(scaled(Image.open(ICON_DIR / "netradio-1024.png").convert("RGBA"), 500), (116, 116))
    d.text((116, 660), "NetRadio", font=font(56), fill=ink)
    d.text((116, 730), "1024 px master / coral cabinet + cream dial", font=font(22), fill=muted)

    # masks
    d.rounded_rectangle((720, 56, 1544, 486), 40, fill=card)
    d.text((768, 96), "Adaptive icon: 108 dp layer, 72 dp safe zone", font=font(22), fill=muted)
    base = Image.open(adaptive_png).convert("RGBA")
    # A launcher shows the middle 72 dp of the 108 dp layer; the 432 px render is 4x.
    window = 288
    inset = (432 - window) // 2
    base = base.crop((inset, inset, inset + window, inset + window))
    circle = Image.new("L", (window, window), 0)
    ImageDraw.Draw(circle).ellipse((0, 0, window - 1, window - 1), fill=255)
    squircle = Image.new("L", (window, window), 0)
    ImageDraw.Draw(squircle).rounded_rectangle((0, 0, window - 1, window - 1), 84, fill=255)

    TILE = 224
    tiles = (
        (circle, base, "circle"),
        (squircle, base, "squircle"),
    )
    x = 760
    for mask, src, label in tiles:
        tile = Image.new("RGBA", (TILE, TILE), (0, 0, 0, 0))
        tile.paste(scaled(src, TILE), (0, 0), scaled(mask, TILE))
        hero.alpha_composite(tile, (x, 160))
        d.text((x + 4, 410), label, font=font(22), fill=muted)
        x += 256
    themed_tile = Image.new("RGBA", (TILE, TILE), (0, 0, 0, 0))
    ImageDraw.Draw(themed_tile).ellipse((0, 0, TILE - 1, TILE - 1), fill=(255, 218, 209, 255))
    themed_tile.alpha_composite(scaled(themed, TILE), (0, 0))
    hero.alpha_composite(themed_tile, (x, 160))
    d.text((x + 4, 410), "themed", font=font(22), fill=muted)

    # real-size ladder
    d.rounded_rectangle((720, 518, 1544, 844), 40, fill=card)
    d.text((768, 556), "At real size", font=font(22), fill=muted)
    x = 776
    for size in (128, 96, 72, 48, 32, 16):
        hero.alpha_composite(
            scaled(Image.open(ICON_DIR / f"png/netradio-{size}.png").convert("RGBA"), size),
            (x, 796 - size),
        )
        d.text((x, 806), str(size), font=font(18), fill=muted)
        x += size + 40

    hero.convert("RGB").save(PREVIEW_DIR / "hero.png")
    print("  rendered icons/preview/hero.png")

    build_framing_sheet(master, font)


def build_framing_sheet(master: Path, font) -> None:
    """Draw the measured artwork box and margin figures over the master plate."""
    from PIL import Image, ImageDraw

    src = Image.open(ICON_DIR / "netradio-1024.png").convert("RGBA")
    px = src.load()
    xs, ys = [], []
    for y in range(0, 1024, 2):
        for x in range(0, 1024, 2):
            r, g, b, a = px[x, y]
            if a > 40 and r > 90 and r > b:
                xs.append(x); ys.append(y)
    left, right = min(xs), 1024 - max(xs)
    top, bottom = min(ys), 1024 - max(ys)

    size, pad = 620, 90
    sheet = Image.new("RGBA", (size + pad * 2 + 420, size + pad * 2 + 40), (246, 245, 243, 255))
    d = ImageDraw.Draw(sheet)
    icon = src.resize((size, size), Image.LANCZOS)
    sheet.alpha_composite(icon, (pad, pad))
    scale = size / 1024

    def line(x0, y0, x1, y1, color, width=2):
        d.line((x0, y0, x1, y1), fill=color, width=width)

    box = (pad + min(xs) * scale, pad + min(ys) * scale,
           pad + max(xs) * scale, pad + max(ys) * scale)
    guide = (255, 92, 168, 255)
    d.rectangle(box, outline=guide, width=3)
    cx = pad + 512 * scale
    cy = pad + 512 * scale
    line(cx, pad, cx, pad + size, (255, 92, 168, 160), 2)
    line(pad, cy, pad + size, cy, (255, 92, 168, 160), 2)
    d.ellipse((cx - 5, cy - 5, cx + 5, cy + 5), fill=guide)

    muted = (74, 84, 98, 255)
    d.text((pad, pad + size + 24), f"art box  x {min(xs)}..{max(xs)}  y {min(ys)}..{max(ys)}", font=font(22), fill=muted)
    d.text((pad, pad + size + 54), f"margins  left {left}  right {right}  top {top}  bottom {bottom}", font=font(22), fill=muted)

    x0 = pad + size + 60
    d.text((x0, pad), "Framing check", font=font(34), fill=(28, 34, 44, 255))
    notes = [
        "The cabinet is the visual mass, so the",
        "cabinet centre -- not the artwork bbox --",
        "sits on the plate centre (512, 512).",
        "",
        f"left {left} px   right {right} px",
        f"top {top} px   bottom {bottom} px",
        "",
        "Adaptive layer: 62 dp cabinet in the",
        "72 dp window, anchored at (54, 54) dp,",
        "so every mask crops the same amount.",
    ]
    for i, note in enumerate(notes):
        d.text((x0, pad + 70 + i * 34), note, font=font(20), fill=muted)

    sheet.convert("RGB").save(PREVIEW_DIR / "framing.png")
    print("  rendered icons/preview/framing.png")


if __name__ == "__main__":
    raise SystemExit(main())
