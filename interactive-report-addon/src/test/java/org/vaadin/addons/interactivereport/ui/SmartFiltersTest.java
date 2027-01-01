package org.vaadin.addons.interactivereport.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.browserless.BrowserlessTest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.vaadin.addons.interactivereport.engine.ReportDefinition;
import org.vaadin.addons.interactivereport.engine.TaskData;
import org.vaadin.addons.interactivereport.filter.SmartFilterState;

class SmartFiltersTest extends BrowserlessTest {
    private InteractiveReport report;
    private SmartFilters filters;

    @BeforeEach
    void locale() {
        UI.getCurrent().setLocale(Locale.ENGLISH);
    }

    private void show(boolean sql) {
        ReportDefinition definition = sql ? TaskData.sql() : TaskData.items();
        report = new InteractiveReport(definition).setToolbarVisible(false);
        filters = new SmartFilters(definition, "status", "project", "budget", "startdate").connect(report);
        UI.getCurrent().add(filters, report);
        roundTrip();
        filters.showSuggestions();
    }

    private boolean shows(String text) {
        if (report.showTotal != null) {
            report.showTotal.run();
        }
        return find(Span.class, report).all().stream().anyMatch(s -> s.isVisible() && s.getText().contains(text));
    }

    private static long open() {
        return TaskData.TASKS.stream().filter(t -> "Open".equals(t.status())).count();
    }

    private List<String> chips() {
        return find(Button.class, filters).all().stream().map(b -> b.getElement().getAttribute("aria-label"))
                .filter(l -> l != null && l.endsWith("rows")).toList();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aChipFiltersTheReport(boolean sql) {
        show(sql);
        String chip = chips().stream().filter(c -> c.startsWith("Status")).findFirst().orElseThrow();
        long count = Long.parseLong(chip.replaceAll(".*, (\\d+) rows", "$1"));
        test(find(Button.class, filters).withAriaLabel(chip).single()).click();
        assertTrue(shows("of " + count), chip);
        assertEquals(1, filters.getState().selected("status").size());
        filters.showSuggestions();
        assertTrue(chips().stream().noneMatch(c -> c.startsWith("Status")));
        test(find(Button.class, filters).withAriaLabel("Clear all filters").single()).click();
        assertTrue(shows("of 200"));
    }

    @Test
    void stateCanBeSetAndUnknownColumnsAreLeftOut() {
        show(false);
        filters.setState(new SmartFilterState(List.of(), Map.of("status", List.of("=Open"), "secret",
                List.of("=1"))));
        assertTrue(shows("of " + open()));
        assertEquals(Map.of("status", List.of("=Open")), filters.getState().selected());
    }

    @Test
    void aBrokenFilterChangesNothing() {
        show(false);
        filters.setState(new SmartFilterState(List.of(), Map.of("budget", List.of("nonsense"))));
        assertTrue(filters.getState().isEmpty());
        assertTrue(shows("of 200"));
    }

    @Test
    void filtersStayOutOfTheReportSettings() {
        show(false);
        filters.setState(SmartFilterState.EMPTY.withText("tracker"));
        assertTrue(report.getState().filters().isEmpty());
        assertFalse(shows("of 200"));
    }

    @Test
    void columnsAndRangesAreChecked() {
        show(false);
        assertThrows(IllegalArgumentException.class, () -> filters.filter("cost"));
        assertThrows(IllegalStateException.class, () -> filters.filter("status").ranges(1));
    }
}
