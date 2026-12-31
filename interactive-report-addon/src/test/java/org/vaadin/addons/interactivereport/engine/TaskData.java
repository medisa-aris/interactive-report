package org.vaadin.addons.interactivereport.engine;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.vaadin.addons.interactivereport.engine.jdbc.SqlReportSource;
import org.vaadin.addons.interactivereport.engine.memory.ItemsReportSource;

/** The same rows as Java objects and as an H2 table. */
public final class TaskData {
    public record Task(int id, String project, String name, String status, BigDecimal cost, BigDecimal budget,
            LocalDate startdate, LocalDateTime updated, Boolean urgent) {
    }

    public static final List<Task> TASKS = generate();

    private TaskData() {
    }

    private static List<Task> generate() {
        Random r = new Random(7);
        String[] projects = {"Bug Tracker", "Email Integration", "Public Website", "Train_Developers", "100% Cotton"};
        String[] names = {"Plan schedule", "Fix O'Brien's bug", "Back\\slash", "review  spaces ", "Ärger melden", ""};
        String[] status = {"Open", "Closed", "On-Hold", null};
        List<Task> list = new ArrayList<>();
        for (int i = 1; i <= 200; i++) {
            list.add(new Task(i, projects[r.nextInt(5)], names[r.nextInt(6)], status[r.nextInt(4)],
                    r.nextInt(8) == 0 ? null : BigDecimal.valueOf(r.nextInt(500_000) - 50_000, 2),
                    BigDecimal.valueOf(r.nextInt(30) * 100L),
                    r.nextInt(10) == 0 ? null : LocalDate.of(2026, 1, 1).plusDays(r.nextInt(500)),
                    LocalDateTime.of(2026, 1, 1, 0, 0).plusSeconds(r.nextInt(40_000_000)),
                    r.nextInt(9) == 0 ? null : r.nextBoolean()));
        }
        return List.copyOf(list);
    }

    public static ReportDefinition items() {
        return new ReportDefinition("tasks", "Tasks", ItemsReportSource.of(Task.class, () -> TASKS)).rowKey("id");
    }

    public static ReportDefinition sql() {
        return new ReportDefinition("tasks", "Tasks", SqlReportSource.of(database(), """
                select id, project, name, status, cost, budget, start_date as startdate, updated, urgent
                from task -- a comment with :no_parameter
                """)).rowKey("id");
    }

    public static DataSource database() {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:tasks;DB_CLOSE_DELAY=-1");
        try (Connection c = ds.getConnection()) {
            c.createStatement().execute("""
                    create table if not exists task (id int primary key, project varchar(50), name varchar(100),
                      status varchar(20), cost decimal(12,2), budget decimal(12,2), start_date date,
                      updated timestamp, urgent boolean)""");
            c.createStatement().execute("delete from task");
            PreparedStatement s = c.prepareStatement("insert into task values (?,?,?,?,?,?,?,?,?)");
            for (Task t : TASKS) {
                Object[] v = {t.id, t.project, t.name, t.status, t.cost, t.budget, t.startdate, t.updated, t.urgent};
                for (int i = 0; i < v.length; i++) {
                    s.setObject(i + 1, v[i]);
                }
                s.addBatch();
            }
            s.executeBatch();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return ds;
    }
}
