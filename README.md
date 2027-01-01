# Interactive Report for Vaadin

A report component for Vaadin 25.4 that end users can shape themselves: search, filter, highlight, compute, break,
chart, group, pivot, save and download. It follows the Interactive Reports of Oracle APEX, and has two companions:

- **`InteractiveGrid`**: the same report with editing like in a spreadsheet, saved to a table or to your own code.
- **`SmartFilters`**: one search field that suggests filters from the data, with the number of rows behind each.

![Report with a filter, highlight, computed column, control break and totals](screenshots/06-control-break.png)

**[Guide with examples](https://medisa-aris.github.io/interactive-report/)** | Vaadin 25.4, Java 21 | Apache License 2.0

## Try the demo

You need JDK 21 and Maven 3.9. The first start takes a few minutes, because Vaadin downloads Node.js, builds the
frontend, and the demo creates 1,000,000 orders (about 200 MB on disk). The demo needs about 2 GB of memory.

```
mvn install -DskipTests
cd interactive-report-demo
mvn spring-boot:run
```

Then open <http://localhost:8080>. On Windows, `run-demo.ps1` does the same; pass your JDK with
`-Jdk C:\path\to\jdk-21` if it is somewhere else.

All data is made up. Choose a user at the top right: **Ana** is a developer and can save default reports, **Budi** can
save public reports, **Citra** only private ones.

| Page | Shows |
|---|---|
| Tasks | 500 Java objects, with every feature switched on |
| Orders | A report on a SQL table with 1,000,000 rows in H2 |
| Order grid | The same 1,000,000 rows, editable |
| Task grid | Editable Java objects; closed tasks are read-only |
| Smart filters | The search field with suggestions, on 1,000,000 rows |
| Developer options | Switching features off, and the pagination types |
| Outbox | Emails the demo would have sent; it sends none |

## Use it in your application

The add-on is in the [Vaadin Directory](https://vaadin.com/directory/component/interactive-report):

```xml
<repository>
  <id>vaadin-addons</id>
  <url>https://maven.vaadin.com/vaadin-addons</url>
</repository>
```

```xml
<dependency>
  <groupId>org.vaadin.addons.interactivereport</groupId>
  <artifactId>interactive-report-addon</artifactId>
  <version>1.0.0</version>
</dependency>
```

If your Spring Boot application sets `vaadin.allowed-packages`, add `org.vaadin` to it.

### Java objects

```java
var tasks = new ReportDefinition("tasks", "Project Tasks", ItemsReportSource.of(Task.class, repository::findAll))
        .rowKey("id");
tasks.column("id").hidden();
tasks.column("cost").format("#,##0").helpText("What was spent so far.");

add(new InteractiveReport(tasks));
```

### SQL

```java
var orders = new ReportDefinition("orders", "Orders",
        SqlReportSource.of(dataSource, "select id, customer, total from orders where dept = :dept",
                Map.of("dept", 10))).rowKey("id");
```

For a large table, name the table and its columns instead of writing a query. The database can then use its indexes:

```java
SqlReportSource.table(dataSource, "orders", "id", "customer", "quantity * unit_price as total")
```

The database does the filtering, sorting, paging and grouping. What users type is only ever passed as bind parameters,
and only the columns of the query and a fixed list of functions are accepted.

### Interactive grid

```java
var grid = new InteractiveGrid(orders,
        SqlRowWriter.table(dataSource, "orders", "id").columns("customer", "quantity", "unit_price"));
grid.editor("customer").required().maxLength(60);
grid.editor("quantity").min(1).defaultValue(() -> 1);
grid.editor("status").options("Open", "Closed");
grid.editor("end_date").validator(row -> … ? "The end is before the start" : null);
grid.setOperations(RowOperation.ADD, RowOperation.UPDATE);
add(grid);
```

- Double-click a cell, or press Enter or F2, to edit. Enter moves down, Tab to the next cell, Escape stops.
- Changes wait until **Save** and are then written in one transaction, all or none. They survive sorting, filtering and
  turning pages. Until saved, totals, calculated columns, charts and downloads show the stored data.
- A row is saved only when it still has the values the user saw, so nobody overwrites the work of somebody else. For
  tables with a version number use `versionColumn("version")`.
- For Java objects: `ItemsRowWriter.of(Task.class).onAdd(…).onUpdate((before, after) -> …).onDelete(…)`. Records and
  beans work. For anything else implement `RowWriter`.
- The user interface is not a security boundary for your data: check in your page or writer who may save.

### Smart filters

```java
var report = new InteractiveReport(orders).setToolbarVisible(false);
var filters = new SmartFilters(orders, "status", "city", "order_date", "total").connect(report);
filters.filter("total").ranges(500, 1000, 2500);
add(filters, report);
```

Text columns offer their values, numbers offer ranges and dates offer periods such as the last 7 days. `getState` and
`setState` keep the choice; `addChangeListener` passes the conditions to something other than a report.

### Options

```java
new InteractiveReport(tasks)
        .setReportStore(new JdbcReportStore(dataSource), new ReportUser("ana", true, true))
        .setMailer(mail -> …)                       // "Send as Email"
        .setSubscriptions(subscriptionService)      // call sendDue() from your scheduler
        .setPagination(PaginationType.SCROLL)
        .setDownloadFormats(ExportFormat.CSV, ExportFormat.EXCEL)
        .setRowLink(row -> "task/" + row.get("id"))
        .setDetailRenderer(row -> new TaskCard(row))
        .setUrlFilters(queryParameters, "status", "cost")
        .disable(Feature.PIVOT, Feature.SUBSCRIPTION);
```

- **Saved reports:** the user you pass decides who can change what, so take it from your login.
- **Starting point:** `ReportDefinition.initialState(…)` sets the first filters, sorting and so on.
- **URL filters** are named as in APEX: `?IR_STATUS=Open`, `?IRGT_COST=100`, `?IRC_PROJECT=web`. Only the columns you
  list can be filtered.
- **Flashback** appears when the source can look back: use `ItemsReportSource.withHistory(…)`, `:as_of` in
  the query, or `SqlReportSource.table(…).flashback(query)`.
- **Languages:** English and Indonesian, following the locale of the UI.

## Features

| APEX Interactive Report | Here |
|---|---|
| Search bar with column picker, saved-report list, view icons | Yes |
| Column heading menu: sort, hide, break, help, filter by value | Yes |
| Select, order and resize columns | Yes, also by dragging |
| Column and row filters, switched on and off as chips | Yes |
| Sort, aggregate, compute, flashback | Yes |
| Control break, highlight, rows per page | Yes |
| Chart | Bar, line, area and pie |
| Group by and pivot | Yes, with their own sorting and totals |
| Single row and detail view | Yes |
| Primary, alternative, public and private reports | Yes |
| Download as CSV, HTML, Excel and PDF; email; subscriptions | Yes |
| Link column, pagination types, maximum rows, feature switches | Yes |

| APEX Interactive Grid | Here |
|---|---|
| Edit cells, add, duplicate, delete, revert and save rows | Yes |
| Required values, limits, lists, own rules, read-only columns and rows | Yes |
| Row menu and Selection menu: copy to clipboard, fill, duplicate, delete | Yes |
| Single row view to edit one row | Yes |
| Column groups, frozen columns, stretched columns, page numbers | Yes |
| Warning about unsaved changes, lost-update protection | Yes |
| Filter, sort, highlight, aggregate, control break, chart, saved reports | Yes, as in the report |
| Cell range selection, paste from a spreadsheet, master-detail grids | No |

| APEX Smart Filters | Here |
|---|---|
| Search field with filters inside it | Yes |
| Suggestion chips with counts | Yes |
| Suggestions while typing | Yes |
| Several values per filter, ranges, periods | Yes |

### Interactive grid

![Editing a row](screenshots/15-grid-edit.png)
![Changed, new, deleted and wrong rows](screenshots/16-grid-changes.png)
![Row menu](screenshots/17-grid-row-menu.png)
![Single row view](screenshots/18-grid-single-row.png)

### Smart filters

![Suggestions](screenshots/19-smart-filters.png)
![Suggestions while typing](screenshots/20-smart-typing.png)
![Several values](screenshots/21-smart-values.png)

### Column menu and Actions menu

![Column menu](screenshots/02-column-menu.png)
![Actions menu](screenshots/03-actions-menu.png)

### Filter and highlight

![Row filter](screenshots/04-filter.png)
![Highlight](screenshots/05-highlight.png)

### Chart, group by and pivot

![Chart](screenshots/07-chart.png)
![Group by](screenshots/08-group-by.png)
![Pivot](screenshots/09-pivot.png)

### Detail view

![Detail view](screenshots/14-detail.png)

### Download

![Download](screenshots/10-download.png)

### 1,000,000 rows with SQL

![SQL report](screenshots/11-sql-report.png)

Measured in the browser from click to new content, with the production build and H2 on one developer PC (8 processor
threads). Rows come first; the number of rows and the suggestions follow.

| Feature | Action | Rows shown | Everything counted |
|---|---|---|---|
| Report | Next page | 0.2 s | |
| Report | Search a text in all columns | 0.2 s | 0.5 s |
| Report | Sort by a calculated column, without index | 1.1 s | |
| Report | Group by city with a sum | 0.6 s | |
| Report | Chart by city | 0.5 s | |
| Grid | Next page | 0.17 s | |
| Grid | Last page (row 1,000,000) | 0.15 s | |
| Grid | Save two changed rows | 0.15 s | |
| Smart filters | Click a suggestion | 0.18 s | 0.7 s |
| Smart filters | Search a text | 0.14 s | 1.3 s |
| Smart filters | Suggestions while typing, after a pause of 0.5 s | 0.4 s | |

What matters with this many rows:

- Use `SqlReportSource.table(…)` and an index on the first sort column followed by the key. In H2 a page then took
  a few milliseconds instead of 5 seconds.
- In H2, set `cache_size` once with SQL, and not in the connection address, where every new connection empties the
  cache. See `OrderDatabase.tune()` in the demo.
- The number of rows is kept for up to a minute while users turn pages.
- H2 2.5.252 can lose the first saves after opening a large database again if the server is killed, not stopped. The
  demo prevents that with a few small writes at the start; see `OrderDatabase.keepSavesAfterKill()`.

### Dark mode and phone

![Dark mode](screenshots/12-dark.png)
<img src="screenshots/13-phone.png" alt="Phone" width="300">

`python screenshots/take.py` takes these pictures again from the running demo.

## Limits

- **Oracle:** the SQL for Oracle is generated but has only been checked as text. It has not run on an Oracle database.
  Other databases than H2 and Oracle are not supported yet.
- **Java objects** are filtered and sorted in memory on every change, which takes about 1 s per step for 1,000,000 objects. Use
  SQL for large tables.
- **Sorting without an index** reads the whole table; see the table above.
- **Editing** compares the old values of a row. Columns the database rounds, such as floating-point numbers, need a
  version column for that.
- **Subscriptions** are kept in memory. Extend `SubscriptionService` to store them.
- **Downloads** stop at 50,000 rows and say so in the file; change it with `maxExportRows`.
- Differences from APEX: control breaks use up to six columns, and a pivot shows at most 100 columns.

## How it is built

Vaadin components come first and custom ones only where those fall short:

1. Vaadin components as they are: `Grid`, `Dialog`, `MenuBar`, `Popover`, `Select`.
2. Composites: `InteractiveReport` and its toolbar, chips, views and dialogs.
3. Custom fields: condition, column shuttle and expression editor.
4. One web component, `<ir-chart>`, because Vaadin Charts needs a commercial license, and a small script for the
   keyboard in the grid.

Every action produces a new `ReportState`, which the views render and saved reports store as JSON. The Java and SQL
engines share one interface, and `EngineComparisonTest` and `SmartFilterEngineTest` check that both give the same
rows, totals and suggestions.

```
mvn verify                        # all tests
mvn -Pproduction package          # production jar of the demo
```

To make the ZIP for the Vaadin Directory, run `mvn clean package -Pdirectory` in `interactive-report-addon`. It is written
to `target/interactive-report-addon-<version>.zip`.

## License

[Apache License 2.0](LICENSE). An independent project, not affiliated with or endorsed by Vaadin Ltd or Oracle. Oracle
and APEX are trademarks of Oracle; Vaadin is a trademark of Vaadin Ltd.
