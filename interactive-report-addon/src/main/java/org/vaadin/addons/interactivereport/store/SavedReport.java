package org.vaadin.addons.interactivereport.store;

import java.time.Instant;
import org.vaadin.addons.interactivereport.model.ReportState;

/**
 * A saved report.
 *
 * @param id        assigned by the store
 * @param reportKey key of the report definition
 * @param owner     id of the user who saved it
 */
public record SavedReport(String id, String reportKey, String owner, String name, String description, Kind kind,
        ReportState state, Instant changed) {

    /** PRIMARY and ALTERNATIVE are defaults made by developers for everyone; PUBLIC and PRIVATE belong to a user. */
    public enum Kind {
        PRIMARY, ALTERNATIVE, PUBLIC, PRIVATE;

        public boolean isDefault() {
            return this == PRIMARY || this == ALTERNATIVE;
        }
    }

    public SavedReport withState(ReportState value) {
        return new SavedReport(id, reportKey, owner, name, description, kind, value, changed);
    }

    public SavedReport renamed(String newName, String newDescription, Kind newKind) {
        return new SavedReport(id, reportKey, owner, newName, newDescription, newKind, state, changed);
    }
}
