package com.nighthunter.modmanager.api;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.nighthunter.modmanager.Constants;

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
import java.util.function.Consumer;

/**
 * Base HTTP client with common functionality for API requests.
 */
public abstract class ApiClient {
    protected static final Gson GSON = new GsonBuilder().create();

    protected static final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    protected static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    protected CompletableFuture<String> get(String url, Map<String, String> headers) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", Constants.USER_AGENT)
                    .GET()
                    .timeout(REQUEST_TIMEOUT);

                headers.forEach(builder::header);

                HttpRequest request = builder.build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    return response.body();
                } else if (response.statusCode() == 429) {
                    throw new ApiRateLimitException("Rate limited by API");
                } else {
                    throw new ApiException("HTTP " + response.statusCode() + ": " + response.body());
                }
            } catch (IOException | InterruptedException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new ApiException("Request failed: " + e.getMessage(), e);
            }
        });
    }

    protected CompletableFuture<String> post(String url, String body, Map<String, String> headers) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", Constants.USER_AGENT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .timeout(REQUEST_TIMEOUT);

                headers.forEach(builder::header);

                HttpRequest request = builder.build();
                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    return response.body();
                } else if (response.statusCode() == 429) {
                    throw new ApiRateLimitException("Rate limited by API");
                } else {
                    throw new ApiException("HTTP " + response.statusCode() + ": " + response.body());
                }
            } catch (IOException | InterruptedException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new ApiException("Request failed: " + e.getMessage(), e);
            }
        });
    }

    protected CompletableFuture<Path> downloadFile(String url, Path targetPath, Consumer<DownloadProgress> progressCallback) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                Files.createDirectories(targetPath.getParent());
                Path tempFile = targetPath.resolveSibling(targetPath.getFileName() + ".tmp");

                HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", Constants.USER_AGENT)
                    .GET()
                    .timeout(Duration.ofMinutes(5))
                    .build();

                HttpResponse<Path> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofFile(tempFile));

                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    Files.move(tempFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
                    if (progressCallback != null) {
                        long fileSize = Files.size(targetPath);
                        progressCallback.accept(new DownloadProgress(fileSize, fileSize, "Complete"));
                    }
                    return targetPath;
                } else {
                    Files.deleteIfExists(tempFile);
                    throw new ApiException("Download failed with HTTP " + response.statusCode());
                }
            } catch (IOException | InterruptedException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new ApiException("Download failed: " + e.getMessage(), e);
            }
        });
    }

    protected <T> T parseJson(String json, Class<T> type) {
        return GSON.fromJson(json, type);
    }

    public record DownloadProgress(long bytesDownloaded, long totalBytes, String status) {
        public double getProgress() {
            if (totalBytes <= 0) return -1;
            return (double) bytesDownloaded / totalBytes;
        }
    }

    public static class ApiException extends RuntimeException {
        public ApiException(String message) {
            super(message);
        }

        public ApiException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class ApiRateLimitException extends ApiException {
        public ApiRateLimitException(String message) {
            super(message);
        }
    }
}
