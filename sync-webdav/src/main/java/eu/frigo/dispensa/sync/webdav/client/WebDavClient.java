package eu.frigo.dispensa.sync.webdav.client;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.Credentials;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class WebDavClient {
    private final OkHttpClient okHttpClient;
    private final String baseUrl;
    private final String authHeader;

    public WebDavClient(String baseUrl, String username, String password) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl : baseUrl + "/";
        String plainPass = eu.frigo.dispensa.sync.core.crypto.CredentialCipher.decryptIfNeeded(password);
        this.authHeader = Credentials.basic(username != null ? username : "", plainPass != null ? plainPass : "");
        this.okHttpClient = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build();
    }

    public Response get(String path) throws IOException {
        Request request = new Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", authHeader)
                // Evita che server/reverse proxy applichino gzip modificando l'ETag (causa tipica di 412 su If-Match)
                .header("Accept-Encoding", "identity")
                .get()
                .build();
        return okHttpClient.newCall(request).execute();
    }

    public Response put(String path, byte[] content, String eTag) throws IOException {
        Request.Builder builder = new Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", authHeader)
                .put(RequestBody.create(content, MediaType.parse("application/json")));

        String normalizedEtag = normalizeIfMatchEtag(eTag);
        if (normalizedEtag != null) {
            builder.header("If-Match", normalizedEtag);
        }

        return okHttpClient.newCall(builder.build()).execute();
    }

    public static String normalizeIfMatchEtag(String eTag) {
        if (eTag == null) return null;
        String normalized = eTag.trim();
        if (normalized.startsWith("W/") || normalized.startsWith("w/")) {
            normalized = normalized.substring(2).trim();
        }
        normalized = normalized.replace("-gzip\"", "\"");
        return normalized.isEmpty() ? null : normalized;
    }

    public Response head(String path) throws IOException {
        Request request = new Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", authHeader)
                .head()
                .build();
        return okHttpClient.newCall(request).execute();
    }

    public Response propfind(String path) throws IOException {
        return propfind(path, "0");
    }

    public Response propfind(String path, String depth) throws IOException {
        Request request = new Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", authHeader)
                .method("PROPFIND", null)
                .header("Depth", depth != null ? depth : "0")
                .build();
        return okHttpClient.newCall(request).execute();
    }

    public Response delete(String path) throws IOException {
        Request request = new Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", authHeader)
                .delete()
                .build();
        return okHttpClient.newCall(request).execute();
    }

    public Response mkcol(String path) throws IOException {
        Request request = new Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", authHeader)
                .method("MKCOL", null)
                .build();
        return okHttpClient.newCall(request).execute();
    }
}
