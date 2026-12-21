package fr.robie.craftengineconverter.utils;



import fr.robie.messageflow.logger.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Generic cache for batching objects before processing them.
 * Thread-safe implementation using ConcurrentHashMap with upsert behavior.
 *
 * @param <T> The type of objects to cache
 */
public class TypedCache<T> {
    private final Class<T> type;
    private final Map<String, T> cache;
    private final Consumer<List<T>> batchProcessor;
    private final int maxBatchSize;
    private final Function<T, String> keyExtractor;
    private final AtomicBoolean draining = new AtomicBoolean();
    /** Set while an overflow drain is asked for and has not started, so a burst of adds asks only once. */
    private final AtomicBoolean drainRequested = new AtomicBoolean();
    private volatile int overflowThreshold = Integer.MAX_VALUE;
    private volatile Runnable overflowHandler;

    /** How long a flush waits on a drain already in progress, or retries, before giving up. */
    private static final long FLUSH_TIMEOUT_NANOS = java.util.concurrent.TimeUnit.MINUTES.toNanos(2);
    /** Consecutive failed writes, with no other drain running, after which a flush stops trying. */
    private static final int MAX_FLUSH_FAILURES = 5;
    private static final long FLUSH_RETRY_DELAY_MS = 20L;

    /**
     * Creates a new TypedCache.
     *
     * @param type The class type
     * @param batchProcessor Function to process a batch of objects
     * @param maxBatchSize Maximum number of objects to process per batch
     * @param keyExtractor Function to extract a unique key from an object
     */
    public TypedCache(Class<T> type, Consumer<List<T>> batchProcessor, int maxBatchSize, Function<T, String> keyExtractor) {
        this.type = type;
        this.cache = new ConcurrentHashMap<>();
        this.batchProcessor = batchProcessor;
        this.maxBatchSize = maxBatchSize;
        this.keyExtractor = keyExtractor;
    }

    /**
     * Adds an object to the cache.
     * If an object with the same key already exists, it will be replaced (upsert behavior).
     *
     * @param object The object to cache
     */
    public void add(T object) {
        if (object == null) {
            return;
        }
        this.cache.put(this.keyExtractor.apply(object), object);

        Runnable handler = this.overflowHandler;
        if (handler != null && this.cache.size() >= this.overflowThreshold && !this.draining.get()
                && this.drainRequested.compareAndSet(false, true)) {
            try {
                handler.run();
            } catch (RuntimeException e) {
                this.drainRequested.set(false);
                throw e;
            }
        }
    }

    /**
     * Asks to be drained early once it holds {@code threshold} objects, rather than waiting for the next scheduled
     * save. Without this the buffer only empties on a timer, and anything producing rows faster than one cycle
     * removes them grows without bound - which is precisely what a world-wide conversion does.
     *
     * @param threshold how many pending objects trigger the handler
     * @param handler   runs on the caller's thread; it is expected to schedule the drain elsewhere, not perform it.
     *                  It is not called again until a drain has started.
     */
    public void onOverflow(int threshold, Runnable handler) {
        this.overflowThreshold = threshold;
        this.overflowHandler = handler;
    }

    /**
     * Processes up to maxBatchSize objects from the cache.
     *
     * @return Number of objects processed
     */
    /**
     * Writes out everything pending, a batch at a time, up to {@code maxObjects}.
     * <p>
     * Draining one batch per scheduled save was the whole problem: at 250 rows a minute the buffer could not keep up
     * with a conversion, so it grew for as long as the conversion ran. The cap is here only to stop a single cycle
     * monopolising the database connection.
     *
     * @return how many objects were written
     */
    public int drain(int maxObjects) {
        // Whichever drain runs answers the pending request; past it, a fresh overflow may ask again.
        this.drainRequested.set(false);
        if (!this.draining.compareAndSet(false, true)) {
            return 0;
        }
        try {
            int written = 0;
            while (written < maxObjects && !this.cache.isEmpty()) {
                int batch = this.processBatch();
                if (batch == 0) {
                    break;
                }
                written += batch;
            }
            return written;
        } finally {
            this.draining.set(false);
        }
    }

    /**
     * Processes up to maxBatchSize objects from the cache.
     *
     * @return the number of objects written, or 0 when nothing could be
     */
    public int processBatch() {
        if (this.cache.isEmpty()) {
            return 0;
        }

        List<T> batch = new ArrayList<>();
        List<Map.Entry<String, T>> written = new ArrayList<>();
        int count = 0;

        for (Map.Entry<String, T> entry : this.cache.entrySet()) {
            if (count >= this.maxBatchSize) {
                break;
            }
            batch.add(entry.getValue());
            written.add(Map.entry(entry.getKey(), entry.getValue()));
            count++;
        }

        if (batch.isEmpty()) {
            return 0;
        }

        try {
            this.batchProcessor.accept(batch);
            // Only remove what was written: an add() under the same key while the batch was being inserted replaced
            // the value, and that newer value has not been written yet.
            written.forEach(entry -> this.cache.remove(entry.getKey(), entry.getValue()));
            return batch.size();
        } catch (Exception e) {
            Logger.error(
                "Failed to process batch of " + this.type.getSimpleName() + " objects",
                e
            );
            return 0;
        }
    }

    /**
     * Writes out everything pending, however long that takes. Called at shutdown, where losing rows is the one
     * outcome worth blocking to avoid.
     * <p>
     * A scheduled drain may hold the lock when this runs, which is why it waits rather than returning: {@code
     * drain} declines to run concurrently with itself, and treating that as "nothing left to write" would drop
     * whatever the other drain had not reached. That drain can take a while against a remote database (it writes up
     * to its own cap before letting go), so the wait is bounded by time rather than by a handful of retries. It only
     * gives up early when the writes themselves keep failing.
     */
    public void flush() {
        if (this.cache.isEmpty()) {
            return;
        }

        Logger.info("Flushing " + this.cache.size() + " remaining " + this.type.getSimpleName() + " objects from cache...");
        long deadline = System.nanoTime() + FLUSH_TIMEOUT_NANOS;
        int written = 0;
        int failures = 0;
        while (!this.cache.isEmpty() && System.nanoTime() < deadline && failures < MAX_FLUSH_FAILURES) {
            boolean otherDrainRunning = this.draining.get();
            int batch = this.drain(Integer.MAX_VALUE);
            written += batch;
            if (batch > 0) {
                failures = 0;
                continue;
            }
            if (!otherDrainRunning && !this.draining.get() && !this.cache.isEmpty()) {
                // Nobody else was draining and nothing was written: the batch processor failed.
                failures++;
            }
            try {
                Thread.sleep(FLUSH_RETRY_DELAY_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        if (this.cache.isEmpty()) {
            Logger.info("Finished flushing " + written + " " + this.type.getSimpleName() + " objects.");
        } else {
            Logger.error("Gave up flushing with " + this.cache.size() + " " + this.type.getSimpleName()
                    + " objects still pending; they will not be written.");
        }
    }

    /**
     * Gets the number of objects currently in the cache.
     *
     * @return Cache size
     */
    public int size() {
        return this.cache.size();
    }

    /**
     * Checks if the cache is empty.
     *
     * @return true if empty
     */
    public boolean isEmpty() {
        return this.cache.isEmpty();
    }

    /**
     * Gets the type of objects this cache handles.
     *
     * @return The class type
     */
    public Class<T> getType() {
        return this.type;
    }

    /**
     * Clears all objects from the cache without processing them.
     */
    public void clear() {
        this.cache.clear();
    }
}

