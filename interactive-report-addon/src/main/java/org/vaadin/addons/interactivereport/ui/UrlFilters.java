package org.vaadin.addons.interactivereport.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.vaadin.addons.interactivereport.model.Condition;
import org.vaadin.addons.interactivereport.model.Filter;
import org.vaadin.addons.interactivereport.model.Operator;

/** Reads filters from URL parameters named as in APEX: IR_STATUS=Open, IRGT_COST=100, IRC_NAME=plan. */
final class UrlFilters {
    private static final Map<String, Operator> PREFIXES = Map.ofEntries(Map.entry("IR", Operator.EQ),
            Map.entry("IREQ", Operator.EQ), Map.entry("IRNEQ", Operator.NE), Map.entry("IRGT", Operator.GT),
            Map.entry("IRGTE", Operator.GE), Map.entry("IRLT", Operator.LT), Map.entry("IRLTE", Operator.LE),
            Map.entry("IRLIKE", Operator.LIKE), Map.entry("IRC", Operator.CONTAINS),
            Map.entry("IRNC", Operator.NOT_CONTAINS), Map.entry("IRIN", Operator.IN),
            Map.entry("IRNIN", Operator.NOT_IN), Map.entry("IRN", Operator.IS_NULL),
            Map.entry("IRNN", Operator.IS_NOT_NULL));
    private static final int MAX_LENGTH = 200;

    private UrlFilters() {
    }

    /** @param allowed ids of the columns that may be filtered from the URL; other parameters are ignored */
    static List<Filter> parse(Map<String, List<String>> parameters, Set<String> allowed) {
        List<Filter> result = new ArrayList<>();
        parameters.forEach((name, values) -> {
            int split = name.indexOf('_');
            Operator o = split < 0 ? null : PREFIXES.get(name.substring(0, split).toUpperCase(Locale.ROOT));
            if (o == null) {
                return;
            }
            String wanted = name.substring(split + 1);
            allowed.stream().filter(id -> id.equalsIgnoreCase(wanted)).findFirst().ifPresent(id -> {
                List<String> v = o.operands() == 0 ? List.of()
                        : o.operands() < 0 ? List.of(values.getFirst().split(",")) : List.of(values.getFirst());
                boolean usable = v.stream().allMatch(x -> !x.isEmpty() && x.length() <= MAX_LENGTH);
                if (usable && (o.operands() == 0 || !v.isEmpty())) {
                    result.add(Filter.column(new Condition(id, o, v)));
                }
            });
        });
        return result;
    }
}
