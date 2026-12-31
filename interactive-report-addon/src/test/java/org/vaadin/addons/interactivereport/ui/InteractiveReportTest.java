package org.vaadin.addons.interactivereport.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.browserless.BrowserlessTest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.QueryParameters;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.TaskData;
import org.vaadin.addons.interactivereport.engine.memory.ItemsReportSource;
import org.vaadin.addons.interactivereport.model.Aggregate;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ChartSpec;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.ControlBreak;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.GroupBy;
import org.vaadin.addons.interactivereport.model.Highlight;
import org.vaadin.addons.interactivereport.model.Measure;
import org.vaadin.addons.interactivereport.model.Operator;
import org.vaadin.addons.interactivereport.model.Pivot;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.model.ViewMode;
import org.vaadin.addons.interactivereport.store.InMemoryReportStore;
import org.vaadin.addons.interactivereport.store.ReportStore;
import org.vaadin.addons.interactivereport.store.ReportUser;

class InteractiveReportTest extends BrowserlessTest {
    private InteractiveReport report;

    @BeforeEach
    void open() {
        UI.getCurrent().setLocale(Locale.ENGLISH);
        report = new InteractiveReport(TaskData.items());
    }

    private void show() {
        UI.getCurrent().add(report);
        roundTrip();
    }

    private Grid<?> grid() {
        return find(Grid.class, report).single();
    }

    private int lines() {
        return (int) grid().getListDataView().getItems().count();
    }

    private void menu(String... path) {
        new com.vaadin.flow.component.menubar.MenuBarTester<>(find(MenuBar.class, report).single()).clickItem(path[0],
                java.util.Arrays.copyOfRange(path, 1, path.length));
        roundTrip();
    }

    private void press(String text) {
        test(find(Button.class, find(Dialog.class).single()).withText(text).single()).click();
        roundTrip();
    }

    private void search(String text) {
        find(TextField.class, report).first().setValue(text);
        test(find(Button.class, report).withText("Go").single()).click();
    }

    private boolean shows(String text) {
        return find(Span.class, report).all().stream().anyMatch(s -> s.isVisible() && s.getText().contains(text));
    }

    @Test
    void searchAddsAFilterThatCanBeSwitchedOffAndRemoved() {
        show();
        assertEquals(15, lines());
        assertTrue(shows("1 - 15 of 200"));
        search("tracker");
        long found = TaskData.TASKS.stream().filter(t -> t.project().equals("Bug Tracker")).count();
        assertTrue(shows("1 - 15 of " + found));
        find(Checkbox.class, report).single().setValue(false);
        assertTrue(shows("1 - 15 of 200"));
        test(find(Button.class, report).withAriaLabelContaining("Remove").single()).click();
        assertTrue(report.getState().filters().isEmpty());
    }

    @Test
    void pagesForwardAndBack() {
        show();
        test(find(Button.class, report).withAriaLabel("Next page").single()).click();
        assertTrue(shows("16 - 30 of 200"));
        test(find(Button.class, report).withAriaLabel("Previous page").single()).click();
        assertTrue(shows("1 - 15 of 200"));
    }

    @Test
    void anImpossibleFilterKeepsTheOldState() {
        show();
        ReportState before = report.getState();
        menu("Actions", "Filter");
        test(find(com.vaadin.flow.component.tabs.TabSheet.class).single()).select("Row");
        roundTrip();
        find(TextArea.class).single().setValue("A = ");
        press("Apply");
        assertTrue(find(Dialog.class).single().isOpened());
        assertEquals(before, report.getState());
        find(TextArea.class).single().setValue("A <= 3");
        press("Apply");
        assertFalse(find(Dialog.class).exists());
        assertEquals(3, lines());
    }

    @Test
    void breaksShowHeadingsAndTotals() {
        report.setState(TaskData.items().initialState().withBreaks(List.of(new ControlBreak("project", true)))
                .withAggregates(List.of(new Aggregate(AggregateFunction.SUM, "cost"),
                        new Aggregate(AggregateFunction.AVG, "cost"))).withRowsPerPage(1000));
        show();
        // 5 headings + 200 rows + 2 totals per project, then a heading and 2 grand totals
        assertEquals(5 + 200 + 10 + 3, lines());
        assertTrue(grid().getColumns().stream().noneMatch(c -> Objects.equals(c.getKey(), "project")));
    }

