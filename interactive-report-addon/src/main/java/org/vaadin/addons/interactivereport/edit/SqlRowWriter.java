package org.vaadin.addons.interactivereport.edit;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.vaadin.addons.interactivereport.engine.ReportException;

/**
 * Saves changes to a database table, all in one transaction. A row is only updated or deleted when it still has the
 * values the user saw, so that nobody overwrites the work of somebody else.
 *
 * <pre>{@code
 * SqlRowWriter.table(dataSource, "project_task", "id").columns("project", "status", "cost")
 * }</pre>
 */
public final class SqlRowWriter implements RowWriter {
    private static final Logger LOG = LoggerFactory.getLogger(SqlRowWriter.class);

    private final DataSource dataSource;
    private final String table;
    private final List<String> key;
    /** Report column id to table column. */
    private final Map<String, String> columns = new LinkedHashMap<>();
    private String version;

    private SqlRowWriter(DataSource dataSource, String table, List<String> key) {
        this.dataSource = dataSource;
        this.table = name(table, true);
        this.key = key;
        if (key.isEmpty()) {
            throw new IllegalArgumentException("Name the key columns of " + table);
        }
        key.forEach(k -> columns.put(k, name(k, false)));
    }

    /** @param key the primary key columns, which must also be columns of the report */
    public static SqlRowWriter table(DataSource dataSource, String table, String... key) {
        return new SqlRowWriter(dataSource, table, List.of(key));
    }

    /** Names come from the developer, but a check costs nothing. */
    private static String name(String name, boolean schema) {
        if (!name.matches(schema ? "\\w+(\\.\\w+)?" : "\\w+")) {
            throw new IllegalArgumentException("'" + name + "' is not a valid name");
        }
        return name;
    }

    /** The columns to write, with the same name in the report and the table. Others are never written. */
    public SqlRowWriter columns(String... ids) {
        for (String id : ids) {
            column(id, id);
        }
        return this;
    }

    /** A column with another name in the table. */
    public SqlRowWriter column(String id, String tableColumn) {
        columns.put(id, name(tableColumn, false));
        return this;
    }

    /**
     * A number column of the report and table that goes up with each update. It replaces the comparison of all values,
     * which is needed when the table has columns that cannot be compared, such as a CLOB.
     */
    public SqlRowWriter versionColumn(String id) {
        version = id;
        columns.putIfAbsent(id, name(id, false));
        return this;
    }

    @Override
    public boolean writes(String column) {
        return columns.containsKey(column) && !column.equals(version);
    }

    @Override
    public void save(List<RowChange> changes) {
        try (Connection c = dataSource.getConnection()) {
            boolean auto = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                // Deletes first, so that a new row can take over a unique value.
                for (RowOperation o : List.of(RowOperation.DELETE, RowOperation.UPDATE, RowOperation.ADD)) {
                    for (RowChange change : changes) {
                        if (change.operation() == o) {
                            write(c, change);
                        }
                    }
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(auto);
            }
        } catch (SQLException e) {
            LOG.warn("Saving to {} failed", table, e);
            throw new ReportException("The database could not save the changes.");
        }
    }

    private void write(Connection c, RowChange change) throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder();
        List<String> changed = change.changed().stream().filter(columns::containsKey).filter(x -> !x.equals(version))
                .toList();
        switch (change.operation()) {
            case ADD -> {
                sql.append("insert into ").append(table).append(" (")
                        .append(String.join(", ", changed.stream().map(columns::get).toList())).append(") values (")
                        .append(String.join(", ", changed.stream().map(x -> "?").toList())).append(')');
                changed.forEach(x -> params.add(change.after().get(x)));
            }
            case UPDATE -> {
                if (changed.isEmpty()) {
                    return;
                }
                sql.append("update ").append(table).append(" set ");
                sql.append(String.join(", ", changed.stream().map(x -> columns.get(x) + " = ?").toList()));
                changed.forEach(x -> params.add(change.after().get(x)));
                if (version != null) {
                    sql.append(", ").append(columns.get(version)).append(" = ").append(columns.get(version))
                            .append(" + 1");
                }
                unchanged(sql, params, change);
            }
            case DELETE -> {
                sql.append("delete from ").append(table);
                unchanged(sql, params, change);
            }
        }
        try (PreparedStatement s = c.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                if (params.get(i) == null) {
                    s.setNull(i + 1, Types.VARCHAR);
                } else {
                    s.setObject(i + 1, params.get(i));
                }
            }
            if (s.executeUpdate() == 0) {
                throw new RowWriteException(change, RowWriteException.Reason.CONFLICT);
            }
        } catch (SQLException e) {
            if (e instanceof SQLIntegrityConstraintViolationException
                    || e.getSQLState() != null && (e.getSQLState().startsWith("23") || e.getSQLState().startsWith("22"))) {
                LOG.info("A change to {} was refused: {}", table, e.getMessage());
                throw new RowWriteException(change, RowWriteException.Reason.CONSTRAINT);
            }
            throw e;
        }
    }

    /** where key = … and every other column, or the version, still has the value the user saw */
    private void unchanged(StringBuilder sql, List<Object> params, RowChange change) {
        String separator = " where ";
        for (Map.Entry<String, String> column : columns.entrySet()) {
            if (version != null && !key.contains(column.getKey()) && !column.getKey().equals(version)) {
                continue;
            }
            Object old = change.before().get(column.getKey());
            sql.append(separator).append(column.getValue()).append(old == null ? " is null" : " = ?");
            if (old != null) {
                params.add(old);
            }
            separator = " and ";
        }
    }
}
