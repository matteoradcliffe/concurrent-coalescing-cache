package edu.wm.csci.os.cache;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class CoalescingCache implements Cache {
    private final FetchService fetchService;
    private final long ttl;
    private final long timeout;

    private final ConcurrentHashMap<String, CacheEntry> cache =
            new ConcurrentHashMap<>();

    private final ExecutorService workers =
            Executors.newCachedThreadPool(task -> {
                Thread thread = new Thread(task);
                thread.setDaemon(true);
                return thread;
            });

    private final ScheduledExecutorService timer =
            Executors.newSingleThreadScheduledExecutor(task -> {
                Thread thread = new Thread(task);
                thread.setDaemon(true);
                return thread;
            });

    private static class FetchAttempt {
        final CompletableFuture<String> future = new CompletableFuture<>();
        volatile Long startedAt;
    }

    private static class CacheEntry {
        final String value;
        final long receivedAt;
        final FetchAttempt attempt;

        CacheEntry(String value, long receivedAt, FetchAttempt attempt) {
            this.value = value;
            this.receivedAt = receivedAt;
            this.attempt = attempt;
        }
    }

    public CoalescingCache(FetchService fetchService,
                           Duration ttl, Duration timeout) {
        this.fetchService = fetchService;
        this.ttl = ttl.toNanos();
        this.timeout = timeout.toNanos();
    }

    @Override
    public Future<String> query(String name) {
        while (true) {
            CacheEntry entry = cache.get(name);
            long now = System.nanoTime();

            // Return a cached value if it is still valid.
            if (entry != null && entry.value != null &&
                    now - entry.receivedAt < ttl) {
                return CompletableFuture.completedFuture(entry.value);
            }

            if (entry != null && entry.attempt != null) {
                FetchAttempt attempt = entry.attempt;
                Long start = attempt.startedAt;

                // The timer may not have processed the timeout yet.
                if (start != null && now - start >= timeout) {
                    finishFetch(name, attempt, null, now);
                    continue;
                }

                // Give each caller a dependent future so cancellation stays local.
                return attempt.future.thenApply(value -> value);
            }

            FetchAttempt attempt = new FetchAttempt();

            String stale = entry == null ? null : entry.value;
            long receivedAt = entry == null ? 0 : entry.receivedAt;

            CacheEntry next = new CacheEntry(stale, receivedAt, attempt);

            // Only one thread should be able to start a new fetch.
            boolean inserted;

            if (entry == null) {
                inserted = cache.putIfAbsent(name, next) == null;
            } else {
                inserted = cache.replace(name, entry, next);
            }

            if (inserted) {
                workers.execute(() -> runFetch(name, attempt));
                return attempt.future.thenApply(value -> value);
            }
        }
    }

    private void runFetch(String name, FetchAttempt attempt) {
        attempt.startedAt = System.nanoTime();

        ScheduledFuture<?> timeoutTask = timer.schedule(
                () -> finishFetch(name, attempt, null, System.nanoTime()),
                timeout, TimeUnit.NANOSECONDS);

        try {
            String value = fetchService.fetch(name);
            finishFetch(name, attempt, value, System.nanoTime());
        } catch (Exception e) {
            finishFetch(name, attempt, null, System.nanoTime());
        } finally {
            timeoutTask.cancel(false);
        }
    }

    private void finishFetch(String name, FetchAttempt attempt,
                             String value, long finishedAt) {
        while (true) {
            CacheEntry entry = cache.get(name);

            // Ignore results from fetches that are no longer active.
            if (entry == null || entry.attempt != attempt) {
                return;
            }

            boolean success = value != null &&
                    finishedAt - attempt.startedAt < timeout;

            String result = success ? value : entry.value;
            long receivedAt = success ? finishedAt : entry.receivedAt;

            // Keep the old value and timestamp if the fetch failed.
            CacheEntry next = new CacheEntry(result, receivedAt, null);

            if (cache.replace(name, entry, next)) {
                attempt.future.complete(result);
                return;
            }
        }
    }
}
