"""Check Android string resources. Optional --screens checks the Compose PNG matrix."""
from pathlib import Path
import re
import struct
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app/src/main/res"
LANGUAGES = ["en", "es", "pt-PT", "pt-BR", "fr", "de", "ru"]
NAME = "{http://schemas.android.com/apk/res/android}name"


def signatures(tag):
    suffix = "" if tag == "en" else "-" + tag.replace("-", "-r")
    entries = ET.parse(RES / f"values{suffix}/strings.xml").findall("string")
    fields = {}
    for entry in entries:
        name = entry.attrib["name"]
        assert name not in fields, (tag, name, "duplicate")
        value = entry.text or ""
        assert value.strip(' "'), (tag, name, "empty")
        fields[name] = sorted(re.findall(r"%\d+\$s", value))
        assert "%" not in re.sub(r"%\d+\$s", "", value), (tag, name, "unexpected format")
    return fields


def check():
    actual = ET.parse(RES / "xml/locales.xml").findall("locale")
    assert set(LANGUAGES) == {e.attrib[NAME] for e in actual}
    reference = signatures("en")
    for tag in LANGUAGES:
        target = signatures(tag)
        assert reference.keys() == target.keys(), (tag, reference.keys() ^ target.keys())
        for key in target:
            assert reference[key] == target[key], (tag, key)
        print(tag, len(target), "strings, placeholders OK")
    if "--screens" in sys.argv:
        screens = ROOT / "app/build/screens"
        count = 0
        for tag in LANGUAGES:
            for theme in ("light", "dark", "auto"):
                for page in ("home", "timer", "premium"):
                    path = screens / f"{tag}-{theme}-{page}.png"
                    data = path.read_bytes()
                    assert data[:8] == b"\x89PNG\r\n\x1a\n" and len(data) > 1024, path
                    width, height = struct.unpack(">II", data[16:24])
                    assert width > 0 and height > 0, path
                    count += 1
        print(count, "locale/theme PNGs OK")


if __name__ == "__main__":
    check()
