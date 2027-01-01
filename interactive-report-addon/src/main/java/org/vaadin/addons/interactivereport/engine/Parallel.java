package org.vaadin.addons.interactivereport.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/** Runs independent queries at the same time when the data source allows it. */
public final class Parallel {
    /** Kept below the usual connection pool size of 10, so that one user does not take all connections. */
    private static final int THREADS = 4;

    private Parallel() {
    }

    public static <T> List<T> run(ReportDataSource source, List<Supplier<T>> tasks) {
        if (!source.parallel() || tasks.size() < 2) {
            return tasks.stream().map(Supplier::get).toList();
        }
        // Not virtual threads: JDBC drivers hold locks while they wait, and in Java 21 that blocks the threads of others.
        try (ExecutorService pool = Executors.newFixedThreadPool(Math.min(THREADS, tasks.size()),
                Thread.ofPlatform().daemon().name("report-query-", 0).factory())) {
            List<Future<T>> futures = new ArrayList<>();
            tasks.forEach(t -> futures.add(pool.submit(t::get)));
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get());
            }
            return results;
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ReportException("The query was interrupted");
        }
    }
}
