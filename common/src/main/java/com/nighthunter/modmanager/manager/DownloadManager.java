package com.nighthunter.modmanager.manager;

import com.nighthunter.modmanager.Constants;
import com.nighthunter.modmanager.util.AsyncExecutor;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Manages file downloads with progress tracking and cancellation support.
 */
public class DownloadManager {
    public static final DownloadManager INSTANCE = new DownloadManager();

    private static final int MAX_CONCURRENT_DOWNLOADS = 3;
    private static final int BUFFER_SIZE = 8192;

    private final Map<String, DownloadTask> activeDownloads = new ConcurrentHashMap<>();
    private final HttpClient httpClient;

    private DownloadManager() {
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .executor(AsyncExecutor.getExecutor())
            .build();
    }

    public CompletableFuture<Path> download(String url, Path targetPath, String taskId, Consumer<DownloadProgress> progressCallback) {
        if (activeDownloads.size() >= MAX_CONCURRENT_DOWNLOADS) {
            return CompletableFuture.failedFuture(new DownloadException("Too many concurrent downloads"));
        }

        if (activeDownloads.containsKey(taskId)) {
            return CompletableFuture.failedFuture(new DownloadException("Download already in progress: " + taskId));
        }

        DownloadTask task = new DownloadTask(taskId, url, targetPath, progressCallback);
        activeDownloads.put(taskId, task);

        return task.start().whenComplete((result, error) -> activeDownloads.remove(taskId));
    }

    public boolean cancelDownload(String taskId) {
        DownloadTask task = activeDownloads.get(taskId);
        if (task != null) {
            task.cancel();
            activeDownloads.remove(taskId);
            return true;
        }
        return false;
    }

    public boolean isDownloading(String taskId) {
        return activeDownloads.containsKey(taskId);
    }

    public int getActiveDownloadCount() {
        return activeDownloads.size();
    }

    private class DownloadTask {
        private final String taskId;
        private final String url;
        private final Path targetPath;
        private final Consumer<DownloadProgress> progressCallback;
        private volatile boolean cancelled = false;

        DownloadTask(String taskId, String url, Path targetPath, Consumer<DownloadProgress> progressCallback) {
            this.taskId = taskId;
            this.url = url;
            this.targetPath = targetPath;
            this.progressCallback = progressCallback;
        }

        CompletableFuture<Path> start() {
            return AsyncExecutor.supplyAsync(this::executeDownload);
        }

        private Path executeDownload() throws IOException, InterruptedException {
            Files.createDirectories(targetPath.getParent());
            Path tempFile = targetPath.resolveSibling(targetPath.getFileName() + ".tmp");

            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", Constants.USER_AGENT)
                .GET()
                .timeout(Duration.ofMinutes(10))
                .build();

            HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("HTTP " + response.statusCode());
            }

            long contentLength = response.headers().firstValueAsLong("Content-Length").orElse(-1);

            try (InputStream in = response.body();
                 var out = Files.newOutputStream(tempFile)) {

                byte[] buffer = new byte[BUFFER_SIZE];
                long downloaded = 0;
                int read;
                long lastUpdate = 0;

                while ((read = in.read(buffer)) != -1) {
                    if (cancelled) {
                        Files.deleteIfExists(tempFile);
                        throw new IOException("Download cancelled");
                    }

                    out.write(buffer, 0, read);
                    downloaded += read;

                    long now = System.currentTimeMillis();
                    if (now - lastUpdate > 100) {
                        lastUpdate = now;
                        notifyProgress(downloaded, contentLength, "Downloading...");
                    }
                }
            }

            Files.move(tempFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
            notifyProgress(contentLength, contentLength, "Complete");

            Constants.LOG.info("Downloaded: {} -> {}", url, targetPath);
            return targetPath;
        }

        private void notifyProgress(long downloaded, long total, String status) {
            if (progressCallback != null) {
                progressCallback.accept(new DownloadProgress(taskId, downloaded, total, status));
            }
        }

        void cancel() {
            this.cancelled = true;
        }
    }

    public record DownloadProgress(String taskId, long bytesDownloaded, long totalBytes, String status) {
        public double getProgress() {
            if (totalBytes <= 0) return -1;
            return (double) bytesDownloaded / totalBytes;
        }

        public int getProgressPercent() {
            double progress = getProgress();
            return progress < 0 ? -1 : (int) (progress * 100);
        }

        public String getFormattedSize() {
            return formatBytes(bytesDownloaded) + " / " + formatBytes(totalBytes);
        }

        private static String formatBytes(long bytes) {
            if (bytes < 0) return "?";
            if (bytes >= 1_000_000) return String.format("%.1f MB", bytes / 1_000_000.0);
            if (bytes >= 1_000) return String.format("%.1f KB", bytes / 1_000.0);
            return bytes + " B";
        }
    }

    public static class DownloadException extends RuntimeException {
        public DownloadException(String message) {
            super(message);
        }
    }
}
