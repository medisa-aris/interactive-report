package org.vaadin.addons.interactivereport.demo;

import jakarta.annotation.PostConstruct;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 100,000 made-up orders in H2, with a history so that flashback works. */
@Component
public class OrderDatabase {
    static final String SQL = """
            select order_id, order_date, customer, city, category, product, status, quantity, unit_price,
                   quantity * unit_price as total
            from orders_history
            where valid_from <= :as_of and valid_to > :as_of""";

    private final JdbcTemplate jdbc;

    public OrderDatabase(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostConstruct
    void createOrders() {
        jdbc.execute("""
                create table if not exists orders_history (
                  order_id int not null, order_date date not null, customer varchar(60) not null,
                  city varchar(40) not null, category varchar(40) not null, product varchar(60) not null,
                  status varchar(20) not null, quantity int not null, unit_price decimal(12,2) not null,
                  valid_from timestamp with time zone not null, valid_to timestamp with time zone not null,
                  primary key (order_id, valid_from))""");
        if (jdbc.queryForObject("select count(*) from orders_history", Integer.class) > 0) {
            return;
        }
        // Arithmetic on the row number gives the same orders on every computer.
        jdbc.execute("""
                insert into orders_history
                with n as (select x as id, mod(x * 7919, 104729) as h from system_range(1, 100000))
                select id, dateadd(day, -mod(id * 31, 730), current_date),
                  'Customer ' || lpad(mod(h * 31, 400) + 1, 3, '0'),
                  array['Jakarta','Bandung','Surabaya','Medan','Makassar','Denpasar','Semarang'][mod(h, 7) + 1],
                  array['Electronics','Furniture','Groceries','Clothing','Books'][mod(h, 5) + 1],
                  array['Laptop','Desk','Coffee','Jacket','Novel','Phone','Chair','Tea','Shoes','Atlas']
                    [mod(h, 10) + 1],
                  array['Delivered','Delivered','Delivered','Shipped','Processing','Cancelled'][mod(h, 6) + 1],
                  mod(h, 9) + 1, 5 + mod(h * 13, 49500) / 100.0,
                  timestamp with time zone '2000-01-01 00:00:00+00', timestamp with time zone '9999-01-01 00:00:00+00'
                from n""");
        // 300 orders were shipped 30 minutes ago; before that they were being processed.
        jdbc.execute("""
                insert into orders_history
                select order_id, order_date, customer, city, category, product, 'Shipped', quantity, unit_price,
                  dateadd(minute, -30, current_timestamp), valid_to
                from orders_history where status = 'Processing' and order_id <= 1800""");
        jdbc.execute("""
                update orders_history o set valid_to = dateadd(minute, -30, current_timestamp)
                where status = 'Processing' and order_id <= 1800""");
        jdbc.execute("create index orders_history_date on orders_history (order_date)");
        jdbc.execute("analyze");
        LoggerFactory.getLogger(OrderDatabase.class).info("Created 100,000 demo orders");
    }
}
