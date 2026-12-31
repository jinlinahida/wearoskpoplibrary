"""Build the offline thumbnail archive from local <album ID>.webp or .jpeg files.

Usage: python3 tools/pack_album_covers.py path/to/thumbnails
Requires Pillow 12.1+. Works offline and copies the compressed frames verbatim.
"""

import argparse
import collections
import io
import json
import pathlib
import struct
import tempfile
import zipfile

from PIL import Image, ImageCms

ASSETS = pathlib.Path(__file__).resolve().parents[1] / "app/src/main/assets"
OUTPUT = ASSETS / "images"


def theme_color(cover):
    # Choose a prominent colour without averaging complementary hues to grey.
    # Weight colourful areas over black borders, very bright type, or specular noise.
    groups = collections.defaultdict(list)
    for r, g, b in cover.convert("RGB").get_flattened_data():
        groups[(r // 48, g // 48, b // 48)].append((r, g, b))

    def score(pixels):
        r, g, b = (sum(channel) / len(pixels) for channel in zip(*pixels))
        saturation = (max(r, g, b) - min(r, g, b)) / 255
        return len(pixels) ** 0.5 * (0.03 + saturation ** 1.4)

    selected = max(groups.values(), key=score)
    return "".join(f"{sum(channel) // len(selected):02x}" for channel in zip(*selected))


def frame_bytes(data, cover):
    # A simple sRGB VP8 frame needs no duplicate default profile or EXIF in each
    # thumbnail. Keep any non-sRGB or extended formats in their original container.
    if cover.format != "WEBP":
        return data
    profile = cover.info.get("icc_profile")
    if profile and "srgb" not in ImageCms.getProfileName(
        ImageCms.getOpenProfile(io.BytesIO(profile))
    ).lower():
        return data
    if cover.mode != "RGB" or cover.is_animated:
        return data
    pos = 12
    while pos + 8 <= len(data):
        size = struct.unpack_from("<I", data, pos + 4)[0]
        end = pos + 8 + size + (size % 2)
        if data[pos:pos + 4] == b"VP8 ":
            body = b"WEBP" + data[pos:end]
            return b"RIFF" + struct.pack("<I", len(body)) + body
        pos = end
    return data


def pack(folder):
    albums = json.loads((ASSETS / "kpop_data.json").read_text(encoding="utf-8"))["albums"]
    OUTPUT.mkdir(exist_ok=True)
    # A missing or damaged source must not overwrite the working offline archive.
    with tempfile.TemporaryDirectory(dir=OUTPUT) as work:
        build_archive(albums, folder, pathlib.Path(work))
        for name in ("albums.zip", "albums.tsv"):
            (pathlib.Path(work) / name).replace(OUTPUT / name)


def build_archive(albums, folder, destination):
    lines = []
    with zipfile.ZipFile(destination / "albums.zip", "w", compression=zipfile.ZIP_STORED) as archive:
        for album in sorted(albums, key=lambda a: a["id"]):
            key = album["id"]
            source = folder / f"{key}.webp"
            if not source.exists():
                source = folder / f"{key}.jpeg"
            if not source.exists():
                raise FileNotFoundError(f"Missing cover for {key} ({album['title']}) in {folder}")
            data = source.read_bytes()
            with Image.open(io.BytesIO(data)) as cover:
                if cover.format not in ("WEBP", "JPEG") or max(cover.size) != 128:
                    raise ValueError(f"Expected a 128 px WebP or JPEG thumbnail: {source}")
                color = theme_color(cover)
                frame = frame_bytes(data, cover)
                with Image.open(io.BytesIO(frame)) as packed:
                    if packed.tobytes() != cover.tobytes():
                        raise ValueError(f"Packing changed the image pixels: {source}")
            entry = zipfile.ZipInfo(source.name)
            archive.writestr(entry, frame)
            offset = entry.header_offset + len(entry.FileHeader())
            lines.append(f"{key}\t{offset}\t{len(frame)}\t{color}\t{album['title']}\n")
    (destination / "albums.tsv").write_text("".join(lines), encoding="utf-8", newline="\n")
    print(f"{len(lines)}/{len(albums)} covers")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=pathlib.Path)
    pack(parser.parse_args().folder)
