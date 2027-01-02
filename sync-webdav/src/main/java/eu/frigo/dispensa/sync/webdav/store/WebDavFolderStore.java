package eu.frigo.dispensa.sync.webdav.store;

import android.util.Log;
import androidx.annotation.Nullable;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import eu.frigo.dispensa.sync.core.engine.SyncHttpException;
import eu.frigo.dispensa.sync.core.store.SharedFolderStore;
import eu.frigo.dispensa.sync.webdav.client.WebDavClient;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Single;
import okhttp3.Response;

/**
 * WebDAV implementation of SharedFolderStore.
 */
public class WebDavFolderStore implements SharedFolderStore {
    private static final String TAG = "WebDavFolderStore";
    private static final Pattern STATUS_404_PATTERN =
            Pattern.compile("<(?:[a-zA-Z0-9_-]+:)?status>\\s*HTTP/\\d(?:\\.\\d)?\\s+404\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern STATUS_2XX_PATTERN =
            Pattern.compile("<(?:[a-zA-Z0-9_-]+:)?status>\\s*HTTP/\\d(?:\\.\\d)?\\s+2\\d\\d\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern RESPONSE_BLOCK_PATTERN =
            Pattern.compile("<(?:[a-zA-Z0-9_-]+:)?response\\b[^>]*>(.*?)</(?:[a-zA-Z0-9_-]+:)?response>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern HREF_PATTERN =
            Pattern.compile("<(?:[a-zA-Z0-9_-]+:)?href>([^<]+)</(?:[a-zA-Z0-9_-]+:)?href>", Pattern.CASE_INSENSITIVE);
    private static final Pattern COLLECTION_PATTERN =
            Pattern.compile("<(?:[a-zA-Z0-9_-]+:)?collection\\s*/?>", Pattern.CASE_INSENSITIVE);

    private final WebDavClient client;

    public WebDavFolderStore(WebDavClient client) {
        this.client = client;
    }

    @Override
    public String getProviderId() {
        return "webdav";
    }

    @Override
    public Single<Boolean> isAvailable() {
        return Single.fromCallable(() -> {
            try (Response response = client.propfind("")) {
                int code = response.code();
                if (code == 401 || code == 403 || code == 429) {
                    throw new SyncHttpException(code, "WebDAV server returned HTTP " + code + " during availability check");
                }
                return response.isSuccessful() || code == 207 || code == 404;
            } catch (SyncHttpException e) {
                throw e;
            } catch (Exception e) {
                Log.w(TAG, "WebDAV availability check failed", e);
                return false;
            }
        });
    }

    @Override
    public Completable ensureFolder(String relativePath) {
        return Completable.fromAction(() -> ensureFolderInternal(relativePath));
    }

    private void ensureFolderInternal(String relativePath) throws IOException {
        if (relativePath == null) return;
        String clean = trimSlashes(relativePath);
        if (clean.isEmpty()) return;

        String[] rawParts = clean.split("/");
        List<String> parts = new ArrayList<>(rawParts.length);
        for (String part : rawParts) {
            if (!part.isEmpty()) {
                parts.add(part);
            }
        }
        if (parts.isEmpty()) return;

        // Fast-path: for nested paths, check the full target folder first in 1 round-trip
        boolean targetKnownMissing = false;
        if (parts.size() > 1) {
            if (checkResourceExists(clean + "/", true)) {
                Log.d(TAG, "ensureFolder fast-path target=" + clean + " exists=true");
                return;
            }
            targetKnownMissing = true;
        }

        StringBuilder currentPath = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (currentPath.length() > 0) {
                currentPath.append("/");
            }
            currentPath.append(parts.get(i));
            String pathStr = currentPath.toString();

            boolean isLast = (i == parts.size() - 1);
            boolean folderExists = !(isLast && targetKnownMissing) && checkResourceExists(pathStr + "/", true);
            Log.d(TAG, "ensureFolder segment=" + pathStr + " exists=" + folderExists);
            if (!folderExists) {
                createDirectoryWithFallback(pathStr);
            }
        }
    }

    private void createDirectoryWithFallback(String pathStr) throws IOException {
        int firstCode;
        String firstMethod;
        String firstBody;
        try (Response response = client.mkcol(pathStr)) {
            firstCode = response.code();
            firstMethod = response.request().method();
            if (firstCode == 201 && "MKCOL".equalsIgnoreCase(firstMethod)) {
                Log.d(TAG, "MKCOL " + pathStr + " -> HTTP 201");
                return;
            }
            firstBody = readSnippet(response);
            Log.w(TAG, "MKCOL " + pathStr + " -> HTTP " + firstCode + " (finalMethod=" + firstMethod
                    + ", contentType=" + response.header("Content-Type") + ", body=" + firstBody + ")");
            if (isValidMkcolSuccess(response, firstBody) && checkResourceExists(pathStr + "/", true)) {
                return;
            }
        }

        if (firstCode == 405 && checkResourceExists(pathStr + "/", true)) {
            return;
        }

        boolean shouldRetryWithSlash = firstCode == 405
                || firstCode == 301 || firstCode == 302 || firstCode == 307 || firstCode == 308
                || !"MKCOL".equalsIgnoreCase(firstMethod);
        if (shouldRetryWithSlash) {
            Log.w(TAG, "Retrying MKCOL with trailing slash: " + pathStr + "/");
            int retryCode;
            String retryMethod;
            String retryBody;
            try (Response retryResponse = client.mkcol(pathStr + "/")) {
                retryCode = retryResponse.code();
                retryMethod = retryResponse.request().method();
                if (retryCode == 201 && "MKCOL".equalsIgnoreCase(retryMethod)) {
                    Log.d(TAG, "MKCOL " + pathStr + "/ -> HTTP 201");
                    return;
                }
                retryBody = readSnippet(retryResponse);
                Log.w(TAG, "MKCOL " + pathStr + "/ -> HTTP " + retryCode + " (finalMethod=" + retryMethod
                        + ", contentType=" + retryResponse.header("Content-Type") + ", body=" + retryBody + ")");
                if (isValidMkcolSuccess(retryResponse, retryBody) && checkResourceExists(pathStr + "/", true)) {
                    return;
                }
            }
            if (retryCode == 405 && checkResourceExists(pathStr + "/", true)) {
                return;
            }
            throw new IOException("MKCOL " + pathStr + " failed (HTTP " + firstCode
                    + ", retry with trailing slash HTTP " + retryCode + ") and folder does not exist");
        }

        throw new IOException("MKCOL " + pathStr + " failed with HTTP " + firstCode
                + (firstBody.isEmpty() ? "" : " (" + firstBody + ")"));
    }

    private static boolean isValidMkcolSuccess(Response response, String bodySnippet) {
        if (!"MKCOL".equalsIgnoreCase(response.request().method())) {
            return false;
        }
        if (response.code() == 201) {
            return true;
        }
        if (!response.isSuccessful()) {
            return false;
        }
        // PHP/Nextcloud often sends default Content-Type: text/html with an empty body;
        // reject only if an HTML page was actually returned.
        return !(isHtmlResponse(response) && bodySnippet != null && !bodySnippet.isEmpty());
    }

    private static boolean isHtmlResponse(Response response) {
        String contentType = response.header("Content-Type");
        return contentType != null && contentType.toLowerCase(java.util.Locale.ROOT).contains("text/html");
    }

    private static String readSnippet(Response response) {
        try {
            if (response.body() == null) return "";
            String body = response.body().string().replaceAll("\\s+", " ").trim();
            return body.length() > 300 ? body.substring(0, 300) + "..." : body;
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public Completable writeAtomic(String relativePath, byte[] data, @Nullable String expectedEtag) {
        return Completable.fromAction(() -> {
            String path = relativePath.startsWith("/") ? relativePath.substring(1) : relativePath;
            int statusCode;
            String errorBody;
            try (Response response = client.put(path, data, expectedEtag)) {
                if (response.isSuccessful()) {
                    return;
                }
                statusCode = response.code();
                errorBody = readSnippet(response);
            }

            if (statusCode == 412) {
                Log.w(TAG, "PUT " + path + " -> HTTP 412 (expectedEtag=" + expectedEtag + ", body=" + errorBody + ")");
                throw new SyncHttpException(412, "Concurrency conflict (412 Precondition Failed) on " + path);
            }

            if (statusCode == 409) {
                int lastSlash = path.lastIndexOf('/');
                if (lastSlash > 0) {
                    String parentFolder = path.substring(0, lastSlash);
                    Log.w(TAG, "PUT " + path + " returned HTTP 409 (body=" + errorBody
                            + "); ensuring parent folder " + parentFolder + " and retrying");
                    ensureFolderInternal(parentFolder);
                    try (Response retryResponse = client.put(path, data, expectedEtag)) {
                        if (retryResponse.isSuccessful()) {
                            return;
                        }
                        int retryCode = retryResponse.code();
                        String retryBody = readSnippet(retryResponse);
                        Log.e(TAG, "Retry PUT " + path + " failed -> HTTP " + retryCode + " (body=" + retryBody + ")");
                        if (retryCode == 412) {
                            throw new SyncHttpException(412, "Concurrency conflict (412 Precondition Failed) on " + path);
                        }
                        throw new SyncHttpException(retryCode, "Failed to write file " + path + " after ensuring parent folder: HTTP " + retryCode);
                    }
                }
            }

            Log.e(TAG, "PUT " + path + " failed -> HTTP " + statusCode + " (body=" + errorBody + ")");
            throw new SyncHttpException(statusCode, "Failed to write file " + path + ": HTTP " + statusCode);
        });
    }

    @Override
    public Single<byte[]> read(String relativePath) {
        return readWithMeta(relativePath).map(fc -> fc.data);
    }

    @Override
    public Single<FileContent> readWithMeta(String relativePath) {
        return Single.fromCallable(() -> {
            String path = relativePath.startsWith("/") ? relativePath.substring(1) : relativePath;
            try (Response response = client.get(path)) {
                if (response.isSuccessful() && response.body() != null) {
                    String etag = response.header("ETag");
                    return new FileContent(response.body().bytes(), etag);
                } else if (response.code() == 404) {
                    throw new FileNotFoundException("File not found on WebDAV: " + path);
                } else {
                    throw new SyncHttpException(response.code(), "Failed to read " + path + ": HTTP " + response.code());
                }
            }
        });
    }

    @Override
    public Single<Boolean> exists(String relativePath) {
        return Single.fromCallable(() -> {
            String clean = relativePath.startsWith("/") ? relativePath.substring(1) : relativePath;
            if (clean.isEmpty()) return true;

            boolean endsWithSlash = clean.endsWith("/");
            if (!endsWithSlash) {
                try (Response response = client.head(clean)) {
                    if (response.isSuccessful()) {
                        return true;
                    }
                    if (response.code() != 404 && response.code() != 405 && response.code() != 501) {
                        throw new SyncHttpException(response.code(), "HTTP " + response.code() + " during HEAD on " + clean);
                    }
                }
                // Check via PROPFIND (supports both files and folders without trailing slash)
                if (checkResourceExists(clean, false)) {
                    return true;
                }
                return checkResourceExists(clean + "/", true);
            } else {
                return checkResourceExists(clean, true);
            }
        });
    }

    private boolean checkResourceExists(String path, boolean isFolder) throws IOException {
        try (Response response = client.propfind(path, "0")) {
            int code = response.code();
            if (code == 404) {
                Log.d(TAG, "PROPFIND " + path + " -> HTTP 404 (not found)");
                return false;
            }
            if (code == 207) {
                String body = response.body() != null ? response.body().string() : "";
                boolean exists = isResourcePresentInMultistatus(body, path);
                String snippet = body.replaceAll("\\s+", " ").trim();
                if (snippet.length() > 300) snippet = snippet.substring(0, 300) + "...";
                Log.d(TAG, "PROPFIND " + path + " -> HTTP 207 (exists=" + exists + ", body=" + snippet + ")");
                return exists;
            }
            if (response.isSuccessful()) {
                if (isHtmlResponse(response)) {
                    throw new IOException("Unexpected HTML response (HTTP " + code + ") during PROPFIND on " + path + " (isFolder=" + isFolder + ")");
                }
                Log.d(TAG, "PROPFIND " + path + " -> HTTP " + code + " (contentType=" + response.header("Content-Type") + ", exists=true)");
                return true;
            }
            throw new SyncHttpException(code, "HTTP " + code + " during PROPFIND on " + path + " (isFolder=" + isFolder + ")");
        }
    }

    private boolean isResourcePresentInMultistatus(String body, String requestedPath) {
        if (body == null || body.trim().isEmpty()) {
            return false;
        }
        if (!STATUS_2XX_PATTERN.matcher(body).find()) {
            return false;
        }
        String cleanRequested = trimSlashes(requestedPath);
        if (cleanRequested.isEmpty()) {
            return true;
        }
        String expectedName = cleanRequested.contains("/")
                ? cleanRequested.substring(cleanRequested.lastIndexOf('/') + 1)
                : cleanRequested;

        Matcher hrefMatcher = HREF_PATTERN.matcher(body);
        boolean foundAnyHref = false;
        while (hrefMatcher.find()) {
            foundAnyHref = true;
            String rawHref = hrefMatcher.group(1);
            if (rawHref == null) continue;
            try {
                String decoded = trimTrailingSlashes(java.net.URLDecoder.decode(rawHref, "UTF-8"));
                if (decoded.equals(expectedName) || decoded.endsWith("/" + expectedName)) {
                    return true;
                }
            } catch (Exception ignored) {
                String trimmed = trimTrailingSlashes(rawHref);
                if (trimmed.equals(expectedName) || trimmed.endsWith("/" + expectedName)) {
                    return true;
                }
            }
        }
        // If no <href> element was present in the multistatus body, fall back to status check
        return !foundAnyHref;
    }

    private static String trimSlashes(@Nullable String path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        int start = 0;
        int end = path.length();
        while (start < end && path.charAt(start) == '/') {
            start++;
        }
        while (end > start && path.charAt(end - 1) == '/') {
            end--;
        }
        return path.substring(start, end);
    }

    private static String trimTrailingSlashes(@Nullable String path) {
        if (path == null || path.isEmpty()) {
            return "";
        }
        int end = path.length();
        while (end > 0 && path.charAt(end - 1) == '/') {
            end--;
        }
        return path.substring(0, end);
    }

    @Override
    public Single<List<String>> listFiles(String folderRelativePath) {
        return Single.fromCallable(() -> {
            String path = folderRelativePath.startsWith("/") ? folderRelativePath.substring(1) : folderRelativePath;
            if (!path.endsWith("/") && !path.isEmpty()) {
                path = path + "/";
            }
            List<String> results = new ArrayList<>();
            try (Response response = client.propfind(path, "1")) {
                if (response.code() == 404) {
                    return results;
                }
                if (!response.isSuccessful() && response.code() != 207) {
                    throw new SyncHttpException(response.code(), "Failed to list files for " + path + ": HTTP " + response.code());
                }
                if (response.body() != null) {
                    String xml = response.body().string();
                    String cleanFolder = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
                    String folderName = cleanFolder.contains("/") ? cleanFolder.substring(cleanFolder.lastIndexOf("/") + 1) : cleanFolder;

                    Matcher blockMatcher = RESPONSE_BLOCK_PATTERN.matcher(xml);
                    boolean foundBlocks = false;
                    while (blockMatcher.find()) {
                        foundBlocks = true;
                        String block = blockMatcher.group(1);
                        if (block == null) continue;
                        if (COLLECTION_PATTERN.matcher(block).find() || STATUS_404_PATTERN.matcher(block).find()) {
                            continue;
                        }
                        Matcher hrefMatcher = HREF_PATTERN.matcher(block);
                        if (hrefMatcher.find()) {
                            addHrefFileIfValid(hrefMatcher.group(1), folderName, results);
                        }
                    }

                    if (!foundBlocks) {
                        Matcher hrefMatcher = HREF_PATTERN.matcher(xml);
                        while (hrefMatcher.find()) {
                            addHrefFileIfValid(hrefMatcher.group(1), folderName, results);
                        }
                    }
                }
            }
            return results;
        });
    }

    private void addHrefFileIfValid(String href, String folderName, List<String> results) throws Exception {
        if (href == null) return;
        String decoded = java.net.URLDecoder.decode(href, "UTF-8");
        if (decoded.endsWith("/")) return;

        String fileName = decoded;
        if (fileName.contains("/")) {
            fileName = fileName.substring(fileName.lastIndexOf("/") + 1);
        }
        if (fileName.equals(folderName)) return;

        if (!fileName.isEmpty() && !results.contains(fileName)) {
            results.add(fileName);
        }
    }

    @Override
    public Completable deleteFile(String relativePath) {
        return Completable.fromAction(() -> {
            String path = relativePath.startsWith("/") ? relativePath.substring(1) : relativePath;
            try (Response response = client.delete(path)) {
                if (!response.isSuccessful() && response.code() != 404) {
                    throw new SyncHttpException(response.code(), "Failed to delete " + path + ": HTTP " + response.code());
                }
            }
        });
    }

    @Override
    public Completable deleteFolder(String folderRelativePath) {
        String clean = folderRelativePath.startsWith("/") ? folderRelativePath.substring(1) : folderRelativePath;
        if (!clean.isEmpty() && !clean.endsWith("/")) {
            clean = clean + "/";
        }
        return deleteFile(clean);
    }
}
