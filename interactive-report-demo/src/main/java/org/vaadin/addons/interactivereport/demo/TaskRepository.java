package org.vaadin.addons.interactivereport.demo;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;
import org.vaadin.addons.interactivereport.engine.ReportException;

/** 500 made-up project tasks. The seed is fixed, so every start shows the same tasks. */
@Component
public class TaskRepository {
    static final String[] PROJECTS = {"ACME Web Express Configuration", "Bug Tracker", "Client Server Conversion",
        "Convert Spreadsheets", "Discussion Forum", "Email Integration", "Employee Satisfaction Survey",
        "Load Packaged Applications", "Maintain Support Systems", "Migrate Desktop Application", "New Payroll Rollout",
        "Public Website", "Software Projects Tracking", "Train Developers"};
    private static final String[] VERBS = {"Plan", "Design", "Build", "Test", "Review", "Document", "Deploy", "Migrate"};
    private static final String[] OBJECTS = {"user interface", "database schema", "import jobs", "training material",
        "security roles", "reports", "server configuration", "acceptance criteria", "data model", "support plan"};
    static final String[] PEOPLE = {"Aisyah Rahma", "Bram Wijaya", "Citra Lestari", "Dewi Anggraini",
        "Eko Prasetyo", "Farah Nabila", "Gilang Saputra", "Hana Pertiwi"};

    private final List<Task> tasks = new CopyOnWriteArrayList<>();
    private final Instant started = Instant.now();

    public TaskRepository() {
        Random r = new Random(42);
        LocalDate today = LocalDate.now();
        for (int i = 1; i <= 500; i++) {
            LocalDate start = today.plusDays(r.nextInt(420) - 300);
            LocalDate end = start.plusDays(3 + r.nextInt(40));
            String status = end.isBefore(today) ? r.nextInt(12) == 0 ? "On-Hold" : "Closed"
                    : start.isAfter(today) ? "Pending" : r.nextInt(6) == 0 ? "On-Hold" : "Open";
            BigDecimal budget = BigDecimal.valueOf(500 + 100L * r.nextInt(60));
            BigDecimal cost = "Pending".equals(status) ? BigDecimal.ZERO
                    : budget.multiply(BigDecimal.valueOf(40 + r.nextInt(90))).movePointLeft(2)
                            .setScale(0, java.math.RoundingMode.HALF_UP);
            tasks.add(new Task(i, PROJECTS[r.nextInt(PROJECTS.length)],
                    VERBS[r.nextInt(VERBS.length)] + " " + OBJECTS[r.nextInt(OBJECTS.length)], start, end, status,
                    r.nextInt(15) == 0 ? null : PEOPLE[r.nextInt(PEOPLE.length)], cost, budget, r.nextInt(3) > 0));
        }
    }

    /**
     * The tasks as they were at a moment. To give flashback something to show, every fifth closed task was still
     * open up to a point in the two hours before the application started.
     */
    public List<Task> findAll(Instant asOf) {
        return tasks.stream().map(t -> "Closed".equals(t.status()) && t.id() % 5 == 0
                && asOf.isBefore(started.minus(t.id() % 120, ChronoUnit.MINUTES)) ? t.withStatus("Open") : t).toList();
    }

    public synchronized void add(Task t) {
        int id = tasks.stream().mapToInt(Task::id).max().orElse(0) + 1;
        tasks.add(new Task(id, t.project(), t.taskName(), t.startDate(), t.endDate(), t.status(), t.assignedTo(),
                t.cost(), t.budget(), t.billable()));
    }

    /** @param before the task the user saw; it must still be stored like that */
    public synchronized void replace(Task before, Task after) {
        tasks.set(find(before), after);
    }

    public synchronized void remove(Task task) {
        tasks.remove(find(task));
    }

    private int find(Task task) {
        int i = tasks.indexOf(task);
        if (i < 0) {
            throw new ReportException("Somebody else changed this task. Revert your change to see its current values.");
        }
        return i;
    }
}
