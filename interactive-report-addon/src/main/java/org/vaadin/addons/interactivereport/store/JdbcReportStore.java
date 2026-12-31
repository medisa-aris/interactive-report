package org.vaadin.addons.interactivereport.store;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.vaadin.addons.interactivereport.model.ReportState;

/**
 * Stores saved reports in the table {@code ir_saved_report}:
 *
 * <pre>{@code
 * create table ir_saved_report (
 *   id varchar(36) primary key, report_key varchar(100) not null, owner varchar(200) not null,
 *   name varchar(200) not null, description varchar(1000), kind varchar(20) not null,
 *   state clob not null, changed timestamp not null)
 * }</pre>
 */
public final class JdbcReportStore implements ReportStore {
    private static final String COLUMNS = "id, report_key, owner, name, description, kind, state, changed";
    private final DataSource dataSource;

    public JdbcReportStore(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Creates the table when it is missing (H2). On Oracle, run the statement above once. */
    public JdbcReportStore createTableIfMissing() {
        run("""
                create table if not exists ir_saved_report (
                  id varchar(36) primary key, report_key varchar(100) not null, owner varchar(200) not null,
                  name varchar(200) not null, description varchar(1000), kind varchar(20) not null,
                  state clob not null, changed timestamp not null)""");
        return this;
    }

    @Override
    public List<SavedReport> findAll(String reportKey) {
        return query("report_key", reportKey);
    }

    @Override
    public Optional<SavedReport> find(String id) {
        return query("id", id).stream().findFirst();
    }

    private List<SavedReport> query(String column, String value) {
        try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement(
                "select " + COLUMNS + " from ir_saved_report where " + column + " = ?")) {
            s.setString(1, value);
            List<SavedReport> result = new ArrayList<>();
            try (ResultSet rs = s.executeQuery()) {
                while (rs.next()) {
                    result.add(new SavedReport(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), SavedReport.Kind.valueOf(rs.getString(6)),
                            ReportState.fromJson(rs.getString(7)), rs.getTimestamp(8).toInstant()));
                }
            }
            return result;
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot read saved reports", e);
        }
    }

    @Override
    public SavedReport save(SavedReport r) {
        Instant now = Instant.now();
        String json = r.state().toJson();
        String id = r.id();
        if (id == null) {
            id = UUID.randomUUID().toString();
            run("insert into ir_saved_report (" + COLUMNS + ") values (?, ?, ?, ?, ?, ?, ?, ?)", id, r.reportKey(),
                    r.owner(), r.name(), r.description(), r.kind().name(), json, Timestamp.from(now));
        } else {
            run("update ir_saved_report set name = ?, description = ?, kind = ?, state = ?, changed = ? where id = ?",
                    r.name(), r.description(), r.kind().name(), json, Timestamp.from(now), id);
        }
        return new SavedReport(id, r.reportKey(), r.owner(), r.name(), r.description(), r.kind(), r.state(), now);
    }

    @Override
    public void delete(String id) {
        run("delete from ir_saved_report where id = ?", id);
    }

    private void run(String sql, Object... params) {
        try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                if (params[i] instanceof Timestamp t) {
                    s.setTimestamp(i + 1, t);
                } else {
                    s.setString(i + 1, (String) params[i]);
                }
            }
            s.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot store the report", e);
        }
    }
}
