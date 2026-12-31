package org.vaadin.addons.interactivereport.engine;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.vaadin.addons.interactivereport.engine.expr.Expr;
import org.vaadin.addons.interactivereport.model.Sort;

/**
 * What to read, independent of any engine.
 *
 * @param computed computed columns by id; their expressions refer to source columns only
 * @param where    condition over source and computed columns, or null
 * @param sorts    order of the rows
 * @param asOf     moment to read the data at, or null for current data
 */
public record ReportQuery(Map<String, Expr> computed, Expr where, List<Sort> sorts, Instant asOf) {
    public ReportQuery {
        computed = new LinkedHashMap<>(computed);
        sorts = List.copyOf(sorts);
    }

    public ReportQuery withWhere(Expr value) {
        return new ReportQuery(computed, value, sorts, asOf);
    }

    public ReportQuery withSorts(List<Sort> value) {
        return new ReportQuery(computed, where, value, asOf);
    }
}
