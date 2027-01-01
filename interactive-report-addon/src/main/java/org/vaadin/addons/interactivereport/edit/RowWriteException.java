package org.vaadin.addons.interactivereport.edit;

import org.vaadin.addons.interactivereport.engine.ReportException;

/** A row cannot be saved. The message is meant for the user. */
public class RowWriteException extends ReportException {
    private static final long serialVersionUID = 1L;

    private final transient RowChange change;
    private final Reason reason;

    /** Reasons with a translated message of their own. */
    public enum Reason {
        /** Somebody else changed or deleted the row. */
        CONFLICT,
        /** A rule of the database, such as a unique key, does not allow it. */
        CONSTRAINT,
        /** The message of the exception explains it. */
        OTHER
    }

    public RowWriteException(RowChange change, String message) {
        this(change, Reason.OTHER, message);
    }

    public RowWriteException(RowChange change, Reason reason) {
        this(change, reason, reason.name());
    }

    private RowWriteException(RowChange change, Reason reason, String message) {
        super(message);
        this.change = change;
        this.reason = reason;
    }

    public RowChange change() {
        return change;
    }

    public Reason reason() {
        return reason;
    }
}
