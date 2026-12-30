package eu.frigo.dispensa.sync.webdav.client;

import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import okhttp3.internal.tls.OkHostnameVerifier;

/**
 * {@link X509TrustManager} that preserves full system CA validation and falls back to an
 * explicit user-pinned SHA-256 fingerprint for self-signed WebDAV certificates.
 */
public final class WebDavTrustManager implements X509TrustManager {
    private final X509TrustManager defaultTrustManager;
    private final String expectedHost;
    private final int expectedPort;
    private final byte[] pinnedSha256;
    private final String normalizedPin;

    public WebDavTrustManager(X509TrustManager defaultTrustManager, String expectedHost, int expectedPort, String pinnedFingerprint) {
        this.defaultTrustManager = defaultTrustManager;
        this.expectedHost = expectedHost != null ? expectedHost : "";
        this.expectedPort = expectedPort > 0 ? expectedPort : 443;
        this.normalizedPin = WebDavCertInfo.normalizeFingerprint(pinnedFingerprint);
        this.pinnedSha256 = WebDavCertInfo.decodeFingerprint(this.normalizedPin);
    }

    public static X509TrustManager createSystemDefaultTrustManager() {
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init((KeyStore) null);
            TrustManager[] trustManagers = tmf.getTrustManagers();
            for (TrustManager tm : trustManagers) {
                if (tm instanceof X509TrustManager) {
                    return (X509TrustManager) tm;
                }
            }
            throw new IllegalStateException("No X509TrustManager found: " + Arrays.toString(trustManagers));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize default X509TrustManager", e);
        }
    }

    public SSLSocketFactory createSslSocketFactory() {
        try {
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new TrustManager[]{this}, null);
            return sslContext.getSocketFactory();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create SSLSocketFactory", e);
        }
    }

    public HostnameVerifier createHostnameVerifier() {
        return (String hostname, SSLSession session) -> {
            if (OkHostnameVerifier.INSTANCE.verify(hostname, session)) {
                return true;
            }
            if (pinnedSha256 == null) {
                return false;
            }
            try {
                Certificate[] peerCerts = session.getPeerCertificates();
                if (peerCerts != null && peerCerts.length > 0 && peerCerts[0] instanceof X509Certificate) {
                    return matchesPinnedFingerprint((X509Certificate) peerCerts[0]);
                }
            } catch (Exception ignored) {
                return false;
            }
            return false;
        };
    }

    public X509TrustManager getDefaultTrustManager() {
        return defaultTrustManager;
    }

    public boolean matchesPinnedFingerprint(X509Certificate cert) {
        if (pinnedSha256 == null || cert == null) return false;
        try {
            byte[] actual = WebDavCertInfo.computeSha256(cert);
            return MessageDigest.isEqual(pinnedSha256, actual);
        } catch (CertificateEncodingException e) {
            return false;
        }
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        defaultTrustManager.checkClientTrusted(chain, authType);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        try {
            defaultTrustManager.checkServerTrusted(chain, authType);
        } catch (CertificateException systemFailure) {
            if (chain == null || chain.length == 0 || chain[0] == null) {
                throw systemFailure;
            }
            X509Certificate leaf = chain[0];
            if (matchesPinnedFingerprint(leaf)) {
                return;
            }
            boolean mismatch = pinnedSha256 != null;
            try {
                WebDavCertInfo info = WebDavCertInfo.fromCertificate(expectedHost, expectedPort, leaf);
                String msg = mismatch
                        ? "Server certificate does not match the pinned fingerprint for " + info.origin
                        : "Untrusted server certificate for " + info.origin;
                UntrustedCertificateException untrusted = new UntrustedCertificateException(msg, info, mismatch, systemFailure);
                throw new CertificateException(msg, untrusted);
            } catch (CertificateEncodingException encodingError) {
                throw systemFailure;
            }
        }
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        return defaultTrustManager.getAcceptedIssuers();
    }
}
