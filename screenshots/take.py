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
            page.locator(".ir-toolbar, .ir-smart").first.wait_for()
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

        page = open_page("orders")
        page.wait_for_timeout(1500)
        shot(page, "11-sql-report")
        page = open_page()
        page.get_by_role("button", name="View detail").click()
        shot(page, "14-detail")
        shot(open_page(color_scheme="dark"), "12-dark")
        shot(open_page(viewport={"width": 390, "height": 800}), "13-phone")

        # The grid, with changes that are never saved.
        def rows(page):
            return page.locator("vaadin-grid-cell-content")

        def edit(page, text, value):
            rows(page).get_by_text(text, exact=True).first.dblclick()
            page.wait_for_timeout(600)
            page.keyboard.press("Control+A")
            page.keyboard.type(value)

        def row_menu(page, number, text=None):
            page.locator("vaadin-grid .ir-link").nth(number).click()
            page.wait_for_timeout(500)
            if text:
                page.locator("[role=menuitem]:visible").filter(has_text=text).last.click()
                page.wait_for_timeout(500)

        page = open_page("order-grid")
        page.wait_for_timeout(1500)
        edit(page, "Customer 051", "Customer 777")
        shot(page, "15-grid-edit")
        page.keyboard.press("Escape")
        page.wait_for_timeout(400)
        edit(page, "Customer 101", " ")
        page.keyboard.press("Escape")
        page.wait_for_timeout(400)
        row_menu(page, 5, "Delete")
        shot(page, "16-grid-changes")
        row_menu(page, 2)
        shot(page, "17-grid-row-menu")
        page.locator("[role=menuitem]:visible").filter(has_text="Single Row").last.click()
        page.wait_for_timeout(500)
        shot(page, "18-grid-single-row")

        page = open_page("smart-filters")
        chips = page.locator(".ir-smart-suggestions:not(.ir-busy) vaadin-button")
        chips.first.wait_for()
        shot(page, "19-smart-filters")
        chips.filter(has_text="City").click()
        page.wait_for_timeout(2500)
        page.locator(".ir-smart-input input").fill("co")
        page.wait_for_timeout(2000)
        shot(page, "20-smart-typing")
        page.locator(".ir-smart-input input").fill("")
        page.wait_for_timeout(900)
        page.keyboard.press("Escape")
        page.wait_for_timeout(500)
        page.locator(".ir-smart-token vaadin-button").first.click()
        page.wait_for_timeout(1500)
        shot(page, "21-smart-values")
        browser.close()


if __name__ == "__main__":
    main()
