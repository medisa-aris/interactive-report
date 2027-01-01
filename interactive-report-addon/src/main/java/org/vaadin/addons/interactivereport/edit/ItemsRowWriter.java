package org.vaadin.addons.interactivereport.edit;

import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.vaadin.addons.interactivereport.engine.ReportException;

/**
 * Saves changes to Java objects through your own code. The grid creates a new object with the new values, so the
 * object that is shown stays as it was until you store the new one.
 *
 * <pre>{@code
 * ItemsRowWriter.of(Task.class).onAdd(repository::add).onUpdate(repository::replace).onDelete(repository::remove)
 * }</pre>
 *
 * @param <T> a record, or a bean with a constructor without parameters
 */
public final class ItemsRowWriter<T> implements RowWriter {
    private final Class<T> type;
    private Consumer<T> add = unsupported("add");
    private BiConsumer<T, T> update = (before, after) -> unsupported("update").accept(after);
    private Consumer<T> delete = unsupported("delete");
    private Consumer<Runnable> transaction = Runnable::run;

    private ItemsRowWriter(Class<T> type) {
        this.type = type;
    }

    public static <T> ItemsRowWriter<T> of(Class<T> type) {
        return new ItemsRowWriter<>(type);
    }

    private static <T> Consumer<T> unsupported(String operation) {
        return item -> {
            throw new IllegalStateException("No code to " + operation + " rows; see ItemsRowWriter");
        };
    }

    public ItemsRowWriter<T> onAdd(Consumer<T> action) {
        add = action;
        return this;
    }

    /**
     * @param action gets the object the user saw and the changed one. Compare the first with your stored object, and
     *               throw a {@link ReportException} when somebody else changed it
     */
    public ItemsRowWriter<T> onUpdate(BiConsumer<T, T> action) {
        update = action;
        return this;
    }

    public ItemsRowWriter<T> onDelete(Consumer<T> action) {
        delete = action;
        return this;
    }

    /** Wraps the saving, for example {@code save -> transactionTemplate.executeWithoutResult(s -> save.run())}. */
    public ItemsRowWriter<T> inTransaction(Consumer<Runnable> value) {
        transaction = value;
        return this;
    }

    @Override
    public boolean writes(String column) {
        if (type.isRecord()) {
            return Arrays.stream(type.getRecordComponents()).anyMatch(p -> p.getName().equals(column));
        }
        try {
            return Arrays.stream(Introspector.getBeanInfo(type, Object.class).getPropertyDescriptors())
                    .anyMatch(p -> p.getName().equals(column) && p.getWriteMethod() != null);
        } catch (IntrospectionException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void save(List<RowChange> changes) {
        transaction.accept(() -> changes.forEach(c -> {
            try {
                switch (c.operation()) {
                    case ADD -> add.accept(create(null, c.values()));
                    case UPDATE -> update.accept(type.cast(c.before().item()), create(type.cast(c.before().item()),
                            c.values()));
                    case DELETE -> delete.accept(type.cast(c.before().item()));
                }
            } catch (RowWriteException e) {
                throw e;
            } catch (ReportException e) {
                throw new RowWriteException(c, e.getMessage());
            }
        }));
    }

    /** A copy of the object, or a new one, with the given values. */
    private T create(T original, Map<String, Object> values) {
        try {
            return type.isRecord() ? createRecord(original, values) : createBean(original, values);
        } catch (ReflectiveOperationException | IntrospectionException e) {
            throw new IllegalStateException("Cannot create " + type.getSimpleName(), e);
        }
    }

    private T createRecord(T original, Map<String, Object> values) throws ReflectiveOperationException {
        RecordComponent[] parts = type.getRecordComponents();
        Object[] args = new Object[parts.length];
        for (int i = 0; i < parts.length; i++) {
            RecordComponent p = parts[i];
            p.getAccessor().trySetAccessible();
            args[i] = values.containsKey(p.getName()) ? convert(values.get(p.getName()), p.getType())
                    : original != null ? p.getAccessor().invoke(original) : convert(null, p.getType());
        }
        Constructor<T> c = type.getDeclaredConstructor(Arrays.stream(parts).map(RecordComponent::getType)
                .toArray(Class[]::new));
        c.trySetAccessible();
        return c.newInstance(args);
    }

    private T createBean(T original, Map<String, Object> values)
            throws ReflectiveOperationException, IntrospectionException {
        Constructor<T> c = type.getDeclaredConstructor();
        c.trySetAccessible();
        T bean = c.newInstance();
        for (PropertyDescriptor p : Introspector.getBeanInfo(type, Object.class).getPropertyDescriptors()) {
            if (p.getWriteMethod() == null) {
                continue;
            }
            if (values.containsKey(p.getName())) {
                p.getWriteMethod().invoke(bean, convert(values.get(p.getName()), p.getPropertyType()));
            } else if (original != null && p.getReadMethod() != null) {
                p.getWriteMethod().invoke(bean, p.getReadMethod().invoke(original));
            }
        }
        return bean;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object convert(Object v, Class<?> target) {
        if (v == null) {
            return target == boolean.class ? (Object) false : target == char.class ? (Object) '\0'
                    : target.isPrimitive() ? convert(BigDecimal.ZERO, target) : null;
        }
        if (v instanceof BigDecimal n) {
            return target == int.class || target == Integer.class ? (Object) n.intValueExact()
                    : target == long.class || target == Long.class ? (Object) n.longValueExact()
                            : target == double.class || target == Double.class ? (Object) n.doubleValue()
                                    : target == float.class || target == Float.class ? (Object) n.floatValue()
                                            : target == short.class || target == Short.class
                                                    ? (Object) n.shortValueExact()
                                                    : target == byte.class || target == Byte.class
                                                            ? (Object) n.byteValueExact()
                                                            : target == java.math.BigInteger.class
                                                                    ? n.toBigIntegerExact() : n;
        }
        if (v instanceof LocalDateTime t) {
            return target == java.time.Instant.class ? t.atZone(ZoneId.systemDefault()).toInstant()
                    : target == java.time.OffsetDateTime.class ? t.atZone(ZoneId.systemDefault()).toOffsetDateTime()
                            : target == java.time.ZonedDateTime.class ? t.atZone(ZoneId.systemDefault())
                                    : target == java.sql.Timestamp.class ? java.sql.Timestamp.valueOf(t)
                                            : target == java.util.Date.class
                                                    ? java.util.Date.from(t.atZone(ZoneId.systemDefault()).toInstant())
                                                    : t;
        }
        if (v instanceof LocalDate d && target == java.sql.Date.class) {
            return java.sql.Date.valueOf(d);
        }
        if (v instanceof String s && target.isEnum()) {
            for (Object constant : target.getEnumConstants()) {
                if (constant.toString().equals(s)) {
                    return constant;
                }
            }
            return Enum.valueOf((Class) target, s);
        }
        return v;
    }
}
