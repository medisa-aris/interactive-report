package org.vaadin.addons.interactivereport.edit;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.vaadin.addons.interactivereport.engine.ReportException;
import org.vaadin.addons.interactivereport.model.ReportRow;

/**
 * The unsaved changes of one user. They belong to the key of a row and not to its place, so they survive sorting,
 * filtering and turning pages.
 */
public final class EditSession {
    private final List<String> key;
    private final Map<String, ColumnEditor> editors;
    /** Text for a key and its arguments. */
    private final BiFunction<String, Object[], String> texts;
    private Function<ReportRow, Set<RowOperation>> allowed = row -> Set.of(RowOperation.values());
    private boolean adding = true;
    private final Map<Object, Pending> changes = new LinkedHashMap<>();

    /** Identifies a row that is not stored yet. Two new rows are never equal. */
    private static final class NewRow {
    }

    private static final class Pending {
        private final ReportRow before;
        private final Map<String, Object> values = new HashMap<>();
        private final Map<String, String> errors = new LinkedHashMap<>();
        private String rowError;
        private boolean deleted;

        Pending(ReportRow before) {
            this.before = before;
        }
    }

    /** @param editors by column id; columns without an editor are read-only */
    public EditSession(List<String> key, Map<String, ColumnEditor> editors,
            BiFunction<String, Object[], String> texts) {
        if (key.isEmpty()) {
            throw new IllegalArgumentException("Editing needs a key: call ReportDefinition.rowKey");
        }
        this.key = List.copyOf(key);
        this.editors = editors;
        this.texts = texts;
    }

    /** What users may do with a stored row. */
    public void setAllowed(Function<ReportRow, Set<RowOperation>> value) {
        allowed = value;
    }

    private Object id(ReportRow row) {
        return row.item() instanceof NewRow n ? n : key.stream().map(row::get).toList();
    }

    private Pending pending(ReportRow row) {
        return changes.get(id(row));
    }

    // ---- reading ----

    public boolean isNew(ReportRow row) {
        return row.item() instanceof NewRow;
    }

    public boolean isDeleted(ReportRow row) {
        Pending p = pending(row);
        return p != null && p.deleted;
    }

    public boolean isChanged(ReportRow row) {
        return pending(row) != null;
    }

    public boolean isChanged(ReportRow row, String column) {
        Pending p = pending(row);
        return p != null && !isNew(row) && p.values.containsKey(column);
    }

    /** The value to show: the new one, or else the stored one. */
    public Object value(ReportRow row, String column) {
        Pending p = pending(row);
        return p != null && p.values.containsKey(column) ? p.values.get(column)
                : isNew(row) ? null : row.get(column);
    }

    /** The row with its new values. */
    public ReportRow current(ReportRow row) {
        Map<String, Object> values = new HashMap<>(row.values());
        editors.keySet().forEach(c -> values.put(c, value(row, c)));
        return new ReportRow(values, row.item());
    }

    /** What is wrong with a cell, or null. */
    public String error(ReportRow row, String column) {
        Pending p = pending(row);
        return p == null ? null : p.errors.get(column);
    }

    /** What is wrong with the row as a whole, or null. */
    public String rowError(ReportRow row) {
        Pending p = pending(row);
        return p == null ? null : p.rowError;
    }

    public boolean hasErrors(ReportRow row) {
        Pending p = pending(row);
        return p != null && !p.deleted && (!p.errors.isEmpty() || p.rowError != null);
    }

    public int size() {
        return changes.size();
    }

    public boolean isEmpty() {
        return changes.isEmpty();
    }

    /** The rows to add, newest first. */
    public List<ReportRow> newRows() {
        return changes.values().stream().map(p -> p.before).filter(this::isNew).toList().reversed();
    }

    public boolean canAdd() {
        return adding;
    }

    /** Whether users may add rows. */
    public void setAdding(boolean value) {
        adding = value;
    }

    /** What users may do with a row. A new row can always be changed and removed. */
    public boolean can(ReportRow row, RowOperation operation) {
        return isNew(row) || allowed.apply(row).contains(operation);
    }

    public boolean canEdit(ReportRow row, String column) {
        ColumnEditor e = editors.get(column);
        return e != null && !e.isReadOnly(isNew(row)) && !isDeleted(row) && can(row, RowOperation.UPDATE);
    }

    // ---- changing ----

