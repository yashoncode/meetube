import unittest

import telegram_release as tr

NOTES = """> **Offline**<br>

### ✨ Highlights

- **Offline mode:** works offline.
- **Tap the seekbar to jump** there.

### New

- a
- b

### Thanks

- c
"""


class TelegramReleaseTest(unittest.TestCase):
    def test_titles_and_count(self):
        self.assertEqual(tr.summary(NOTES), (["Offline mode", "Tap the seekbar to jump"], 2))

    def test_always_fits(self):
        notes = "### Highlights\n" + "".join(f"- **{'x' * 600} {i}:** y\n" for i in range(20))
        text = tr.message("v1.0.0", "1.0.0 Big", "o/r", notes)
        self.assertLessEqual(len(text), tr.LIMIT)
        self.assertIn("more fixes and changes", text)
        self.assertIn("Thank you", text)


if __name__ == "__main__":
    unittest.main()
