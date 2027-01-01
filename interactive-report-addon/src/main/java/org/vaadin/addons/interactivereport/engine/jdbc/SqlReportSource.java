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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
 *
 * <p>For a large table use {@link #table}, which lets the database use its indexes for sorting and filtering.
 */
public final class SqlReportSource implements ReportDataSource {
    private static final Logger LOG = LoggerFactory.getLogger(SqlReportSource.class);
    private static final String AS_OF = "as_of";
    private static final int TIMEOUT_SECONDS = 60;
    private static final int PLAIN_COUNT = 1_000_000;
    /** java.sql.Types.DECFLOAT, which Java 21 does not have yet. */
    private static final int DECFLOAT = 2015;

    private final DataSource dataSource;
    private final SqlDialect dialect;
    private final Map<String, Object> paramValues;
    private final Source current;
    /** Where to read the data of the past; the same as current, or null when that is not possible. */
    private Source past;
    private boolean parallel = true;
    private final Map<String, ColumnType> types = new LinkedHashMap<>();
    private final Set<String> notNull = new HashSet<>();

    /**
     * What to read from.
     *
     * @param from    the text after "from"
     * @param params  names of the parameters in it
     * @param columns column id to the SQL that gives its value
     */
    private record Source(String from, List<String> params, Map<String, String> columns) {
    }

    private SqlReportSource(DataSource dataSource, Map<String, ?> params) {
        this.dataSource = dataSource;
        this.paramValues = new HashMap<>(params);
        try (Connection c = dataSource.getConnection()) {
            dialect = SqlDialect.detect(c);
        } catch (SQLException e) {
            throw new IllegalArgumentException("The database cannot be used: " + e.getMessage(), e);
        }
        current = null;
    }

    private SqlReportSource(SqlReportSource base, Source source) {
        this.dataSource = base.dataSource;
        this.dialect = base.dialect;
        this.paramValues = base.paramValues;
        this.current = base.describe(source, types, notNull);
        this.past = current.params().contains(AS_OF) ? current : null;
    }

    public static SqlReportSource of(DataSource dataSource, String sql) {
        return of(dataSource, sql, Map.of());
    }

    /** @param params values for the named parameters in the query */
    public static SqlReportSource of(DataSource dataSource, String sql, Map<String, ?> params) {
        SqlReportSource base = new SqlReportSource(dataSource, params);
        return new SqlReportSource(base, base.query(sql));
    }

    /**
     * Reads a table directly. The database can then use its indexes for the order of the rows, which on a large table
     * makes a page appear at once instead of after seconds.
     *
     * <pre>{@code
     * SqlReportSource.table(dataSource, "orders", "id", "customer", "quantity * unit_price as total")
     * }</pre>
     *
     * @param table   a table, or a join such as {@code orders o join customer c on c.id = o.customer_id}
     * @param columns names of columns, or expressions followed by {@code as} and a name
     */
    public static SqlReportSource table(DataSource dataSource, String table, String... columns) {
        Map<String, String> byId = new LinkedHashMap<>();
        for (String column : columns) {
            Matcher named = Pattern.compile("(?is)(.+)\\s+as\\s+(\\w+)").matcher(column.strip());
            String value = named.matches() ? named.group(1).strip() : column.strip();
            String id = named.matches() ? named.group(2) : value.substring(value.lastIndexOf('.') + 1);
            if (!id.matches("\\w+")) {
                throw new IllegalArgumentException("Give '" + column + "' a name: … as name");
            }
            if (byId.put(id.toLowerCase(Locale.ROOT), value.matches("[\\w.]+") ? value : "(" + value + ")") != null) {
                throw new IllegalArgumentException("Duplicate column " + id);
            }
        }
        if (byId.isEmpty()) {
            throw new IllegalArgumentException("Name the columns of " + table);
        }
        return new SqlReportSource(new SqlReportSource(dataSource, Map.of()), new Source(table, List.of(), byId));
    }

    /**
     * Adds flashback with a query of its own, so that looking at the current data stays fast.
     *
     * @param sql a query with the same columns and the parameter {@code :as_of}
     */
    public SqlReportSource flashback(String sql) {
        Map<String, ColumnType> found = new LinkedHashMap<>();
        Source source = describe(query(sql), found, new HashSet<>());
        if (!source.params().contains(AS_OF) || !found.equals(types)) {
            throw new IllegalArgumentException("The flashback query needs the parameter :as_of and the columns "
                    + types + ", but has " + found);
        }
        past = source;
        return this;
    }

    private Source query(String sql) {
        List<String> params = new ArrayList<>();
        String text = parseParameters(sql.strip().replaceAll(";$", ""), params);
        for (String name : params) {
            if (!name.equals(AS_OF) && !paramValues.containsKey(name)) {
                throw new IllegalArgumentException("No value for parameter :" + name);
            }
        }
        return new Source("(" + text + "\n) t", params, null);
    }

    /** Replaces :name by ? outside quotes and comments. */
    private static String parseParameters(String text, List<String> paramNames) {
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

    /** Finds the types of the columns, and for a query also their names. */
    private Source describe(Source source, Map<String, ColumnType> types, Set<String> notNull) {
        Map<String, String> columns = new LinkedHashMap<>();
        String list = source.columns() == null ? "t.*" : String.join(", ", source.columns().values());
        try (Connection c = dataSource.getConnection();
                PreparedStatement s = c.prepareStatement("select " + list + " from " + source.from()
                        + " where 1 = 0")) {
            bind(s, params(source, null));
            try (ResultSet rs = s.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                List<String> ids = source.columns() == null ? null : List.copyOf(source.columns().keySet());
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    String label = meta.getColumnLabel(i);
                    String id = ids != null ? ids.get(i - 1) : label.toLowerCase(Locale.ROOT);
                    String value = ids != null ? source.columns().get(id)
                            : "t.\"" + label.replace("\"", "\"\"") + '"';
                    if (columns.put(id, value) != null) {
                        throw new SQLException("Duplicate column " + label);
                    }
                    types.put(id, type(meta, i));
                    if (meta.isNullable(i) == ResultSetMetaData.columnNoNulls) {
                        notNull.add(id);
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalArgumentException("The report query cannot be used: " + e.getMessage(), e);
        }
        return new Source(source.from(), source.params(), columns);
    }

    private static ColumnType type(ResultSetMetaData meta, int i) throws SQLException {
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
        return past != null;
    }

    private List<Object> params(Source source, Instant asOf) {
        List<Object> result = new ArrayList<>();
        for (String name : source.params()) {
            result.add(name.equals(AS_OF) ? Timestamp.from(asOf == null ? Instant.now() : asOf)
                    : paramValues.get(name));
        }
        return result;
    }

    private Source source(ReportQuery query) {
        return query.asOf() != null && past != null ? past : current;
    }

    /**
     * H2 cannot look into a nested query: it would read all rows before it sorts or groups. So computed columns are
     * written out where they are used. Oracle merges nested queries itself, and needs them, because it does not accept
     * bind parameters in both the select list and the group by clause.
     */
    private boolean nested(ReportQuery query) {
        return dialect != SqlDialect.H2 && !query.computed().isEmpty();
    }

    private SqlRenderer renderer(ReportQuery query) {
        Map<String, String> columns = source(query).columns();
        return new SqlRenderer(dialect, (r, id) -> {
            if (nested(query) && (columns.containsKey(id) || query.computed().containsKey(id))) {
                r.raw("t.").raw(alias(id));
            } else if (columns.containsKey(id)) {
                r.raw(columns.get(id));
            } else if (query.computed().containsKey(id)) {
                r.expr(query.computed().get(id));
            } else {
                throw new ReportException("Unknown column " + id);
            }
        });
    }

    private static String alias(String id) {
        return '"' + id.replace("\"", "\"\"") + '"';
    }

    /** Appends: from … where … */
    private SqlRenderer from(SqlRenderer r, ReportQuery query) {
        Source source = source(query);
        r.raw(" from ");
        if (nested(query)) {
            SqlRenderer inner = new SqlRenderer(dialect, (x, id) -> x.raw(source.columns().get(id)));
            inner.raw("(select ");
            String separator = "";
            for (Map.Entry<String, String> c : source.columns().entrySet()) {
                inner.raw(separator + c.getValue() + " as " + alias(c.getKey()));
                separator = ", ";
            }
            query.computed().forEach((id, e) -> inner.raw(", ").expr(e).raw(" as " + alias(id)));
            inner.raw(" from " + source.from());
            params(source, query.asOf()).forEach(inner::param);
            r.raw(inner.raw(") t").sql());
            inner.params().forEach(r::param);
        } else {
            r.raw(source.from());
            params(source, query.asOf()).forEach(r::param);
        }
        if (query.where() != null) {
            r.raw(" where ").expr(query.where());
        }
        return r;
    }

    private SqlRenderer select(ReportQuery query, long offset, long limit) {
        List<String> ids = Stream.concat(types.keySet().stream(), query.computed().keySet().stream()).toList();
        SqlRenderer r = renderer(query).raw("select ");
        for (int i = 0; i < ids.size(); i++) {
            r.raw(i == 0 ? "" : ", ").column(ids.get(i)).raw(" as " + alias(ids.get(i)));
        }
        from(r, query);
        for (int i = 0; i < query.sorts().size(); i++) {
            Sort s = query.sorts().get(i);
            int position = ids.indexOf(s.column()) + 1;
            if (position == 0) {
                throw new ReportException("Unknown column " + s.column());
            }
            r.raw((i == 0 ? " order by " : ", ") + position + (s.descending() ? " desc" : " asc"));
            // An index has no place for "nulls last", so leave it out where it makes no difference.
            if (!notNull.contains(s.column())) {
                r.raw(s.nullsFirst() ? " nulls first" : " nulls last");
            }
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
        this.paramValues = other.paramValues;
        this.current = other.current;
        this.past = other.past;
        this.types.putAll(other.types);
        this.notNull.addAll(other.notNull);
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
        // Stopping at a low limit saves work, but the nested query for it costs more than it saves at a high one.
        SqlRenderer r = max >= PLAIN_COUNT ? from(renderer(query).raw("select count(*)"), query)
                : from(renderer(query).raw("select count(*) from (select 1 as x"), query)
                        .raw(" fetch first ? rows only) c").param(max);
        long[] result = new long[1];
        execute(r, rs -> {
            rs.next();
            result[0] = rs.getLong(1);
        });
        return Math.min(max, result[0]);
    }

    @Override
    public List<Object[]> group(ReportQuery query, List<String> keys, List<Measurement> measures, int limit) {
        SqlRenderer r = renderer(query).raw("select ");
        String separator = "";
        for (int i = 0; i < keys.size(); i++) {
            r.raw(separator).column(keys.get(i)).raw(" as " + key(i));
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
        groupBy(r, keys);
        for (int i = 0; i < keys.size(); i++) {
            r.raw((i == 0 ? " order by " : ", ") + (i + 1) + " asc nulls last");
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
        SqlRenderer r = from(renderer(query).raw("select ").column(column).raw(" as " + key(0) + ", count(*)"), query);
        groupBy(r, List.of(column));
        r.raw(" order by 2 desc, 1 asc nulls last fetch first ? rows only").param(limit);
        List<Object[]> result = new ArrayList<>();
        execute(r, rs -> {
            while (rs.next()) {
                result.add(new Object[] {value(rs, 1, typeOf(query, column)), value(rs, 2, ColumnType.NUMBER)});
            }
        });
        return result;
    }

    private static String key(int i) {
        return "\"ir key " + i + '"';
    }

    /** H2 groups by the name of an expression, which avoids repeating its parameters; Oracle needs the column. */
    private void groupBy(SqlRenderer r, List<String> keys) {
        for (int i = 0; i < keys.size(); i++) {
            r.raw(i == 0 ? " group by " : ", ");
            if (dialect == SqlDialect.H2) {
                r.raw(key(i));
            } else {
                r.column(keys.get(i));
            }
        }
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
