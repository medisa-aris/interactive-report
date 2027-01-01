package org.vaadin.addons.interactivereport.engine.jdbc;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.vaadin.addons.interactivereport.engine.Measurement;
import org.vaadin.addons.interactivereport.engine.ReportDataSource;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.engine.ReportQuery;
import org.vaadin.addons.interactivereport.engine.SourceColumn;
import org.vaadin.addons.interactivereport.engine.expr.Expr;
import org.vaadin.addons.interactivereport.model.AggregateFunction;
import org.vaadin.addons.interactivereport.model.ColumnType;
import org.vaadin.addons.interactivereport.model.ReportRow;
import org.vaadin.addons.interactivereport.model.Sort;

/**
 * Reports on the result of a SQL query. Filtering, sorting, paging and aggregation are done by the database.
 *
 * <p>The query is written by the developer and may contain named parameters such as {@code :dept_id}. If it uses
 * {@code :as_of}, a timestamp, the report offers flashback:
 *
 * <pre>{@code
 * select id, status from orders_history where valid_from <= :as_of and valid_to > :as_of   -- any database
 * select id, status from orders as of timestamp :as_of                                     -- Oracle
 * }</pre>
 */
public final class SqlReportSource implements ReportDataSource {
    private static final Logger LOG = LoggerFactory.getLogger(SqlReportSource.class);
    private static final String AS_OF = "as_of";
    private static final int TIMEOUT_SECONDS = 60;
    /** java.sql.Types.DECFLOAT, which Java 21 does not have yet. */
    private static final int DECFLOAT = 2015;

    private final DataSource dataSource;
    private final SqlDialect dialect;
    private final String sql;
    private final List<String> paramNames = new ArrayList<>();
    private final Map<String, Object> paramValues;
    private boolean parallel = true;
    /** Column id to the quoted name in the query. */
    private final Map<String, String> names = new LinkedHashMap<>();
    private final Map<String, ColumnType> types = new LinkedHashMap<>();

    private SqlReportSource(DataSource dataSource, String sql, Map<String, ?> params, SqlDialect dialect) {
        this.dataSource = dataSource;
        this.paramValues = new HashMap<>(params);
        this.sql = parseParameters(sql.strip().replaceAll(";$", ""));
        for (String name : paramNames) {
            if (!name.equals(AS_OF) && !paramValues.containsKey(name)) {
                throw new IllegalArgumentException("No value for parameter :" + name);
            }
        }
        try (Connection c = dataSource.getConnection()) {
            this.dialect = dialect != null ? dialect : SqlDialect.detect(c);
            describe(c);
        } catch (SQLException e) {
            throw new IllegalArgumentException("The report query cannot be used: " + e.getMessage(), e);
        }
    }

    public static SqlReportSource of(DataSource dataSource, String sql) {
        return of(dataSource, sql, Map.of());
    }

    /** @param params values for the named parameters in the query */
    public static SqlReportSource of(DataSource dataSource, String sql, Map<String, ?> params) {
        return new SqlReportSource(dataSource, sql, params, null);
    }

