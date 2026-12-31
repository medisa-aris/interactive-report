package org.vaadin.addons.interactivereport.store;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps saved reports until the application stops. */
public final class InMemoryReportStore implements ReportStore {
    private final Map<String, SavedReport> reports = new ConcurrentHashMap<>();

    @Override
    public List<SavedReport> findAll(String reportKey) {
        return reports.values().stream().filter(r -> r.reportKey().equals(reportKey)).toList();
    }

    @Override
    public Optional<SavedReport> find(String id) {
        return Optional.ofNullable(reports.get(id));
    }

    @Override
    public SavedReport save(SavedReport r) {
        String id = r.id() == null ? UUID.randomUUID().toString() : r.id();
        SavedReport stored = new SavedReport(id, r.reportKey(), r.owner(), r.name(), r.description(), r.kind(),
                r.state(), Instant.now());
        reports.put(id, stored);
        return stored;
    }

    @Override
    public void delete(String id) {
        reports.remove(id);
    }
}
