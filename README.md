# Concurrent Coalescing Cache

A Java cache for asynchronous string lookups. Callers asking for the same missing or expired key share one active fetch attempt. On timeout, exception, or a null response, the cache returns the last successful value when one exists and lets a future query retry.

## Entry lifecycle

```mermaid
flowchart LR
    Q[Query] --> F{Fresh value?}
    F -->|Yes| Hit[Completed future]
    F -->|No| A{Current fetch attempt?}
    A -->|Yes| Join[Join the attempt]
    A -->|No| Install[Atomically install one attempt]
    Install --> Worker[Fetch on a worker]
    Worker --> Complete[Publish value or fallback]
    Complete --> Callers[Complete waiting callers]
```

- A `ConcurrentHashMap` stores immutable entry snapshots with the value, its last successful receipt time, and the current attempt. `putIfAbsent` and conditional `replace` let one contender install an attempt without a cache-wide lock.
- Each caller gets a dependent `CompletableFuture`, so cancellation by one caller leaves the shared work and other callers intact. A cached worker pool executes fetches, while a scheduled executor manages deadlines.
- The timeout starts when the worker begins the fetch. A query can also close an overdue attempt before the timer runs. Completion checks the attempt's identity and conditionally replaces the current entry, so a result arriving after an attempt was closed cannot overwrite a later one.
- TTL uses monotonic time since the last successful fetch. Failed attempts preserve that timestamp, making the previous value available as a fallback without making it fresh again. An initial failure returns `null`.

## Build and run

Use Linux, GNU Make, and JDK 11 or later. The framework JAR contains the course-provided `Cache` and `FetchService` interfaces.

```sh
make -C framework
make -C solution
make -C solution run
```

The bundled driver simulates fetch latency and issues 100 overlapping queries. Each result row shows query time, request ID, key, value, and return time. Values and row order vary between runs.

## Tests

Compile the existing standalone test runner against the two build directories:

```sh
mkdir -p solution/build/test
javac -cp 'solution/build:framework/build/cache-framework.jar' -d solution/build/test \
  solution/src/main/java/edu/wm/csci/os/cache/CacheTest.java
java -cp 'solution/build/test:solution/build:framework/build/cache-framework.jar' \
  edu.wm.csci.os.cache.CacheTest
```

The coursework report records an increase from 36 to 56 checks and six successful runs of the expanded suite. The archived source includes the expanded suite. Cases cover coalescing during misses and refreshes, caller cancellation, timeouts, late results, and fallback after repeated failures.

In a fresh Debian Linux build with JDK 21, six new runs each passed all 56 checks. The demonstration driver also produced all 100 result rows.

## Engineering considerations

A timeout completes the waiting futures but leaves the underlying fetch running if it is still blocked. Repeated timeouts or requests for many distinct keys can consume worker threads. TTL is checked on access, and the cache has no entry eviction or explicit executor shutdown API. Close to a deadline, the timeout handler can win the update race even if the fetch returned before its worker could publish the result.

## Coursework and attribution

Completed at William & Mary. The course supplied the cache interfaces and driver scaffold. The coursework implementation and expanded standalone tests drew on AI-assisted code and review. The student validated the implementation and added concurrent refresh, timeout, and exception cases.
