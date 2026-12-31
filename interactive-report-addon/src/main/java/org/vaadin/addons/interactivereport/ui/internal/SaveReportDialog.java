package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;
import java.util.function.Consumer;
import org.vaadin.addons.interactivereport.model.ReportState;
import org.vaadin.addons.interactivereport.store.SavedReport;
import org.vaadin.addons.interactivereport.store.SavedReport.Kind;
import org.vaadin.addons.interactivereport.store.SavedReports;
import org.vaadin.addons.interactivereport.ui.Feature;

/** Report &gt; Save Report, and renaming a saved report. */
public class SaveReportDialog extends ReportDialog {
    private final transient SavedReports reports;
    private final SavedReport edited;
    private final transient Consumer<SavedReport> saved;
    private final Select<Boolean> asDefault;
    private final RadioButtonGroup<Kind> defaultKind = new RadioButtonGroup<>();
    private final TextField name;
    private final TextArea description;
    private final Checkbox shared;

    /**
     * @param edited  the report to rename, or null to save the current state
     * @param saved   called with the stored report
     * @param deleted called after the edited report was deleted
     */
    public SaveReportDialog(ReportContext ctx, SavedReports reports, SavedReport edited, Consumer<SavedReport> saved,
            Runnable deleted) {
        super(ctx, edited == null ? "dialog.save" : "dialog.rename");
        this.reports = reports;
        this.edited = edited;
        this.saved = saved;
        asDefault = Ui.select(ctx.t("save.as"), List.of(false, true),
                d -> ctx.t(d ? "save.asDefault" : "save.asNamed"));
        asDefault.setHelperText(ctx.t("save.developers"));
        asDefault.setValue(false);
        asDefault.setVisible(reports.user().developer() && edited == null);
        defaultKind.setLabel(ctx.t("save.defaultType"));
        defaultKind.setItems(Kind.PRIMARY, Kind.ALTERNATIVE);
        defaultKind.setItemLabelGenerator(k -> ctx.t("kind." + k));
        defaultKind.setValue(Kind.PRIMARY);
        name = new TextField(ctx.t("name"));
        name.setMaxLength(200);
        description = new TextArea(ctx.t("description"));
        description.setMaxLength(1000);
        shared = new Checkbox(ctx.t("save.public"));
        Paragraph note = new Paragraph(ctx.t("save.defaultNote"));
        Runnable update = () -> {
            boolean d = asDefault.getValue();
            note.setVisible(d);
            defaultKind.setVisible(d);
            name.setVisible(!d || defaultKind.getValue() == Kind.ALTERNATIVE);
            description.setVisible(!d);
            shared.setVisible(!d && reports.user().publicReports() && ctx.has(Feature.SAVE_PUBLIC_REPORT));
        };
        asDefault.addValueChangeListener(e -> update.run());
        defaultKind.addValueChangeListener(e -> update.run());
        update.run();
        if (edited != null) {
            name.setValue(edited.name());
            description.setValue(edited.description() == null ? "" : edited.description());
            description.setVisible(!edited.kind().isDefault());
            shared.setValue(edited.kind() == Kind.PUBLIC);
            shared.setVisible(shared.isVisible() && !edited.kind().isDefault());
            deleteButton(() -> {
                reports.delete(edited.id());
                deleted.run();
            });
        }
        content(Ui.div("ir-form", asDefault, note, defaultKind, name, description, shared));
        setWidth("480px");
    }

    @Override
    protected void apply() {
        Kind kind = edited != null && edited.kind().isDefault() ? edited.kind()
                : asDefault.getValue() ? defaultKind.getValue() : shared.getValue() ? Kind.PUBLIC : Kind.PRIVATE;
        String title = kind == Kind.PRIMARY ? ctx.t("report.primary")
                : required(Ui.blankToNull(name.getValue()), ctx.t("error.name"));
        String text = Ui.blankToNull(description.getValue());
        ReportState state = edited == null ? ctx.state() : edited.state();
        saved.accept(edited == null ? reports.create(title, text, kind, state)
                : reports.update(edited.id(), title, text, kind, state));
    }
}
