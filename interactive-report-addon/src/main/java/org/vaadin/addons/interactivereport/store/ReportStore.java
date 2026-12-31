package org.vaadin.addons.interactivereport.store;

import java.util.List;
import java.util.Optional;

/** Persistence for saved reports. Access rules live in {@link SavedReports}, not here. */
public interface ReportStore {

    /** All saved reports of a report definition, of every user. */
    List<SavedReport> findAll(String reportKey);

    Optional<SavedReport> find(String id);

    /** Inserts when the id is null, updates otherwise. Returns the stored report with its id. */
    SavedReport save(SavedReport report);

    void delete(String id);
}
