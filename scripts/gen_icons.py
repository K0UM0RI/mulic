#!/usr/bin/env python3
"""
Generate installer icon files (logo.png, logo.ico, logo.icns) from the Mulic logo.

Usage:
  python3 scripts/gen_icons.py

Inputs  (from assets/logo/):
  icon.png        — the logo with its name
  icon-small.png  — the logo alone, for sizes too small to read the name

Outputs (written to desktopApp/src/desktopMain/resources/):
  logo.png  — 512×512 icon                         (Linux .deb / .rpm / AppImage)
  logo.ico  — multi-size ICO                      (Windows .msi)
  logo.icns — macOS icon bundle via iconutil       (macOS .dmg, macOS only)
"""

import os
import sys
import platform
import subprocess
import tempfile
from pathlib import Path

REPO_ROOT = Path(__file__).parent.parent
RESOURCES = REPO_ROOT / "desktopApp" / "src" / "desktopMain" / "resources"

LOGO_SOURCES = REPO_ROOT / "assets" / "logo"

# Below this size the name under the logo is unreadable.
MIN_NAMED_SIZE = 64

ICO_SIZES = [16, 32, 48, 64, 128, 256]


def make_icon(canvas: int) -> "Image.Image":
    """The logo at the given size, without its name when that would be unreadable."""
    from PIL import Image

    source = "icon.png" if canvas >= MIN_NAMED_SIZE else "icon-small.png"
    with Image.open(LOGO_SOURCES / source) as image:
        return image.convert("RGBA").resize((canvas, canvas), Image.LANCZOS)


def write_linux_png():
    img = make_icon(512)
    out = RESOURCES / "logo.png"
    img.save(str(out), "PNG")
    print(f"  logo.png  -> {out}")


def write_windows_ico():
    *smaller, base = (make_icon(size) for size in ICO_SIZES)
    out = RESOURCES / "logo.ico"
    base.save(
        str(out),
        format="ICO",
        sizes=[(s, s) for s in ICO_SIZES],
        append_images=smaller,
    )
    print(f"  logo.ico  -> {out}")


def write_macos_icns():
    """Requires macOS + iconutil (ships with Xcode Command Line Tools)."""
    with tempfile.TemporaryDirectory() as td:
        iconset = Path(td) / "icon.iconset"
        iconset.mkdir()

        # macOS standard iconset requires both 1× and 2× variants
        for base_size in [16, 32, 128, 256, 512]:
            make_icon(base_size).save(
                str(iconset / f"icon_{base_size}x{base_size}.png")
            )
            make_icon(base_size * 2).save(
                str(iconset / f"icon_{base_size}x{base_size}@2x.png")
            )

        out = RESOURCES / "logo.icns"
        result = subprocess.run(
            ["iconutil", "-c", "icns", str(iconset), "-o", str(out)],
            capture_output=True,
        )
        if result.returncode != 0:
            print(
                f"  iconutil failed: {result.stderr.decode().strip()}",
                file=sys.stderr,
            )
            sys.exit(1)
        print(f"  logo.icns -> {out}")



def main():
    try:
        from PIL import Image  # noqa: F401
    except ImportError as error:
        raise SystemExit("Pillow is required; install the pinned icon-generation dependency first") from error

    os_name = platform.system()
    print(f"Generating installer icons (platform={os_name})...")

    write_linux_png()

    if os_name == "Windows":
        write_windows_ico()
        if assets := os.environ.get("MSIX_ASSETS_DIR"):
            directory = Path(assets)
            directory.mkdir(parents=True, exist_ok=True)
            for size in (44, 50, 150):
                make_icon(size).save(directory / f"Logo{size}.png")
    elif os_name == "Darwin":
        write_macos_icns()

    print("Done.")


if __name__ == "__main__":
    main()
