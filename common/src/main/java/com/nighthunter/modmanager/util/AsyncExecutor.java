package com.nighthunter.modmanager.util;

import com.nighthunter.modmanager.Constants;

import java.util.concurrent.*;

/**
 * Manages thread pools for async operations.
 */
public class AsyncExecutor {
    private static final ExecutorService IO_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ModManager-IO");
        t.setDaemon(true);
        return t;
    });

    private static final ScheduledExecutorService SCHEDULER = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "ModManager-Scheduler");
        t.setDaemon(true);
        return t;
    });

    private AsyncExecutor() {}

    public static CompletableFuture<Void> runAsync(Runnable task) {
        return CompletableFuture.runAsync(task, IO_EXECUTOR);
    }

    public static <T> CompletableFuture<T> supplyAsync(Callable<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, IO_EXECUTOR);
    }

    public static ScheduledFuture<?> schedule(Runnable task, long delay, TimeUnit unit) {
        return SCHEDULER.schedule(task, delay, unit);
    }

    public static ExecutorService getExecutor() {
        return IO_EXECUTOR;
    }

    public static void shutdown() {
        Constants.LOG.info("Shutting down ModManager executors...");
        IO_EXECUTOR.shutdown();
        SCHEDULER.shutdown();
        try {
            if (!IO_EXECUTOR.awaitTermination(5, TimeUnit.SECONDS)) {
                IO_EXECUTOR.shutdownNow();
            }
            if (!SCHEDULER.awaitTermination(5, TimeUnit.SECONDS)) {
                SCHEDULER.shutdownNow();
            }
        } catch (InterruptedException e) {
            IO_EXECUTOR.shutdownNow();
            SCHEDULER.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
