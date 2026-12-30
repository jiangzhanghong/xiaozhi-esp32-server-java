import json
from pathlib import Path
import struct
import tempfile
import unittest

from PIL import Image

from build_device_assets import build


class AssetsTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        self.model = root / "model.bin"
        self.model.write_bytes(b"model")
        self.font = root / "font.bin"
        self.font.write_bytes(b"font")
        self.emoji = root / "emoji"
        self.emoji.mkdir()
        Image.new("RGB", (3, 2)).save(self.emoji / "happy.png")

    def test_partition_contents(self):
        data = build(self.model, self.font, self.emoji, 8192)
        count, checksum, size = struct.unpack_from("<III", data)
        self.assertEqual(count, 4)
        self.assertEqual(size, len(data) - 12)
        self.assertEqual(checksum, sum(data[12:]) & 65535)
        files = {}
        for n in range(count):
            name, length, offset, width, height = struct.unpack_from("<32sIIHH", data, 12 + 44 * n)
            name = name.rstrip(b"\x00").decode()
            pos = 12 + 44 * count + offset
            self.assertEqual(data[pos:pos + 2], b"\x5a\x5a")
            files[name] = data[pos + 2:pos + 2 + length]
            if name == "happy.png":
                self.assertEqual((width, height), (3, 2))
        manifest = json.loads(files["index.json"])
        self.assertEqual(files[manifest["text_font"]], b"font")
        self.assertEqual(files[manifest["srmodels"]], b"model")
        self.assertEqual(manifest["emoji_collection"], [{"name": "happy", "file": "happy.png"}])

    def test_rejects_overflow_and_duplicate_expression(self):
        with self.assertRaisesRegex(ValueError, "分区"):
            build(self.model, self.font, self.emoji, 32)
        Image.new("RGB", (3, 2)).save(self.emoji / "happy.gif")
        with self.assertRaisesRegex(ValueError, "重复"):
            build(self.model, self.font, self.emoji, 8192)
