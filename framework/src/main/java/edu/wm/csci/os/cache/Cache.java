package edu.wm.csci.os.cache;

import java.util.concurrent.Future;

/**
 * Cache interface for the coalescing cache project.
 *
 * CoalescingCache must implement this interface to create a thread-safe cache that
 * coalesces concurrent requests for the same resource. Implementations should
 * accept the fetch service, TTL, and timeout in their constructor, with TTL and
 * timeout expressed as {@code java.time.Duration}.
 */
public interface Cache {
    /**
     * Query for a resource by name.
     *
     * This method should:
     * - Return a future containing a cached value if available and not expired (based on TTL)
     * - Fetch the value using FetchService if not cached or expired
     * - Coalesce concurrent requests: if multiple threads query the same name
     *   simultaneously, only one fetch should occur and all threads should
     *   receive the same result
     * - Handle fetch timeout and exceptions: if fetch takes longer than the configured timeout,
     *   return stale cached value (if available), otherwise return null
     *
     * @param name the name of the resource to query
     * @return a future containing the fetched value, cached value, or null if unavailable
     */
    Future<String> query(String name);
}