    /** Replaces :name by ? outside quotes and comments. */
    private String parseParameters(String text) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            int end = i + 1;
            if (c == '\'' || c == '"') {
                end = after(text, String.valueOf(c), i + 1);
            } else if (text.startsWith("--", i)) {
                end = after(text, "\n", i);
            } else if (text.startsWith("/*", i)) {
                end = after(text, "*/", i + 2);
            } else if (c == ':' && end < text.length() && Character.isLetter(text.charAt(end))
                    && (i == 0 || text.charAt(i - 1) != ':')) {
                while (end < text.length() && Character.isJavaIdentifierPart(text.charAt(end))) {
                    end++;
                }
                paramNames.add(text.substring(i + 1, end).toLowerCase(Locale.ROOT));
                out.append('?');
                i = end;
                continue;
            }
            out.append(text, i, end);
            i = end;
        }
        return out.toString();
    }

    private static int after(String text, String token, int from) {
        int at = text.indexOf(token, from);
        return at < 0 ? text.length() : at + token.length();
    }

    private void describe(Connection c) throws SQLException {
        try (PreparedStatement s = c.prepareStatement("select * from (" + sql + "\n) src where 1 = 0")) {
            bind(s, sourceParams(null));
            try (ResultSet rs = s.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    String label = meta.getColumnLabel(i);
                    String id = label.toLowerCase(Locale.ROOT);
                    if (names.put(id, '"' + label.replace("\"", "\"\"") + '"') != null) {
                        throw new SQLException("Duplicate column " + label);
                    }
                    types.put(id, type(meta, i));
                }
            }
        }
    }

    private ColumnType type(ResultSetMetaData meta, int i) throws SQLException {
        return switch (meta.getColumnType(i)) {
            case Types.DATE -> ColumnType.DATE;
            // An Oracle DATE has a time part and is reported as a timestamp.
            case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> ColumnType.DATETIME;
            case Types.BOOLEAN, Types.BIT -> ColumnType.BOOLEAN;
            case Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT, Types.DECIMAL, Types.NUMERIC, Types.REAL,
                    Types.FLOAT, Types.DOUBLE, DECFLOAT -> ColumnType.NUMBER;
            default -> ColumnType.TEXT;
        };
    }

    @Override
    public List<SourceColumn> columns() {
        return types.entrySet().stream().map(e -> new SourceColumn(e.getKey(), e.getValue())).toList();
    }

    /**
     * Runs one query at a time. Use this when your data source depends on the thread of the request, for example to
     * choose a tenant.
     */
    public SqlReportSource sequential() {
        parallel = false;
        return this;
    }

    @Override
    public boolean parallel() {
        return parallel;
    }

    @Override
    public boolean supportsFlashback() {
        return paramNames.contains(AS_OF);
    }

    private List<Object> sourceParams(Instant asOf) {
        List<Object> result = new ArrayList<>();
        for (String name : paramNames) {
            result.add(name.equals(AS_OF) ? Timestamp.from(asOf == null ? Instant.now() : asOf)
                    : paramValues.get(name));
        }
        return result;
    }

    private SqlRenderer renderer(ReportQuery query) {
        return new SqlRenderer(dialect, id -> {
            String name = names.get(id);
            if (name == null && query.computed().containsKey(id) && id.matches("\\w+")) {
                name = '"' + id + '"';
            }
            if (name == null) {
                throw new ReportException("Unknown column " + id);
            }
            return "t." + name;
        });
    }

    /** Appends: from (source with computed columns) t where … */
    private SqlRenderer from(SqlRenderer r, ReportQuery query) {
        r.raw(" from (select t.*");
        for (Map.Entry<String, Expr> e : query.computed().entrySet()) {
            r.raw(", ").expr(e.getValue()).raw(" as \"" + e.getKey() + '"');
        }
        r.raw(" from (" + sql + "\n) t");
        sourceParams(query.asOf()).forEach(r::param);
        r.raw(") t");
        if (query.where() != null) {
            r.raw(" where ").expr(query.where());
        }
        return r;
    }

    private SqlRenderer select(ReportQuery query, long offset, long limit) {
        SqlRenderer r = from(renderer(query).raw("select t.*"), query);
        for (int i = 0; i < query.sorts().size(); i++) {
            Sort s = query.sorts().get(i);
            r.raw(i == 0 ? " order by " : ", ").column(s.column()).raw(s.descending() ? " desc" : " asc")
                    .raw(s.nullsFirst() ? " nulls first" : " nulls last");
        }
        return r.raw(" offset ? rows fetch next ? rows only").param(offset).param(limit);
    }

    /** The statement for a page of rows, for tests. */
    static String render(SqlReportSource source, SqlDialect dialect, ReportQuery query) {
        return new SqlReportSource(source, dialect).select(query, 0, 10).sql();
    }

    private SqlReportSource(SqlReportSource other, SqlDialect dialect) {
        this.dataSource = other.dataSource;
        this.dialect = dialect;
        this.sql = other.sql;
        this.paramNames.addAll(other.paramNames);
        this.paramValues = other.paramValues;
        this.names.putAll(other.names);
        this.types.putAll(other.types);
    }

    @Override
    public List<ReportRow> fetch(ReportQuery query, long offset, int limit) {
        List<ReportRow> rows = new ArrayList<>();
        read(query, select(query, offset, limit), rows::add);
        return rows;
    }

    @Override
    public void forEach(ReportQuery query, long limit, Consumer<ReportRow> consumer) {
        read(query, select(query, 0, limit), consumer);
    }

    private void read(ReportQuery query, SqlRenderer statement, Consumer<ReportRow> consumer) {
        execute(statement, rs -> {
            List<Map.Entry<String, ColumnType>> columns = Stream.concat(types.entrySet().stream(),
                    query.computed().entrySet().stream().map(e -> Map.entry(e.getKey(), e.getValue().type()))).toList();
            while (rs.next()) {
                Map<String, Object> values = new HashMap<>();
                for (int i = 0; i < columns.size(); i++) {
                    ColumnType type = columns.get(i).getValue();
                    values.put(columns.get(i).getKey(), value(rs, i + 1, type));
                }
                consumer.accept(new ReportRow(values, null));
            }
        });
    }

    private static Object value(ResultSet rs, int i, ColumnType type) throws SQLException {
        return type.normalize(switch (type) {
            case TEXT -> rs.getString(i);
            case DATE -> rs.getDate(i);
            case DATETIME -> rs.getTimestamp(i);
            default -> rs.getObject(i);
        });
    }

    @Override
    public long count(ReportQuery query, long max) {
        SqlRenderer r = from(renderer(query).raw("select count(*) from (select 1 as x"), query)
                .raw(" fetch first ? rows only) c").param(max);
        long[] result = new long[1];
        execute(r, rs -> {
            rs.next();
            result[0] = rs.getLong(1);
        });
        return result[0];
    }

    @Override
    public List<Object[]> group(ReportQuery query, List<String> keys, List<Measurement> measures, int limit) {
        SqlRenderer r = renderer(query).raw("select ");
        String separator = "";
        for (String key : keys) {
            r.raw(separator).column(key);
            separator = ", ";
        }
        for (Measurement m : measures) {
            aggregate(r.raw(separator), m);
            separator = ", ";
        }
        if (separator.isEmpty()) {
            throw new IllegalArgumentException("Nothing to select");
        }
        from(r, query);
        if (!keys.isEmpty()) {
            for (int i = 0; i < keys.size(); i++) {
                r.raw(i == 0 ? " group by " : ", ").column(keys.get(i));
            }
            for (int i = 0; i < keys.size(); i++) {
                r.raw(i == 0 ? " order by " : ", ").column(keys.get(i)).raw(" asc nulls last");
            }
        }
        r.raw(" fetch first ? rows only").param(limit);
        List<Object[]> result = new ArrayList<>();
        execute(r, rs -> {
            while (rs.next()) {
                Object[] row = new Object[keys.size() + measures.size()];
                for (int i = 0; i < row.length; i++) {
                    row[i] = value(rs, i + 1, i < keys.size() ? typeOf(query, keys.get(i))
                            : resultType(query, measures.get(i - keys.size())));
                }
                result.add(row);
            }
        });
        return result;
    }

    @Override
    public List<Object[]> topValues(ReportQuery query, String column, int limit) {
        SqlRenderer r = from(renderer(query).raw("select ").column(column).raw(", count(*)"), query)
                .raw(" group by ").column(column).raw(" order by 2 desc, 1 asc nulls last fetch first ? rows only")
                .param(limit);
        List<Object[]> result = new ArrayList<>();
        execute(r, rs -> {
            while (rs.next()) {
                result.add(new Object[] {value(rs, 1, typeOf(query, column)), value(rs, 2, ColumnType.NUMBER)});
            }
        });
        return result;
    }

    private void aggregate(SqlRenderer r, Measurement m) {
        if (m.column() == null) {
            r.raw("count(*)");
            return;
        }
        boolean h2 = dialect == SqlDialect.H2;
        AggregateFunction f = m.function().base();
        r.raw(switch (f) {
            case SUM -> "sum(";
            case AVG -> h2 ? "avg(cast(" : "avg(";
            case COUNT -> "count(";
            case COUNT_DISTINCT -> "count(distinct ";
            case MIN -> "min(";
            case MAX -> "max(";
            case MEDIAN -> h2 ? "median(cast(" : "median(";
            default -> throw new IllegalStateException();
        }).column(m.column());
        r.raw(h2 && (f == AggregateFunction.AVG || f == AggregateFunction.MEDIAN) ? " as decfloat(34)))" : ")");
    }

    private ColumnType typeOf(ReportQuery query, String id) {
        return query.computed().containsKey(id) ? query.computed().get(id).type() : types.get(id);
    }

    private ColumnType resultType(ReportQuery query, Measurement m) {
        return m.column() == null ? ColumnType.NUMBER : m.function().resultType(typeOf(query, m.column()));
    }

    private interface ResultReader {
        void read(ResultSet rs) throws SQLException;
    }

    private void execute(SqlRenderer r, ResultReader reader) {
        LOG.debug("{}", r.sql());
        try (Connection c = dataSource.getConnection(); PreparedStatement s = c.prepareStatement(r.sql())) {
            s.setQueryTimeout(TIMEOUT_SECONDS);
            s.setFetchSize(500);
            bind(s, r.params());
            try (ResultSet rs = s.executeQuery()) {
                reader.read(rs);
            }
        } catch (SQLException e) {
            // The database message may reveal table names, so it goes to the log and not to the user.
            LOG.warn("Report query failed: {}", r.sql(), e);
            throw new ReportException("The database could not run this report. Check your filters and computations.");
        }
    }

    private static void bind(PreparedStatement s, List<Object> params) throws SQLException {
        for (int i = 0; i < params.size(); i++) {
            Object p = params.get(i);
            if (p == null) {
                s.setNull(i + 1, Types.VARCHAR);
            } else {
                s.setObject(i + 1, p);
            }
        }
    }
}
