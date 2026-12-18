package edu.wm.csci.os.cache;

import java.io.IOException;

/**
 * FetchService interface for retrieving resources.
 *
 * The driver implements this interface to simulate fetching web pages
 * with configurable delays.
 */
public interface FetchService {
    /**
     * Fetch a resource by name.
     *
     * This method simulates fetching a web page. The implementation may
     * introduce a delay to simulate network latency. The returned value
     * includes the name and a timestamp indicating when the fetch completed.
     *
     * @param name the name of the resource to fetch
     * @return a string containing the name and completion time, or null if unavailable
     * @throws IOException if fetching the resource fails
     */
    String fetch(String name) throws IOException;
}
