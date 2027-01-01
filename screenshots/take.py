"""Takes the pictures for the README from the running demo (http://localhost:8080).

Needs: pip install playwright && playwright install chromium
"""
from pathlib import Path

from playwright.sync_api import sync_playwright

OUT = Path(__file__).parent
URL = "http://localhost:8080/"


def main():
    with sync_playwright() as p:
        browser = p.chromium.launch()

        def open_page(path="", **options):
            options.setdefault("viewport", {"width": 1280, "height": 800})
            page = browser.new_context(locale="en-US", **options).new_page()
            page.goto(URL + path)
            page.locator(".ir-toolbar").wait_for()
            page.wait_for_timeout(700)
            return page

        def shot(page, name):
            page.mouse.move(5, 790)
            page.wait_for_timeout(500)
            page.screenshot(path=OUT / f"{name}.png")

        def menu(page, *path):
            page.locator(".ir-toolbar vaadin-menu-bar vaadin-menu-bar-button").first.click()
            for text in path:
                page.locator("vaadin-menu-bar-item[role=menuitem]").filter(has_text=text).last.click()
                page.wait_for_timeout(250)
            page.wait_for_timeout(400)

        def dialog(page):
            return page.locator("vaadin-dialog[opened]")

        def fill(page, box, value):
            box.click()
            box.fill(value)
            page.wait_for_timeout(350)
            page.keyboard.press("Enter")
            page.wait_for_timeout(250)

        def combo(page, label, value):
            fill(page, dialog(page).get_by_role("combobox", name=label).last, value)

        def apply(page):
            dialog(page).get_by_role("button", name="Apply").click()
            page.wait_for_timeout(800)

        page = open_page()
        shot(page, "01-report")
        page.get_by_role("button", name="Status", exact=True).click()
        page.wait_for_timeout(600)
        page.screenshot(path=OUT / "02-column-menu.png")
        page.keyboard.press("Escape")
        page.locator(".ir-toolbar vaadin-menu-bar vaadin-menu-bar-button").first.click()
        page.wait_for_timeout(500)
        page.screenshot(path=OUT / "03-actions-menu.png")
        page.keyboard.press("Escape")

        # A report with a filter, highlight, computed column, break and totals.
        menu(page, "Filter")
        dialog(page).get_by_role("tab", name="Row").click()
        page.wait_for_timeout(300)
        dialog(page).get_by_label("Name").fill("Expensive or late")
        dialog(page).locator("textarea").fill("H > 3000 OR (F != 'Closed' AND E < SYSDATE)")
        shot(page, "04-filter")
        apply(page)
        menu(page, "Format", "Highlight")
        combo(page, "Column", "Status")
        combo(page, "Expression", "On-Hold")
        shot(page, "05-highlight")
        apply(page)
        menu(page, "Data", "Compute")
        dialog(page).get_by_label("Column label").fill("Budget left")
        dialog(page).locator("textarea").fill("I - H")
        apply(page)
        menu(page, "Data", "Aggregate")
        combo(page, "Column", "Cost")
        apply(page)
        menu(page, "Format", "Control Break")
        fill(page, dialog(page).get_by_role("combobox").first, "Project")
        apply(page)
        shot(page, "06-control-break")

        menu(page, "Chart")
        combo(page, "Label", "Project")
        apply(page)
        shot(page, "07-chart")
        menu(page, "Group By")
        fill(page, dialog(page).get_by_role("combobox").first, "Project")
        combo(page, "Column", "Budget")
        dialog(page).get_by_text("Show total").click()
        apply(page)
        shot(page, "08-group-by")
        menu(page, "Pivot")
        fill(page, dialog(page).get_by_role("combobox").nth(0), "Status")
        fill(page, dialog(page).get_by_role("combobox").nth(1), "Project")
        combo(page, "Column", "Cost")
        dialog(page).get_by_text("Show total").click()
        apply(page)
        shot(page, "09-pivot")
        menu(page, "Download")
        shot(page, "10-download")

        shot(open_page("orders"), "11-sql-report")
        page = open_page()
        page.get_by_role("button", name="View detail").click()
        shot(page, "14-detail")
        shot(open_page(color_scheme="dark"), "12-dark")
        shot(open_page(viewport={"width": 390, "height": 800}), "13-phone")
        browser.close()


if __name__ == "__main__":
    main()
