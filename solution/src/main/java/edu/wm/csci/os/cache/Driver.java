package edu.wm.csci.os.cache;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Driver for testing the Cache implementation.
 *
 * This class implements FetchService with configurable delays and creates
 * a thread pool to execute concurrent queries against the cache.  This is the 
 * TEST driver for your implementation.  What is here works fine, and is a good
 * starting point, but you should modify the configuration constants and the
 * code in order to test your implementation.  You probably should write multiple
 * test drivers yourself.  We will use a different driver program for grading.
 * 
 * Your solution is CoalescingCache.java, which is what you will submit.  
 * 
 */
public class Driver implements FetchService {
    private final long startTime;
    private final Random random;
    private final Duration minDelay;
    private final Duration maxDelay;

    // Driver Configuration
    private static final int NUM_THREADS = 10;
    private static final int NUM_QUERIES = 100;
    private static final int NUM_UNIQUE_NAMES = 5;
    private static final Duration MIN_DELAY = Duration.ofMillis(100);
    private static final Duration MAX_DELAY = Duration.ofMillis(500);

    // Cache configuration
    private static final Duration TTL = Duration.ofMillis(2000);
    private static final Duration TIMEOUT = Duration.ofMillis(300);

    public Driver(Duration minDelay, Duration maxDelay) {
        this.startTime = System.currentTimeMillis();
        this.random = new Random();
        this.minDelay = minDelay;
        this.maxDelay = maxDelay;
    }

    @Override
    public String fetch(String name) {
        // Simulate fetch delay
        long minDelayMs = minDelay.toMillis();
        long maxDelayMs = maxDelay.toMillis();
        long delay = minDelayMs + (long) (random.nextDouble() * (maxDelayMs - minDelayMs + 1));
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }

        // Return "name-time" where time is seconds since start to 0.1s precision
        double elapsedSeconds = (System.currentTimeMillis() - startTime) / 1000.0;
        return String.format("%s-%.1f", name, elapsedSeconds);
    }

    /**
     * Load a list of common words from a resource file (macos and ubuntu path, at least)
     * Falls back to simple generated names if the file is not available.
     */
    private static List<String> loadWordList(int count) {
        List<String> words = new ArrayList<>();

        // Try to load from a built-in word list using random access
        File wordFile = new File("/usr/share/dict/words");
        if (wordFile.exists() && wordFile.length() > 5000) {
            try (RandomAccessFile randomFile = new RandomAccessFile(wordFile, "r")) {
                long length = randomFile.length();
                Random random = new Random();

                while (words.size() < count) {
                    // Seek to a random position in the file
                    long randomPos = (long) (random.nextDouble() * length * .95);
                    randomFile.seek(randomPos);

                    // Read to the end of the current line to align to line boundary
                    randomFile.readLine();

                    // Read the next complete line
                    String line = randomFile.readLine();
                    if (line != null) {
                        line = line.trim();
                        if (!line.isEmpty() && line.matches("[a-zA-Z]+")) {
                            words.add(line.toLowerCase());
                        }
                    }
                }
            } catch (IOException e) {
                // Fall through to default names
                words.clear();
            }
        }

        // If we don't have enough words, generate simple names
        while (words.size() < count) {
            words.add("page-" + (words.size() + 1));
        }

        return words;
    }

    public static void main(String[] args) {
        // The code below works fine, but you need to modify the Configuration constants
        // and think of more complex test cases.

        Driver driver = new Driver(MIN_DELAY, MAX_DELAY);

        Cache cache = new CoalescingCache(driver, TTL, TIMEOUT);

        // Load word list for random page names
        List<String> names = loadWordList(NUM_UNIQUE_NAMES);
        Random random = new Random();

        // Create thread pool
        ExecutorService executor = Executors.newFixedThreadPool(NUM_THREADS);

        // Submit query tasks
        for (int i = 0; i < NUM_QUERIES; i++) {
            final String name = names.get(random.nextInt(names.size()));
            final int queryId = i;

            executor.submit(() -> {
                double queryTime = (System.currentTimeMillis() - driver.startTime) / 1000.0;
                try {
                    // this driver uses a threadpool and just blocks on the
                    // future 
                    String result = cache.query(name).get();
                    double returnTime = (System.currentTimeMillis() - driver.startTime) / 1000.0;

                    // Output format: queryTime queryId name result returnTime
                    System.out.printf("%.1f %d %s %s %.1f%n",
                        queryTime, queryId, name, result, returnTime);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException e) {
                    System.err.println("Cache query failed");
                    e.getCause().printStackTrace(System.err);
                }
            });

            // Optional: add small delay between query submissions
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        // Shutdown executor and wait for completion
        executor.shutdown();
        try {
            executor.awaitTermination(1, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
