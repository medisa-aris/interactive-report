package org.vaadin.addons.interactivereport.engine.jdbc;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

/** Differences between databases that matter to generated SQL. */
public enum SqlDialect {
    H2, ORACLE;

    static SqlDialect detect(Connection connection) throws SQLException {
        String name = connection.getMetaData().getDatabaseProductName().toUpperCase(Locale.ROOT);
        if (name.contains("H2")) {
            return H2;
        }
        if (name.contains("ORACLE")) {
            return ORACLE;
        }
        throw new IllegalArgumentException("No SQL dialect for " + name + "; H2 and Oracle are supported");
    }
}
