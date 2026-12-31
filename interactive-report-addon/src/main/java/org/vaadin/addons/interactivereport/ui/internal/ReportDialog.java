package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.VaadinIcon;
import org.vaadin.addons.interactivereport.engine.ReportException;

/** A dialog with Cancel and Apply. Problems are shown inside the dialog, which then stays open. */
abstract class ReportDialog extends Dialog {
    protected final transient ReportContext ctx;
    protected final Button applyButton;
    protected final Button cancelButton;
    private final Div error = new Div();
    private final Div content = Ui.div("ir-dialog");

    ReportDialog(ReportContext ctx, String titleKey) {
        this.ctx = ctx;
        setHeaderTitle(ctx.t(titleKey));
        setDraggable(true);
        setResizable(true);
        getHeader().add(Ui.iconButton(VaadinIcon.CLOSE_SMALL, ctx.t("close"), this::close));
        error.addClassName("ir-error");
        error.getElement().setAttribute("role", "alert");
        error.setVisible(false);
        super.add(content, error);
        cancelButton = new Button(ctx.t("cancel"), e -> close());
        cancelButton.addThemeVariants(ButtonVariant.TERTIARY);
        applyButton = new Button(ctx.t("apply"), e -> attempt(() -> {
            apply();
            close();
        }));
        applyButton.addThemeVariants(ButtonVariant.PRIMARY);
        getFooter().add(cancelButton, applyButton);
    }

    /** Applies the input. Throw a {@link ReportException} to keep the dialog open. */
    protected abstract void apply();

    protected final void attempt(Runnable action) {
        try {
            error.setVisible(false);
            action.run();
        } catch (ReportException e) {
            showError(e.getMessage());
        }
    }

    protected final void showError(String message) {
        error.setText(message);
        error.setVisible(true);
    }

    protected final void content(Component... components) {
        content.add(components);
    }

    /** Adds a Delete button to the left of Cancel. */
    protected final Button deleteButton(Runnable action) {
        Button b = new Button(ctx.t("delete"), e -> attempt(() -> {
            action.run();
            close();
        }));
        b.addThemeVariants(ButtonVariant.TERTIARY, ButtonVariant.ERROR);
        b.addClassName("ir-push-start");
        getFooter().addComponentAsFirst(b);
        return b;
    }

    protected static <T> T required(T value, String message) {
        if (value == null || value instanceof String s && s.isBlank()) {
            throw new ReportException(message);
        }
        return value;
    }
}
