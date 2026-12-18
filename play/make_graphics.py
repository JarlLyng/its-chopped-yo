#!/usr/bin/env python3
"""
Google Play's icon (512 x 512) and feature graphic (1024 x 500), made from the iOS placeholder icon
(ios/App/ItsChoppedYo/Assets.xcassets/AppIcon.appiconset/icon-light.png) and the design system's
JetBrains Mono, so the store, the launcher and iOS show the same lime pad in four slices.

    python3 play/make_graphics.py OUT_DIR

Needs Pillow. The lime is DesignTokens Dark.primary, read from the iOS icon, not typed here.
"""

from __future__ import annotations

import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
ICON = ROOT / "ios/App/ItsChoppedYo/Assets.xcassets/AppIcon.appiconset/icon-light.png"
FONT = ROOT / "docs/assets/iamjarl-design@v1.38.0/fonts/jetbrains-mono-latin-wght-normal.woff2"


def font(size: int, weight: str) -> ImageFont.FreeTypeFont:
    f = ImageFont.truetype(str(FONT), size)
    f.set_variation_by_name(weight)
    return f


def main(out: Path) -> None:
    out.mkdir(parents=True, exist_ok=True)
    icon = Image.open(ICON).convert("RGB")
    icon.resize((512, 512), Image.LANCZOS).save(out / "icon-512.png")

    lime = icon.getpixel((300, 512))  # inside the first slice; the middle is a gap
    graphic = Image.new("RGB", (1024, 500), (0, 0, 0))
    # The pad sits at 212..812 of the 1024 icon; crop it with a little black around it.
    pad = icon.crop((182, 182, 842, 842)).resize((330, 330), Image.LANCZOS)
    graphic.paste(pad, (70, 85))
    draw = ImageDraw.Draw(graphic)
    draw.text((450, 170), "IT'S CHOPPED,", font=font(56, "Bold"), fill=lime)
    draw.text((450, 236), "YO!", font=font(56, "Bold"), fill=lime)
    draw.text((452, 322), "SAMPLE PREP", font=font(28, "Regular"), fill=(255, 255, 255))
    graphic.save(out / "feature-graphic.png")


if __name__ == "__main__":
    main(Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "play/1.0")
