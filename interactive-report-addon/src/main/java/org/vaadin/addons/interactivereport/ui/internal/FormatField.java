package org.vaadin.addons.interactivereport.ui.internal;

import com.vaadin.flow.component.combobox.ComboBox;
import java.util.List;

/** A format pattern: one of the common ones or anything typed. */
class FormatField extends ComboBox<String> {
    FormatField(ReportContext ctx) {
        super(ctx.t("format"));
        setItems(List.of("#,##0", "#,##0.00", "$#,##0.00", "0.0'%'", "yyyy-MM-dd", "dd/MM/yyyy", "dd MMM yyyy",
                "yyyy-MM-dd HH:mm"));
        setAllowCustomValue(true);
        setClearButtonVisible(true);
        addCustomValueSetListener(e -> setValue(e.getDetail()));
    }
}
