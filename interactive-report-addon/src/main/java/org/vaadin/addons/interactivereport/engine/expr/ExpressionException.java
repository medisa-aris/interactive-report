package org.vaadin.addons.interactivereport.engine.expr;

/** An expression or value typed by the user cannot be used. The message is meant for the user. */
public class ExpressionException extends org.vaadin.addons.interactivereport.engine.ReportException {
    private static final long serialVersionUID = 1L;

    public ExpressionException(String message) {
        super(message);
    }
}
