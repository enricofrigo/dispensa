package eu.frigo.dispensa.sync.webdav.client;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.Locale;

/**
 * Immutable summary of a server's leaf X.509 certificate for user confirmation and SHA-256 pinning.
 */
public final class WebDavCertInfo {
    public final String origin;
    public final String host;
    public final int port;
    public final String sha256Fingerprint;
    public final String subject;
    public final String issuer;
    public final Date notBefore;
    public final Date notAfter;
    public final boolean expired;

    public WebDavCertInfo(
            String origin,
            String host,
            int port,
            String sha256Fingerprint,
            String subject,
            String issuer,
            Date notBefore,
            Date notAfter,
            boolean expired
    ) {
        this.origin = origin;
        this.host = host;
        this.port = port;
        this.sha256Fingerprint = sha256Fingerprint;
        this.subject = subject;
        this.issuer = issuer;
        this.notBefore = notBefore != null ? new Date(notBefore.getTime()) : null;
        this.notAfter = notAfter != null ? new Date(notAfter.getTime()) : null;
        this.expired = expired;
    }

    public static WebDavCertInfo fromCertificate(String host, int port, X509Certificate cert)
            throws CertificateEncodingException {
        String normalizedHost = host != null ? host.trim().toLowerCase(Locale.ROOT) : "";
        String origin = WebDavCertificatePinStore.formatOrigin(normalizedHost, port);
        String fingerprint = formatSha256(computeSha256(cert));
        String subject = cert.getSubjectX500Principal() != null ? cert.getSubjectX500Principal().getName() : "";
        String issuer = cert.getIssuerX500Principal() != null ? cert.getIssuerX500Principal().getName() : "";
        Date notBefore = cert.getNotBefore();
        Date notAfter = cert.getNotAfter();
        long now = System.currentTimeMillis();
        boolean expired = (notAfter != null && now > notAfter.getTime())
                || (notBefore != null && now < notBefore.getTime());
        return new WebDavCertInfo(origin, normalizedHost, port, fingerprint, subject, issuer, notBefore, notAfter, expired);
    }

    public static byte[] computeSha256(X509Certificate cert) throws CertificateEncodingException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(cert.getEncoded());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    public static String formatSha256(byte[] sha256Bytes) {
        StringBuilder sb = new StringBuilder(sha256Bytes.length * 3 - 1);
        for (int i = 0; i < sha256Bytes.length; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format(Locale.ROOT, "%02X", sha256Bytes[i] & 0xFF));
        }
        return sb.toString();
    }

    public static String normalizeFingerprint(String raw) {
        if (raw == null) return null;
        String hex = raw.trim().replace(":", "").replace(" ", "").replace("-", "").toUpperCase(Locale.ROOT);
        if (hex.length() != 64) return null;
        for (int i = 0; i < hex.length(); i++) {
            char c = hex.charAt(i);
            boolean valid = (c >= '0' && c <= '9') || (c >= 'A' && c <= 'F');
            if (!valid) return null;
        }
        StringBuilder sb = new StringBuilder(64 + 31);
        for (int i = 0; i < 64; i += 2) {
            if (i > 0) sb.append(':');
            sb.append(hex.charAt(i)).append(hex.charAt(i + 1));
        }
        return sb.toString();
    }

    public static byte[] decodeFingerprint(String raw) {
        String normalized = normalizeFingerprint(raw);
        if (normalized == null) return null;
        String hex = normalized.replace(":", "");
        byte[] out = new byte[32];
        for (int i = 0; i < 32; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }
}