    @Test
    void everyActionsDialogOpens() {
        ReportStore store = new InMemoryReportStore();
        report.setReportStore(store, new ReportUser("ana", true, true));
        show();
        for (String[] path : new String[][] {{"Columns"}, {"Filter"}, {"Data", "Sort"}, {"Data", "Aggregate"},
            {"Data", "Compute"}, {"Format", "Control Break"}, {"Format", "Highlight"}, {"Chart"}, {"Group By"},
            {"Pivot"}, {"Report", "Save Report"}, {"Download"}, {"Help"}}) {
            List<String> full = new ArrayList<>(List.of("Actions"));
            full.addAll(List.of(path));
            menu(full.toArray(String[]::new));
            Dialog d = find(Dialog.class).single();
            assertTrue(d.isOpened(), String.join(" > ", path));
            d.close();
            roundTrip();
        }
    }

    @Test
    void savesAndOpensReports() {
        report.setReportStore(new InMemoryReportStore(), new ReportUser("budi", false, false));
        show();
        search("Closed");
        menu("Actions", "Report", "Save Report");
        find(TextField.class, find(Dialog.class).single()).first().setValue("Closed tasks");
        press("Apply");
        assertTrue(find(Button.class, report).withTextContaining("Closed tasks").exists());
        search("Bug");
        assertEquals(2, report.getState().filters().size());
        menu("Actions", "Report", "Reset");
        assertEquals(1, report.getState().filters().size());
    }

    @Test
    void showsTheOtherViews() {
        Measure m = new Measure(AggregateFunction.SUM, "cost", "Total", null, true);
        ReportState s = TaskData.items().initialState();
        report.setState(s.withGroupBy(new GroupBy(List.of("project"), List.of(m), List.of()))
                .withPivot(new Pivot(List.of("status"), List.of("project"), List.of(m), List.of()))
                .withChart(new ChartSpec(ChartSpec.Type.BAR, "project", null, "cost", null, AggregateFunction.SUM,
                        ChartSpec.Order.DEFAULT, false)).withView(ViewMode.GROUP_BY));
        show();
        assertEquals(5, lines());
        test(find(Button.class, report).withAriaLabel("View pivot").single()).click();
        assertEquals(5, lines());
        test(find(Button.class, report).withAriaLabel("View chart").single()).click();
        assertFalse(find(Grid.class, report).exists());
        test(find(Button.class, report).withAriaLabel("View report").single()).click();
        assertEquals(15, lines());
    }

    @Test
    void offersOnlyWhatIsSwitchedOn() {
        report.disable(Feature.SEARCH, Feature.PIVOT, Feature.ACTIONS_MENU).setRowLinkVisible(false);
        show();
        assertFalse(find(TextField.class, report).exists());
        assertTrue(find(MenuBar.class, report).all().stream().allMatch(b -> b.getItems().isEmpty()));
        assertEquals("id", grid().getColumns().getFirst().getKey());
    }

    @Test
    void filtersFromTheAddressAreLimitedToListedColumns() {
        report.setUrlFilters(QueryParameters.fromString("IR_STATUS=Open&IRGT_COST=100"), "status");
        show();
        assertEquals(List.of(Condition.of("status", Operator.EQ, "Open")),
                report.getState().filters().stream().map(Filter::condition).toList());
    }

    @Test
    void highlightColoursReachTheStyleSheet() {
        Highlight h = new Highlight(null, 10, "x", true, "#112233", "#ffffff",
                Condition.of("status", Operator.EQ, "Open"), true);
        report.setState(TaskData.items().initialState().putHighlight(h));
        show();
        String id = report.getState().highlights().getFirst().id();
        String html = report.getElement().getOuterHTML();
        assertTrue(html.contains("::part(hl-" + id + "){background:#112233;color:#ffffff;}"), "style is missing");
    }

    @Test
    void flashbackAsksForOlderDataAndOtherwiseForNow() {
        List<Instant> asked = new ArrayList<>();
        report = new InteractiveReport(new ReportDefinition("t", "T", ItemsReportSource.withHistory(
                TaskData.Task.class, asOf -> {
                    asked.add(Objects.requireNonNull(asOf));
                    return TaskData.TASKS;
                })));
        show();
        assertTrue(asked.getLast().isAfter(Instant.now().minusSeconds(60)));
        report.setState(report.getState().withFlashback(30));
        assertTrue(asked.getLast().isBefore(Instant.now().minusSeconds(29 * 60)));
    }
}
