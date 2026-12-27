"""Rebuild the character map of LT Superior so Chrome accepts it.

The supplied files map some characters to glyphs that do not exist, and Chrome
rejects the whole font. Needs fontTools. Run from the repository root. The OFL
reserves the name "LT Superior", so the repaired copies are renamed.
"""
import os
import shutil

from fontTools.ttLib import TTFont
from fontTools.ttLib.tables._c_m_a_p import CmapSubtable

SOURCE, OUT = "branding/fonts", "branding/fonts/marketing"
os.makedirs(OUT, exist_ok=True)
for style in ("Semibold", "Bold"):
    font = TTFont(f"{SOURCE}/LTSuperior-{style}.woff")
    glyphs = font.getGlyphOrder()[: font["maxp"].numGlyphs]
    known = set(glyphs)
    chars = {code: name for code, name in font.getBestCmap().items() if name in known}
    dropped = len(font.getBestCmap()) - len(chars)
    tables = []
    for platform, encoding in ((0, 3), (3, 1)):
        table = CmapSubtable.newSubtable(4)
        table.platformID, table.platEncID, table.language, table.cmap = platform, encoding, 0, chars
        tables.append(table)
    font["cmap"].tables = tables
    for record in font["name"].names:
        if record.nameID in (1, 3, 4, 6, 16):
            record.string = record.toUnicode().replace("LT Superior", "AGAP Display").replace("LTSuperior", "AGAPDisplay")
    font.flavor = "woff"
    font.save(f"{OUT}/AGAPDisplay-{style}.woff")
    print(style, "characters kept", len(chars), "dropped", dropped)
shutil.copy(f"{SOURCE}/OFL-LT-Superior.txt", f"{OUT}/OFL.txt")
