package eu.frigo.dispensa.sync.webdav.client;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.Connection;
import okhttp3.Credentials;
import okhttp3.Dns;
import okhttp3.HttpUrl;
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
        this(baseUrl, username, password, (String) null, Dns.SYSTEM);
    }

    public WebDavClient(String baseUrl, String username, String password, String trustedCertSha256) {
        this(baseUrl, username, password, trustedCertSha256, Dns.SYSTEM);
    }

    WebDavClient(String baseUrl, String username, String password, Dns dns) {
        this(baseUrl, username, password, null, dns);
    }

    WebDavClient(String baseUrl, String username, String password, String trustedCertSha256, Dns dns) {
        String safeBase = baseUrl != null ? baseUrl : "";
        this.baseUrl = safeBase.endsWith("/") ? safeBase : safeBase + "/";
        String plainPass = eu.frigo.dispensa.sync.core.crypto.CredentialCipher.decryptIfNeeded(password);
        this.authHeader = Credentials.basic(username != null ? username : "", plainPass != null ? plainPass : "");

        HttpUrl parsedBase = HttpUrl.parse(this.baseUrl);
        boolean isCleartextBase = parsedBase != null && !parsedBase.isHttps();
        Dns effectiveDns = dns != null ? dns : Dns.SYSTEM;

        OkHttpClient.Builder clientBuilder = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .addInterceptor(chain -> {
                    Request request = chain.request();
                    if (!WebDavUrlPolicy.isAllowed(request.url())) {
                        throw new IOException("Cleartext HTTP is only allowed for local network addresses: " + request.url().host());
                    }
                    return chain.proceed(request);
                })
                .addNetworkInterceptor(chain -> {
                    Request request = chain.request();
                    if (!request.isHttps()) {
                        Connection connection = chain.connection();
                        InetSocketAddress socketAddress = connection != null ? connection.route().socketAddress() : null;
                        InetAddress remoteAddress = socketAddress != null ? socketAddress.getAddress() : null;
                        if (!WebDavUrlPolicy.isLocalAddress(remoteAddress)) {
                            throw new IOException("Cleartext HTTP connection blocked for non-local resolved address: "
                                    + (remoteAddress != null ? remoteAddress.getHostAddress() : request.url().host()));
                        }
                    }
                    return chain.proceed(request);
                });

        if (isCleartextBase) {
            clientBuilder.dns(hostname -> {
                List<InetAddress> resolved = effectiveDns.lookup(hostname);
                if (!WebDavUrlPolicy.isLocalHost(hostname)) {
                    return resolved;
                }
                List<InetAddress> localOnly = new ArrayList<>();
                for (InetAddress address : resolved) {
                    if (WebDavUrlPolicy.isLocalAddress(address)) {
                        localOnly.add(address);
                    }
                }
                if (localOnly.isEmpty()) {
                    throw new UnknownHostException("Cleartext HTTP blocked: host '" + hostname + "' did not resolve to a local address");
                }
                return localOnly;
            });
        } else {
            clientBuilder.dns(effectiveDns);
        }

        if (parsedBase != null && parsedBase.isHttps()) {
            javax.net.ssl.X509TrustManager systemTm = WebDavTrustManager.createSystemDefaultTrustManager();
            WebDavTrustManager trustManager = new WebDavTrustManager(
                    systemTm,
                    parsedBase.host(),
                    parsedBase.port(),
                    trustedCertSha256
            );
            clientBuilder.sslSocketFactory(trustManager.createSslSocketFactory(), trustManager);
            clientBuilder.hostnameVerifier(trustManager.createHostnameVerifier());
        }

        this.okHttpClient = clientBuilder.build();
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