    public void set(ReportRow row, String column, Object value) {
        if (!canEdit(row, column)) {
            throw new ReportException(texts.apply("grid.readOnly", new Object[0]));
        }
        ColumnEditor editor = editors.get(column);
        Object v = editor.normalize(value);
        Pending p = changes.computeIfAbsent(id(row), k -> new Pending(row));
        p.rowError = null;
        if (!isNew(row) && Objects.equals(v, editor.normalize(p.before.get(column)))) {
            p.values.remove(column);
        } else {
            p.values.put(column, v);
        }
        if (!isNew(row) && p.values.isEmpty()) {
            changes.remove(id(row));
            return;
        }
        // Rules can look at several columns, so check the ones that have a value or a message again.
        Set<String> check = new LinkedHashSet<>(p.values.keySet());
        check.addAll(p.errors.keySet());
        check.add(column);
        check(p, check);
    }

    /** Adds a row with the default values. */
    public ReportRow add() {
        ReportRow row = newRow();
        Pending p = new Pending(row);
        editors.forEach((id, e) -> p.values.put(id, e.defaultValue()));
        changes.put(id(row), p);
        return row;
    }

    /** Adds a copy of a row, without its key. */
    public ReportRow duplicate(ReportRow original) {
        ReportRow row = newRow();
        Pending p = new Pending(row);
        editors.forEach((id, e) -> p.values.put(id, key.contains(id) || e.isReadOnly(true) ? e.defaultValue()
                : value(original, id)));
        changes.put(id(row), p);
        return row;
    }

    private ReportRow newRow() {
        if (!adding) {
            throw new ReportException(texts.apply("grid.readOnly", new Object[0]));
        }
        return new ReportRow(Map.of(), new NewRow());
    }

    /** Marks a row for deletion; a new row just disappears. */
    public void delete(ReportRow row) {
        if (isNew(row)) {
            changes.remove(id(row));
        } else if (can(row, RowOperation.DELETE)) {
            changes.computeIfAbsent(id(row), k -> new Pending(row)).deleted = true;
        } else {
            throw new ReportException(texts.apply("grid.readOnly", new Object[0]));
        }
    }

    /** Undoes all changes to a row. */
    public void revert(ReportRow row) {
        changes.remove(id(row));
    }

    public void clear() {
        changes.clear();
    }

    /** Shows a message at the row that a writer could not save. */
    public void fail(RowChange change, String message) {
        changes.values().stream().filter(p -> change.before() == null ? p.before.item() == change.after().item()
                : p.before.equals(change.before())).forEach(p -> p.rowError = message);
    }

    // ---- checking ----

    /** Checks all changes and returns the number of rows with a problem. */
    public int validate() {
        int bad = 0;
        for (Pending p : changes.values()) {
            p.errors.clear();
            p.rowError = null;
            if (!p.deleted) {
                check(p, editors.keySet());
                bad += p.errors.isEmpty() ? 0 : 1;
            }
        }
        return bad;
    }

    private void check(Pending p, Collection<String> columns) {
        ReportRow row = current(p.before);
        for (String column : List.copyOf(columns)) {
            ColumnEditor e = editors.get(column);
            String message = e.isReadOnly(isNew(p.before)) ? null : problem(e, row, row.get(column));
            if (message == null) {
                p.errors.remove(column);
            } else {
                p.errors.put(column, message);
            }
        }
    }

    private String problem(ColumnEditor e, ReportRow row, Object value) {
        if (value == null) {
            if (e.isRequired()) {
                return text("grid.required");
            }
        } else {
            if (value instanceof BigDecimal n) {
                if (e.min() != null && n.compareTo(e.min()) < 0) {
                    return text("grid.min", e.min());
                }
                if (e.max() != null && n.compareTo(e.max()) > 0) {
                    return text("grid.max", e.max());
                }
            }
            if (e.maxLength() != null && value.toString().length() > e.maxLength()) {
                return text("grid.maxLength", e.maxLength());
            }
            List<Object> options = e.options();
            if (options != null && !e.allowsOtherValues() && !options.contains(value)) {
                return text("grid.option");
            }
        }
        return e.validators().stream().map(v -> v.apply(row)).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private String text(String key, Object... args) {
        return texts.apply(key, args);
    }

    /** The changes in the order they were made. */
    public List<RowChange> changes() {
        List<RowChange> result = new ArrayList<>();
        for (Pending p : changes.values()) {
            ReportRow row = p.before;
            if (isNew(row)) {
                Set<String> filled = new HashSet<>(p.values.keySet());
                filled.removeIf(c -> p.values.get(c) == null);
                result.add(new RowChange(RowOperation.ADD, null, current(row), filled));
            } else if (p.deleted) {
                result.add(new RowChange(RowOperation.DELETE, row, null, Set.of()));
            } else {
                result.add(new RowChange(RowOperation.UPDATE, row, current(row), p.values.keySet()));
            }
        }
        return result;
    }
}
