package org.vaadin.addons.interactivereport.engine;

/** A report cannot be produced. The message is meant for the user. */
public class ReportException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public ReportException(String message) {
        super(message);
    }
}
