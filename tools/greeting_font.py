"""Rebuild the offline home greeting subset from the repository root.

Usage: python3 tools/greeting_font.py NotoSansCJK-DemiLight.ttc SourceSerif4-Regular.ttf
Developer tool only. Requires fonttools 4.60.2. Upstream files (SIL OFL 1.1):
  fonts/NotoSansCJK-DemiLight.ttc v1.004 in org.robolectric:nativeruntime-dist-compat:1.0.2
  https://github.com/adobe-fonts/source-serif/releases/tag/4.005R (TTF, static Regular)
"""
import json
import sys
from pathlib import Path

from fontTools import subset
from fontTools.pens.cu2quPen import Cu2QuPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont


def characters(main):
    catalog = main / "java/com/kpoplibrary/ui/home/greeting"
    words = "".join(f.read_text("utf-8") for f in catalog.glob("*.kt"))
    seed = json.loads((main / "assets/kpop_data.json").read_text("utf-8"))
    words += "".join(g.get(f"fandomName{i}") or "" for g in seed["groups"] for i in range(1, 5))
    words += "".join((a.get("name") or "") + (a.get("chineseName") or "") for a in seed["artists"])
    # Keep the emoji repertoire and future imported names available through system fallback.
    return sorted({ord(c) for c in words + "哈啾週☆"
                   if c == "☆" or "\u3000" <= c <= "\u9fff" or "\uff01" <= c <= "\uffef"})


def build(cjk_path, latin_path):
    main = Path("app/src/main")
    font = TTFont(latin_path, recalcTimestamp=False)
    sc = TTFont(cjk_path, fontNumber=2)
    tc = TTFont(cjk_path, fontNumber=3)
    assert font["head"].unitsPerEm == sc["head"].unitsPerEm == 1000
    options = subset.Options()
    options.name_IDs = [0, 2, 5, 9, 11, 13, 14]
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=[*range(32, 127), *range(160, 384), ord("Λ")])
    cutter.subset(font)
    # Add the SC outlines with the centered CJK punctuation used in the reference.
    # A single font keeps measured advances and rendered text identical, including mixed names.
    glyphs = sc.getGlyphSet()
    simplified, traditional = sc.getBestCmap(), tc.getBestCmap()
    for code in characters(main):
        source = (traditional if chr(code) in "，？！。" else simplified)[code]
        name = f"uni{code:04X}"
        pen = TTGlyphPen(None)
        glyphs[source].draw(Cu2QuPen(pen, max_err=0.6, reverse_direction=True))
        font["glyf"][name] = pen.glyph()
        font["hmtx"][name] = sc["hmtx"][source]
        for table in font["cmap"].tables:
            if table.isUnicode():
                table.cmap[code] = name
    font["OS/2"].recalcUnicodeRanges(font)
    font["OS/2"].recalcCodePageRanges(font)
    for tag in ("BASE", "DSIG"):
        if tag in font:
            del font[tag]
    names = font["name"]
    notices = names.getDebugName(0) + " " + sc["name"].getDebugName(0)
    for key, value in {0: notices, 1: "Library Greeting", 2: "Regular",
                       3: "LibraryGreeting-Regular-1.0", 4: "Library Greeting Regular",
                       5: "Version 1.000", 6: "LibraryGreeting-Regular"}.items():
        names.setName(value, key, 3, 1, 1033)
    output = main / "res/font/greeting_regular.ttf"
    output.parent.mkdir(exist_ok=True)
    font.save(output)


if __name__ == "__main__":
    build(*sys.argv[1:])
