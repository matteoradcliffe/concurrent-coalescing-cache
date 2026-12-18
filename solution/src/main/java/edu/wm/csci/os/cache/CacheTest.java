package edu.wm.csci.os.cache;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class CacheTest {
    private static int passed = 0;

    private static void check(boolean condition, String name) {
        if (!condition) {
            throw new AssertionError("FAIL: " + name);
        }

        passed++;
        System.out.println("PASS: " + name);
    }

    private static String result(Future<String> future) throws Exception {
        return future.get(5, TimeUnit.SECONDS);
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    private static void basicTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();

        Cache cache = new CoalescingCache(
                name -> name + "-" + calls.incrementAndGet(),
                Duration.ofMillis(500),
                Duration.ofSeconds(2));

        check(Objects.equals(result(cache.query("a")), "a-1"),
                "Basic fetch");

        Future<String> hit = cache.query("a");

        check(hit.isDone() && Objects.equals(result(hit), "a-1"),
                "Cached value returned immediately");

        check(calls.get() == 1, "Cache hit does not fetch again");

        pause(600);

        check(Objects.equals(result(cache.query("a")), "a-2"),
                "Expired value is refreshed");

        check(calls.get() == 2, "TTL triggers exactly one new fetch");
    }

    private static void concurrentTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);

        Cache cache = new CoalescingCache(name -> {
            calls.incrementAndGet();
            started.countDown();

            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }

            return name + "-value";
        }, Duration.ofSeconds(3), Duration.ofSeconds(10));

        ExecutorService pool = Executors.newFixedThreadPool(32);

        try {
            List<Future<Future<String>>> requests = new ArrayList<>();
            List<Future<String>> futures = new ArrayList<>();
            CountDownLatch start = new CountDownLatch(1);

            for (int i = 0; i < 100; i++) {
                requests.add(pool.submit(() -> {
                    start.await();
                    return cache.query("shared");
                }));
            }

            start.countDown();

            for (Future<Future<String>> request : requests) {
                futures.add(request.get(2, TimeUnit.SECONDS));
            }

            check(started.await(2, TimeUnit.SECONDS),
                    "Fetch starts asynchronously");

            check(futures.stream().noneMatch(Future::isDone),
                    "Query returns without waiting for fetch");

            check(calls.get() == 1,
                    "100 concurrent requests use one fetch");

            Future<String> other = cache.query("other");

            long deadline = System.nanoTime() +
                    TimeUnit.SECONDS.toNanos(2);

            while (calls.get() < 2 && System.nanoTime() < deadline) {
                pause(5);
            }

            check(calls.get() == 2,
                    "Different names can fetch independently");

            release.countDown();

            boolean same = true;

            for (Future<String> future : futures) {
                if (!Objects.equals(result(future), "shared-value")) {
                    same = false;
                }
            }

            check(same, "All 100 requests receive the same value");
            check(Objects.equals(result(other), "other-value"),
                    "Different name receives its own value");
            check(calls.get() == 2, "No duplicate fetches");
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    private static void failureTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();

        Cache cache = new CoalescingCache(name -> {
            int attempt = calls.incrementAndGet();

            if (attempt == 1) {
                return "original";
            }

            if (attempt == 2 || attempt == 3) {
                throw new IOException("Fetch failed");
            }

            if (attempt == 4) {
                return null;
            }

            return "updated";
        }, Duration.ofMillis(100), Duration.ofSeconds(2));

        check(Objects.equals(result(cache.query("a")), "original"),
                "Initial value saved");

        pause(200);

        check(Objects.equals(result(cache.query("a")), "original"),
                "Exception returns stale value");

        check(Objects.equals(result(cache.query("a")), "original"),
                "Repeated failure preserves stale value");

        check(Objects.equals(result(cache.query("a")), "original"),
                "Null response returns stale value");

        check(Objects.equals(result(cache.query("a")), "updated"),
                "Successful retry updates cache");

        check(calls.get() == 5, "Each failed attempt allows a retry");
    }

    private static void firstFailureTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();

        Cache cache = new CoalescingCache(name -> {
            int attempt = calls.incrementAndGet();

            if (attempt == 1) {
                throw new IOException("First fetch failed");
            }

            if (attempt == 2) {
                return null;
            }

            if (attempt == 3) {
                pause(700);
                return "too-late";
            }

            return "recovered";
        }, Duration.ofSeconds(3), Duration.ofMillis(200));

        check(result(cache.query("a")) == null,
                "First fetch exception returns null");

        check(result(cache.query("a")) == null,
                "First null response returns null");

        check(result(cache.query("a")) == null,
                "Timeout without stale value returns null");

        check(Objects.equals(result(cache.query("a")), "recovered"),
                "Retry succeeds after initial failures");

        pause(750);

        check(Objects.equals(result(cache.query("a")), "recovered"),
                "Late first fetch cannot overwrite recovered value");
    }

    private static void timeoutTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch releaseOld = new CountDownLatch(1);
        CountDownLatch oldReturned = new CountDownLatch(1);

        Cache cache = new CoalescingCache(name -> {
            int attempt = calls.incrementAndGet();

            if (attempt == 1) {
                return "old";
            }

            if (attempt == 2) {
                try {
                    releaseOld.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(e);
                }

                oldReturned.countDown();
                return "late";
            }

            return "new";
        }, Duration.ofSeconds(1), Duration.ofMillis(400));

        try {
            check(Objects.equals(result(cache.query("a")), "old"),
                    "Value available before timeout");

            pause(1100);

            Future<String> first = cache.query("a");
            Future<String> second = cache.query("a");
            Future<String> third = cache.query("a");

            check(Objects.equals(result(first), "old") &&
                    Objects.equals(result(second), "old") &&
                    Objects.equals(result(third), "old"),
                    "All pending requests receive stale value on timeout");

            check(calls.get() == 2,
                    "Pending requests share the timed-out fetch");

            check(Objects.equals(result(cache.query("a")), "new"),
                    "New fetch succeeds while old fetch is pending");

            releaseOld.countDown();

            check(oldReturned.await(2, TimeUnit.SECONDS),
                    "Timed-out fetch eventually returns");

            pause(100);

            check(Objects.equals(result(cache.query("a")), "new"),
                    "Late response does not overwrite new value");

            check(calls.get() == 3,
                    "No extra fetch after late response");
        } finally {
            releaseOld.countDown();
        }
    }

    private static void ttlTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();

        Cache cache = new CoalescingCache(name -> {
            int attempt = calls.incrementAndGet();
            pause(600);
            return "value-" + attempt;
        }, Duration.ofMillis(400), Duration.ofSeconds(3));

        check(Objects.equals(result(cache.query("a")), "value-1"),
                "Slow fetch succeeds");

        check(Objects.equals(result(cache.query("a")), "value-1"),
                "TTL starts when response is received");

        check(calls.get() == 1,
                "Fetch duration does not consume TTL");

        pause(500);

        check(Objects.equals(result(cache.query("a")), "value-2"),
                "Value expires after response-based TTL");
    }

    private static void cancellationTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch release = new CountDownLatch(1);

        Cache cache = new CoalescingCache(name -> {
            calls.incrementAndGet();

            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }

            return "value";
        }, Duration.ofSeconds(3), Duration.ofSeconds(5));

        try {
            Future<String> first = cache.query("a");
            Future<String> second = cache.query("a");

            first.cancel(false);
            release.countDown();

            check(Objects.equals(result(second), "value"),
                    "Cancelling one future does not affect other callers");

            check(calls.get() == 1,
                    "Cancellation does not trigger another fetch");
        } finally {
            release.countDown();
        }
    }


    private static void await(CountDownLatch latch) throws IOException {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private static void expiredConcurrentTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch start = new CountDownLatch(1);

        Cache cache = new CoalescingCache(name -> {
            int attempt = calls.incrementAndGet();

            if (attempt == 1) {
                return "old";
            }

            started.countDown();
            await(release);
            return "new";
        }, Duration.ofMillis(300), Duration.ofSeconds(10));

        ExecutorService pool = Executors.newFixedThreadPool(32);

        try {
            check(Objects.equals(result(cache.query("a")), "old"),
                    "Initial value before concurrent refresh");

            pause(500);

            List<Future<Future<String>>> requests = new ArrayList<>();
            List<Future<String>> futures = new ArrayList<>();

            for (int i = 0; i < 100; i++) {
                requests.add(pool.submit(() -> {
                    start.await();
                    return cache.query("a");
                }));
            }

            start.countDown();

            for (Future<Future<String>> request : requests) {
                futures.add(request.get(3, TimeUnit.SECONDS));
            }

            check(started.await(3, TimeUnit.SECONDS),
                    "Expired entry starts a refresh");

            check(calls.get() == 2,
                    "100 requests for expired entry share one refresh");

            release.countDown();

            boolean same = true;

            for (Future<String> future : futures) {
                if (!Objects.equals(result(future), "new")) {
                    same = false;
                }
            }

            check(same, "All refresh requests receive the new value");
            check(calls.get() == 2, "No duplicate refreshes");
        } finally {
            start.countDown();
            release.countDown();
            pool.shutdownNow();
        }
    }

    private static void repeatedTimeoutTest() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch release = new CountDownLatch(1);

        Cache cache = new CoalescingCache(name -> {
            int attempt = calls.incrementAndGet();

            if (attempt == 1) {
                return "original";
            }

            if (attempt <= 4) {
                await(release);
                return "late-" + attempt;
            }

            return "updated";
        }, Duration.ofMillis(600), Duration.ofMillis(250));

        try {
            check(Objects.equals(result(cache.query("a")), "original"),
                    "Initial value before repeated timeouts");

            pause(800);

            for (int i = 1; i <= 3; i++) {
                check(Objects.equals(result(cache.query("a")), "original"),
                        "Stale value preserved after timeout " + i);
            }

            check(calls.get() == 4,
                    "Each timeout allows another fetch");

            check(Objects.equals(result(cache.query("a")), "updated"),
                    "Recovery after repeated timeouts");

            release.countDown();
            pause(100);

            check(Objects.equals(result(cache.query("a")), "updated"),
                    "Multiple late responses cannot overwrite cache");
        } finally {
            release.countDown();
        }
    }

    private static void concurrentFailureTest(boolean hasStale)
            throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        int failedAttempt = hasStale ? 2 : 1;

        Cache cache = new CoalescingCache(name -> {
            int attempt = calls.incrementAndGet();

            if (hasStale && attempt == 1) {
                return "original";
            }

            if (attempt == failedAttempt) {
                started.countDown();
                await(release);
                throw new IOException("Fetch failed");
            }

            return "recovered";
        }, Duration.ofMillis(300), Duration.ofSeconds(10));

        String label = hasStale ? "with stale value" : "without stale value";

        try {
            if (hasStale) {
                result(cache.query("a"));
                pause(500);
            }

            List<Future<String>> futures = new ArrayList<>();
            futures.add(cache.query("a"));

            check(started.await(3, TimeUnit.SECONDS),
                    "Concurrent failure fetch started " + label);

            for (int i = 1; i < 100; i++) {
                futures.add(cache.query("a"));
            }

            check(calls.get() == failedAttempt,
                    "100 requests share failed fetch " + label);

            release.countDown();

            String expected = hasStale ? "original" : null;
            boolean same = true;

            for (Future<String> future : futures) {
                if (!Objects.equals(result(future), expected)) {
                    same = false;
                }
            }

            check(same, "All callers receive correct fallback " + label);

            check(Objects.equals(result(cache.query("a")), "recovered"),
                    "Retry succeeds after shared failure " + label);
        } finally {
            release.countDown();
        }
    }

    public static void main(String[] args) throws Exception {
        basicTest();
        concurrentTest();
        failureTest();
        firstFailureTest();
        timeoutTest();
        ttlTest();
        cancellationTest();
        expiredConcurrentTest();
        repeatedTimeoutTest();
        concurrentFailureTest(true);
        concurrentFailureTest(false);

        System.out.println();
        System.out.println("All " + passed + " checks passed.");
    }
}
