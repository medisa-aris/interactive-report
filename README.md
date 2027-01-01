# Interactive Report for Vaadin

A report component for Vaadin 25.4 that end users can shape themselves: search, filter, highlight, compute, break,
chart, group, pivot, save and download. It follows the Interactive Reports of Oracle APEX.

![Report with a filter, highlight, computed column, control break and totals](screenshots/06-control-break.png)

## Try the demo

You need JDK 21 and Maven 3.9. The first start takes a few minutes, because Vaadin downloads Node.js and builds the
frontend.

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
| Orders | A SQL query over 100,000 rows in H2 |
| Developer options | Switching features off, and the pagination types |
| Outbox | Emails the demo would have sent; it sends none |

## Use it in your application

```xml
<dependency>
  <groupId>org.vaadin.addons.interactivereport</groupId>
  <artifactId>interactive-report-addon</artifactId>
  <version>1.0.0-SNAPSHOT</version>
</dependency>
```

Run `mvn install` in this project first, because the add-on is not published anywhere. With Spring Boot, add
`org.vaadin` to `vaadin.allowed-packages`.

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

The database does the filtering, sorting, paging and grouping. What users type is only ever passed as bind parameters,
and only the columns of the query and a fixed list of functions are accepted.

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
- **Flashback** appears when the source can look back: use `ItemsReportSource.withHistory(…)`, or `:as_of` in the query.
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

### 100,000 rows with SQL

![SQL report](screenshots/11-sql-report.png)

Measured in the browser with the production build and H2 on one developer PC, from click to new content: next page
0.7 s, search 1.1 s, group by 0.5 s.

### Dark mode and phone

![Dark mode](screenshots/12-dark.png)
<img src="screenshots/13-phone.png" alt="Phone" width="300">

`python screenshots/take.py` takes these pictures again from the running demo.

## Limits

- **Oracle:** the SQL for Oracle is generated but has only been checked as text. It has not run on an Oracle database.
  Other databases than H2 and Oracle are not supported yet.
- **Java objects** are filtered and sorted in memory on every change. Use SQL for large tables.
- **Subscriptions** are kept in memory. Extend `SubscriptionService` to store them.
- **Downloads** stop at 50,000 rows and say so in the file; change it with `maxExportRows`.
- Differences from APEX: control breaks use up to six columns, and a pivot shows at most 100 columns.

## How it is built

Vaadin components come first and custom ones only where those fall short:

1. Vaadin components as they are: `Grid`, `Dialog`, `MenuBar`, `Popover`, `Select`.
2. Composites: `InteractiveReport` and its toolbar, chips, views and dialogs.
3. Custom fields: condition, column shuttle and expression editor.
4. One web component, `<ir-chart>`, because Vaadin Charts needs a commercial license.

Every action produces a new `ReportState`, which the views render and saved reports store as JSON. The Java and SQL
engines share one interface, and `EngineComparisonTest` checks that both give the same rows and totals.

```
mvn verify                        # all tests
mvn -Pproduction package          # production jar of the demo
```
