package org.vaadin.addons.interactivereport.store;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.store.SavedReport.Kind;

/** Saved reports of one report as seen by one user. Enforces who may see and change what. */
public final class SavedReports {
    private final ReportStore store;
    private final String reportKey;
    private final ReportUser user;

    public SavedReports(ReportStore store, String reportKey, ReportUser user) {
        this.store = store;
        this.reportKey = reportKey;
        this.user = user;
    }

    public ReportUser user() {
        return user;
    }

    /** Reports the user may open: defaults, public ones and their own, in display order. */
    public List<SavedReport> list() {
        return store.findAll(reportKey).stream().filter(this::canOpen)
                .sorted(Comparator.comparing(SavedReport::kind).thenComparing(SavedReport::name,
                        String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public Optional<SavedReport> primary() {
        return store.findAll(reportKey).stream().filter(r -> r.kind() == Kind.PRIMARY).findFirst();
    }

    /** Finds a report the user may open. */
    public Optional<SavedReport> find(String id) {
        return store.find(id).filter(r -> r.reportKey().equals(reportKey) && canOpen(r));
    }

    private boolean canOpen(SavedReport r) {
        return r.kind() != Kind.PRIVATE || r.owner().equals(user.id());
    }

    /** Only the owner may change a report; defaults may be changed by any developer. */
    public boolean canChange(SavedReport r) {
        return r.kind().isDefault() ? user.developer() : r.owner().equals(user.id());
    }

    /** Saves a new named report. A report of the same user with the same name is replaced. */
    public SavedReport create(String name, String description, Kind kind, ReportState state) {
        checkKind(kind);
        String clean = checkName(name);
        Optional<SavedReport> existing = store.findAll(reportKey).stream().filter(r -> kind == Kind.PRIMARY
                ? r.kind() == Kind.PRIMARY
                : r.name().equalsIgnoreCase(clean) && r.kind().isDefault() == kind.isDefault() && canChange(r)
                        && r.kind() != Kind.PRIMARY)
                .findFirst();
        return store.save(existing.map(r -> r.renamed(clean, description, kind).withState(state))
                .orElseGet(() -> new SavedReport(null, reportKey, user.id(), clean, description, kind, state, null)));
    }

    public SavedReport update(String id, String name, String description, Kind kind, ReportState state) {
        SavedReport current = changeable(id);
        checkKind(kind);
        return store.save(current.renamed(checkName(name), description, kind).withState(state));
    }

    public void delete(String id) {
        store.delete(changeable(id).id());
    }

    private SavedReport changeable(String id) {
        SavedReport r = find(id).orElseThrow(() -> new ReportException("This report no longer exists"));
        if (!canChange(r)) {
            throw new ReportException("Only the owner can change this report");
        }
        return r;
    }

    private void checkKind(Kind kind) {
        if (kind.isDefault() && !user.developer()) {
            throw new ReportException("Only developers can save default reports");
        }
        if (kind == Kind.PUBLIC && !user.publicReports()) {
            throw new ReportException("You are not allowed to save public reports");
        }
    }

    private static String checkName(String name) {
        if (name == null || name.isBlank() || name.length() > 200) {
            throw new ReportException("Enter a name of at most 200 characters");
        }
        return name.strip();
    }
}
