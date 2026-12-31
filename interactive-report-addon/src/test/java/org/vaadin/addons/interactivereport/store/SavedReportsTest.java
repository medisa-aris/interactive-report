package org.vaadin.addons.interactivereport.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.store.SavedReport.Kind;

class SavedReportsTest {
    private static final ReportState STATE = ReportState.of(List.of("a", "b")).addFilter(Filter.search("O'Brien"));

    static Stream<ReportStore> stores() {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:reports" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");
        return Stream.of(new InMemoryReportStore(), new JdbcReportStore(ds).createTableIfMissing());
    }

    private static SavedReports as(ReportStore store, String user, boolean developer, boolean publish) {
        return new SavedReports(store, "tasks", new ReportUser(user, developer, publish));
    }

    @ParameterizedTest
    @MethodSource("stores")
    void onlyTheOwnerCanChangeAReport(ReportStore store) {
        SavedReports budi = as(store, "budi", false, true);
        SavedReports citra = as(store, "citra", false, false);
        SavedReport mine = budi.create("Mine", null, Kind.PRIVATE, STATE);
        SavedReport shared = budi.create("Shared", "For all", Kind.PUBLIC, STATE);

        assertEquals(STATE, budi.find(mine.id()).orElseThrow().state());
        assertEquals(List.of("Shared"), citra.list().stream().map(SavedReport::name).toList());
        assertTrue(citra.find(mine.id()).isEmpty());
        assertFalse(citra.canChange(shared));
        assertThrows(ReportException.class, () -> citra.delete(shared.id()));
        assertThrows(ReportException.class, () -> citra.delete(mine.id()));
        assertThrows(ReportException.class,
                () -> citra.update(shared.id(), "Stolen", null, Kind.PRIVATE, STATE));
        budi.delete(shared.id());
        assertTrue(citra.list().isEmpty());
    }

    @ParameterizedTest
    @MethodSource("stores")
    void onlyDevelopersSaveDefaults(ReportStore store) {
        SavedReports user = as(store, "budi", false, false);
        assertThrows(ReportException.class, () -> user.create("P", null, Kind.PRIMARY, STATE));
        assertThrows(ReportException.class, () -> user.create("P", null, Kind.ALTERNATIVE, STATE));
        assertThrows(ReportException.class, () -> user.create("P", null, Kind.PUBLIC, STATE));
        assertThrows(ReportException.class, () -> user.create(" ", null, Kind.PRIVATE, STATE));

        SavedReports ana = as(store, "ana", true, true);
        ana.create("One", null, Kind.PRIMARY, STATE);
        ana.create("Two", null, Kind.PRIMARY, STATE.withRowsPerPage(50));
        assertEquals(1, user.list().stream().filter(r -> r.kind() == Kind.PRIMARY).count());
        assertEquals(50, user.primary().orElseThrow().state().rowsPerPage());
    }

    @ParameterizedTest
    @MethodSource("stores")
    void reportsOfAnotherPageStayApart(ReportStore store) {
        as(store, "budi", false, false).create("Mine", null, Kind.PRIVATE, STATE);
        assertTrue(new SavedReports(store, "orders", new ReportUser("budi", false, false)).list().isEmpty());
    }
}
