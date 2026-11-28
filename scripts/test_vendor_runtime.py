"""Validate the bundled Vue runtime used by third-party widgets."""

from pathlib import Path
import unittest
from playwright.sync_api import sync_playwright


class VendorRuntimeTest(unittest.TestCase):
    def test_vue3_runtime_mounts_and_escapes_text(self):
        runtime = (
            Path(__file__).resolve().parents[1]
            / "maps-flexible-kanban-viewer/public/widget-runtime/vue3.js"
        )
        with sync_playwright() as playwright:
            browser = playwright.chromium.launch(headless=True)
            try:
                page = browser.new_page()
                page.set_content('<main id="app"></main>')
                page.add_script_tag(path=str(runtime))
                self.assertEqual(page.evaluate("Vue3.version"), "3.5.46")
                page.evaluate(
                    """() => { window.app = Vue3.createApp({render: () => Vue3.h('p', '<script>unsafe</script>')}); app.mount('#app'); }"""
                )
                self.assertEqual(page.locator("#app p").inner_text(), "<script>unsafe</script>")
                self.assertEqual(page.locator("#app script").count(), 0)
                page.evaluate("app.unmount()")
                self.assertEqual(page.locator("#app").inner_html(), "")
            finally:
                browser.close()


if __name__ == "__main__":
    unittest.main(verbosity=2)
