package org.vaadin.addons.interactivereport.model;

import java.util.List;

/**
 * Definition of the group by view.
 *
 * @param sorts sort on key columns by column id, or on measures by {@code #0}, {@code #1}, …
 */
public record GroupBy(List<String> columns, List<Measure> measures, List<Sort> sorts) {
    public GroupBy {
        columns = List.copyOf(columns);
        measures = List.copyOf(measures);
        sorts = sorts == null ? List.of() : List.copyOf(sorts);
    }

    public GroupBy withSorts(List<Sort> value) {
        return new GroupBy(columns, measures, value);
    }
}
