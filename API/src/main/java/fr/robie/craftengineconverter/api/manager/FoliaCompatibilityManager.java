package fr.robie.craftengineconverter.api.manager;

import com.tcoded.folialib.FoliaLib;
import com.tcoded.folialib.wrapper.task.WrappedTask;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public record FoliaCompatibilityManager(FoliaLib foliaLib) {
    private static FoliaCompatibilityManager instance;

    public FoliaCompatibilityManager(Plugin plugin) {
        this(new FoliaLib(plugin));
        instance = this;
    }

    public static FoliaCompatibilityManager getInstance() {
        if (instance == null) {
            throw new IllegalStateException("FoliaCompatibilityManager has not been initialized yet.");
        }
        return instance;
    }

    /**
     * Get the FoliaLib instance for direct access if needed.
     */
    @Override
    public FoliaLib foliaLib() {
        return this.foliaLib;
    }

    /**
     * Check if running on Folia.
     */
    public boolean isFolia() {
        return this.foliaLib.isFolia();
    }

    /**
     * Check if running on Paper.
     */
    public boolean isPaper() {
        return this.foliaLib.isPaper();
    }

    /**
     * Check if running on Spigot.
     */
    public boolean isSpigot() {
        return this.foliaLib.isSpigot();
    }

    public boolean isPaperOrFolia() {
        return this.foliaLib.isPaper() || this.foliaLib.isFolia();
    }

    /**
     * Run a task on the next tick.
     * On Folia: Uses GlobalRegionScheduler
     * On Paper/Spigot: Uses main thread scheduler
     */
    public void runNextTick(Runnable task) {
        this.foliaLib.getScheduler().runNextTick(wrappedTask -> task.run());
    }

    /**
     * Run a task asynchronously.
     * Works the same on all platforms.
     */
    public void runAsync(Runnable task) {
        this.foliaLib.getScheduler().runAsync(wrappedTask -> task.run());
    }

    /**
     * Runs a task off the main thread; the future completes when it finishes, exceptionally if it throws. FoliaLib's
     * own future is completed only after the task returns, so a task that threw left it pending for ever, and
     * anything waiting on it with it.
     */
    public CompletableFuture<Void> runAsyncComplatable(Runnable task) {
        CompletableFuture<Void> done = new CompletableFuture<>();
        this.foliaLib.getScheduler().runAsync(wrappedTask -> {
            try {
                task.run();
                done.complete(null);
            } catch (Throwable throwable) {
                done.completeExceptionally(throwable);
            }
        });
        return done;
    }

    /**
     * Run a task after a delay.
     *
     * @param task  The task to run
     * @param delay Delay in ticks
     */
    public void runLater(Runnable task, long delay) {
        this.foliaLib.getScheduler().runLater(wrappedTask -> task.run(), delay);
    }

    public CompletableFuture<Void> runLaterComplatable(Runnable task, long delay) {
        return this.foliaLib.getScheduler().runLater(wrappedTask -> task.run(), delay);
    }

    /**
     * Run a task after a delay asynchronously.
     *
     * @param task  The task to run
     * @param delay Delay in ticks
     */
    public void runLaterAsync(Runnable task, long delay) {
        this.foliaLib.getScheduler().runLaterAsync(wrappedTask -> task.run(), delay);
    }

    /**
     * Run a task after a delay with TimeUnit.
     *
     * @param task  The task to run
     * @param delay Delay amount
     * @param unit  Time unit
     */
    public void runLater(Runnable task, long delay, TimeUnit unit) {
        this.foliaLib.getScheduler().runLater(wrappedTask -> task.run(), delay, unit);
    }

    /**
     * Run a task after a delay asynchronously with TimeUnit.
     *
     * @param task  The task to run
     * @param delay Delay amount
     */
    public void runLaterAsync(Runnable task, long delay, TimeUnit unit) {
        this.foliaLib.getScheduler().runLaterAsync(wrappedTask -> task.run(), delay, unit);
    }

    public CompletableFuture<Void> runLaterAsyncComplatable(Consumer<WrappedTask> task, long delay, TimeUnit unit) {
        return this.foliaLib.getScheduler().runLaterAsync(task, delay, unit);
    }

    public CompletableFuture<Void> runLaterAsyncComplatable(Runnable task, long delay) {
        return this.foliaLib.getScheduler().runLaterAsync(wrappedTask -> task.run(), delay);
    }

    /**
     * Run a task repeatedly at fixed intervals.
     *
     * @param task         The task to run
     * @param initialDelay Initial delay in ticks
     * @param period       Period between executions in ticks
     */
    public void runTimer(Runnable task, long initialDelay, long period) {
        this.foliaLib.getScheduler().runTimer(wrappedTask -> task.run(), initialDelay, period);
    }

    /**
     * Run a task repeatedly at fixed intervals asynchronously.
     *
     * @param task         The task to run
     * @param initialDelay Initial delay in ticks
     * @param period       Period between executions in ticks
     */
    public void runTimerAsync(Runnable task, long initialDelay, long period) {
        this.foliaLib.getScheduler().runTimerAsync(wrappedTask -> task.run(), initialDelay, period);
    }

    public WrappedTask runTimerAsyncWrapped(Runnable task, long initialDelay, long period, TimeUnit unit) {
        return this.foliaLib.getScheduler().runTimerAsync(task, initialDelay, period, unit);
    }

    /**
     * Run a task repeatedly at fixed intervals asynchronously with TimeUnit.
     *
     * @param task         The task to run
     * @param initialDelay Initial delay
     * @param period       Period between executions
     * @param unit         Time unit for both delay and period
     */
    public void runTimerAsync(Runnable task, long initialDelay, long period, TimeUnit unit) {
        this.foliaLib.getScheduler().runTimerAsync(wrappedTask -> task.run(), initialDelay, period, unit);
    }

    public void runTimerAsync(Consumer<WrappedTask> task, long initialDelay, long period, TimeUnit unit) {
        this.foliaLib.getScheduler().runTimerAsync(task, initialDelay, period, unit);
    }

    /**
     * Run a task at a specific location.
     * On Folia: Uses RegionScheduler for the region owning the location
     * On Paper/Spigot: Uses main thread scheduler
     *
     * @param location The location
     * @param task     The task to run
     */
    public void runAtLocation(Location location, Runnable task) {
        this.foliaLib.getScheduler().runAtLocation(location, wrappedTask -> task.run());
    }

    /**
     * Runs a task on the thread that owns {@code location} (its region on Folia, the main thread elsewhere) and
     * completes once it has run. The future completes even when the task throws; the error is logged, so a chain
     * waiting on it cannot stall for ever.
     */
    public CompletableFuture<Void> runAtLocationComplatable(Location location, Runnable task) {
        return this.foliaLib.getScheduler().runAtLocation(location, wrappedTask -> runLogged(task));
    }

    /** As {@link #runAtLocationComplatable(Location, Runnable)}, after {@code delay} ticks. */
    public CompletableFuture<Void> runAtLocationLaterComplatable(Location location, Runnable task, long delay) {
        return this.foliaLib.getScheduler().runAtLocationLater(location, wrappedTask -> runLogged(task), delay);
    }

    private static void runLogged(Runnable task) {
        try {
            task.run();
        } catch (Throwable throwable) {
            fr.robie.messageflow.logger.Logger.error("A scheduled region task failed", throwable);
        }
    }

    /**
     * Run a task for a specific entity.
     * On Folia: Uses EntityScheduler for the entity
     * On Paper/Spigot: Uses main thread scheduler
     *
     * @param entity The entity
     * @param task   The task to run
     */
    public void runAtEntity(Entity entity, Runnable task) {
        this.foliaLib.getScheduler().runAtEntity(entity, wrappedTask -> task.run());
    }

    /**
     * Teleport an entity asynchronously.
     * On Folia: Uses native async teleportation
     * On Paper/Spigot: Falls back to synchronous teleportation on next tick
     *
     * @param entity   The entity to teleport
     * @param location The destination location
     * @return CompletableFuture<Boolean> indicating success
     */
    public CompletableFuture<Boolean> teleportAsync(Entity entity, Location location) {
        return this.foliaLib.getScheduler().teleportAsync(entity, location);
    }

    /**
     * Teleport an entity asynchronously with a specific cause.
     *
     * @param entity   The entity to teleport
     * @param location The destination location
     * @param cause    The teleportation cause
     * @return CompletableFuture<Boolean> indicating success
     */
    public CompletableFuture<Boolean> teleportAsync(Entity entity, Location location, PlayerTeleportEvent.TeleportCause cause) {
        return this.foliaLib.getScheduler().teleportAsync(entity, location, cause);
    }

    /**
     * Teleport a player safely (with appropriate region context).
     * This method ensures the teleportation happens in the correct thread context.
     *
     * @param player   The player to teleport
     * @param location The destination location
     * @return CompletableFuture<Boolean> indicating success
     */
    public CompletableFuture<Boolean> teleportPlayerSafely(Player player, Location location) {
        return this.teleportAsync(player, location, PlayerTeleportEvent.TeleportCause.PLUGIN);
    }

    /**
     * Cancel all tasks associated with this plugin.
     * Should be called during plugin shutdown.
     */
    public void cancelAllTasks() {
        this.foliaLib.getScheduler().cancelAllTasks();
    }

    /**
     * Get platform information for debugging.
     */
    public String getPlatformInfo() {
        if (this.foliaLib.isFolia()) {
            return "Folia (Regionised Multithreading)";
        } else if (this.foliaLib.isPaper()) {
            return "Paper (Single Thread with Folia Compatibility)";
        } else {
            return "Spigot/Bukkit (Single Thread with Folia Compatibility)";
        }
    }

    /**
     * Check if a location is in the current region's thread context (Folia only).
     * On Paper/Spigot, this is whether the caller is on the main thread.
     *
     * @param location The location to check
     * @return true if the current thread owns this location's region
     */
    public boolean isOwnedByCurrentRegion(Location location) {
        if (this.foliaLib.isFolia()) {
            // Use Bukkit.isOwnedByCurrentRegion() on Folia
            try {
                return Bukkit.isOwnedByCurrentRegion(location);
            } catch (Exception e) {
                // Fallback if method doesn't exist in current version
                return true;
            }
        }
        // One main thread owns every region on Paper and Spigot, so an async thread owns none, as Paper's own
        // isOwnedByCurrentRegion also answers.
        return Bukkit.isPrimaryThread();
    }

    /**
     * Check if an entity is in the current region's thread context (Folia only).
     * On Paper/Spigot, this is whether the caller is on the main thread.
     *
     * @param entity The entity to check
     * @return true if the current thread owns this entity's region
     */
    public boolean isOwnedByCurrentRegion(Entity entity) {
        if (this.foliaLib.isFolia()) {
            // Use Bukkit.isOwnedByCurrentRegion() on Folia
            try {
                return Bukkit.isOwnedByCurrentRegion(entity);
            } catch (Exception e) {
                // Fallback if method doesn't exist in current version
                return true;
            }
        }
        // One main thread owns every region on Paper and Spigot, so an async thread owns none, as Paper's own
        // isOwnedByCurrentRegion also answers.
        return Bukkit.isPrimaryThread();
    }
}