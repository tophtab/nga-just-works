import unittest
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[4]
MAIN = ROOT / "nga_phone_base_3.0/src/main"
EDITOR = MAIN / "java/sp/phone/view/editor/PostFormatSpans.java"
FRAGMENT = MAIN / "java/sp/phone/ui/fragment/TopicPostFragment.java"
LIGHT = MAIN / "res/values/colors_miuix_editor_quotes.xml"
DARK = MAIN / "res/values-night/colors_miuix_editor_quotes.xml"
READER_LIGHT = ROOT / "lib_core/src/main/assets/html/style_miuix_light.css"
READER_DARK = ROOT / "lib_core/src/main/assets/html/style_miuix_dark.css"


class QuoteCardContractTest(unittest.TestCase):
    def test_metadata_tokens_and_white_chip_contrast_match_reader(self):
        # Parse only trusted checked-in resources, never network/user XML.
        def colors(path):
            return {node.attrib["name"]: (node.text or "").strip().lower() for node in ET.parse(path).getroot().findall("color")}
        def luminance(color):
            channels = [int(color[-6:][i:i+2], 16) / 255 for i in (0, 2, 4)]
            linear = [v / 12.92 if v <= .04045 else ((v + .055) / 1.055) ** 2.4 for v in channels]
            return sum(a*b for a, b in zip(linear, (.2126, .7152, .0722)))
        def contrast(a, b):
            x, y = sorted((luminance(a), luminance(b)))
            return (y + .05) / (x + .05)
        for path, time, author, link, prose in ((LIGHT, "#ff616161", "#ff000000", "#ff0962d9", "#ff000000"),
                                                (DARK, "#ffb6b6b6", "#ffe6e6e6", "#ff86b8ff", "#ffcfcfcf")):
            tokens = colors(path)
            self.assertEqual(time, tokens["miuix_quote_meta"])
            self.assertEqual(author, tokens["miuix_quote_author"])
            self.assertEqual(link, tokens["miuix_quote_link"])
            self.assertEqual("#ff0962d9", tokens["miuix_quote_chip_link"])
            self.assertGreaterEqual(contrast(tokens["miuix_quote_chip_link"], "#ffffffff"), 4.5)
            for fill in (tokens["miuix_quote"], tokens["miuix_quote_nested"]):
                self.assertGreaterEqual(contrast(prose, fill), 4.5)
                self.assertGreaterEqual(contrast(time, fill), 4.5)

    def test_visual_quote_cards_are_miuix_only_and_keep_classic_quote_span(self):
        editor = EDITOR.read_text()
        fragment = FRAGMENT.read_text()
        self.assertIn("miuixQuoteCards", editor)
        self.assertIn("QuoteCardSpan", editor)
        self.assertIn("new QuoteSpan(accent)", editor)
        self.assertIn("new PostFormatSpans(mMiuixEditor)", fragment)

    def test_editor_card_and_nested_fills_match_reader_styles(self):
        light = LIGHT.read_text()
        dark = DARK.read_text()
        reader_light = READER_LIGHT.read_text()
        reader_dark = READER_DARK.read_text()
        self.assertIn('name="miuix_quote"', light)
        self.assertIn('name="miuix_quote_nested"', light)
        self.assertIn('name="miuix_quote"', dark)
        self.assertIn('name="miuix_quote_nested"', dark)
        for color in ("#FFF0F0F0", "#FFE3E3E3"):
            self.assertIn(color, light)
            self.assertIn(color.lower().replace("#ff", "#"), reader_light.lower())
        for color in ("#FF2D2D2D", "#FF383838"):
            self.assertIn(color, dark)
            self.assertIn(color.lower().replace("#ff", "#"), reader_dark.lower())

    def test_header_is_styled_in_place_and_does_not_rewrite_source(self):
        editor = EDITOR.read_text()
        self.assertIn("ReplacementSpan", editor)
        self.assertIn('"发表者"', editor)
        self.assertIn('"回复"', editor)
        self.assertIn("post-meta-time", editor)
        # Visual styling is added to Editable ranges; canonical BBCode stays model-owned.
        self.assertIn("metadataSpans", editor)
        self.assertNotIn("body.replace(", editor)

    def test_quote_cards_have_nested_inset_and_wrap_long_quotes(self):
        editor = (MAIN / "java/sp/phone/view/editor/QuoteCardSpan.java").read_text()
        self.assertIn("LeadingMarginSpan", editor)
        self.assertIn("LineBackgroundSpan", editor)
        self.assertIn("depth", editor)
        # Per-line drawing follows wrapped and multiline text without a fixed-height card.
        self.assertIn("drawBackground", editor)
        self.assertNotIn("getText().toString()", editor)


if __name__ == "__main__":
    unittest.main()
