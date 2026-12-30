#!/usr/bin/env python3
"""Pack existing ESP-SR models, LVGL font and emoji into a Xiaozhi assets partition."""

import argparse
import json
from pathlib import Path
import re
import struct

from PIL import Image


def build(srmodels, font, emoji_dir, capacity):
    manifest = {"version": 1, "srmodels": "srmodels.bin", "text_font": "font.bin"}
    files = {"srmodels.bin": (srmodels.read_bytes(), 0, 0), "font.bin": (font.read_bytes(), 0, 0)}
    emojis = {}
    for path in sorted(emoji_dir.iterdir()):
        if path.suffix.lower() not in (".png", ".gif"):
            continue
        if (not re.fullmatch(r"[A-Za-z0-9_-]+", path.stem) or len(path.name) >= 32
                or path.stem in emojis):
            raise ValueError(f"表情名称重复或格式不正确: {path.name}")
        with Image.open(path, formats=["PNG", "GIF"]) as image:
            if image.format.lower() != path.suffix[1:].lower():
                raise ValueError(f"表情格式不匹配: {path.name}")
            width, height = image.size
            image.verify()
        emojis[path.stem] = path.name
        files[path.name] = (path.read_bytes(), width, height)
    if not emojis:
        raise ValueError("至少需要一个 PNG 或 GIF 表情")
    manifest["emoji_collection"] = [{"name": key, "file": value} for key, value in emojis.items()]
    files["index.json"] = (json.dumps(manifest).encode(), 0, 0)
    table, payload = bytearray(), bytearray()
    for name, (data, width, height) in sorted(files.items()):
        if not data:
            raise ValueError(f"资源内容为空: {name}")
        table.extend(struct.pack("<32sIIHH", name.encode(), len(data), len(payload), width, height))
        payload.extend(b"ZZ")
        payload.extend(data)
    body = table + payload
    if 12 + len(body) > capacity:
        raise ValueError("资源包大于设备分区")
    return struct.pack("<III", len(files), sum(body) & 0xffff, len(body)) + body


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--srmodels", required=True, type=Path)
    parser.add_argument("--font", required=True, type=Path)
    parser.add_argument("--emoji-dir", required=True, type=Path)
    parser.add_argument("--capacity", required=True, type=int, help="Assets partition size in bytes")
    parser.add_argument("--output", required=True, type=Path)
    args = parser.parse_args()
    try:
        result = build(args.srmodels, args.font, args.emoji_dir, args.capacity)
        with args.output.open("xb") as stream:
            stream.write(result)
    except (ValueError, OSError) as exc:
        parser.error(str(exc))
    print(f"{args.output} ({len(result)} bytes)")
