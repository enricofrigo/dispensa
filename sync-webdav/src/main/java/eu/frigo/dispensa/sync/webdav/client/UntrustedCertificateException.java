package eu.frigo.dispensa.sync.webdav.client;

import javax.net.ssl.SSLHandshakeException;

/**
 * Thrown when a WebDAV HTTPS server presents a certificate that is neither trusted by the system
 * nor matching the user-pinned SHA-256 fingerprint for that origin.
 */
public class UntrustedCertificateException extends SSLHandshakeException {
    private final WebDavCertInfo certInfo;
    private final boolean pinMismatch;

    public UntrustedCertificateException(String message, WebDavCertInfo certInfo, boolean pinMismatch, Throwable cause) {
        super(message);
        this.certInfo = certInfo;
        this.pinMismatch = pinMismatch;
        if (cause != null) {
            initCause(cause);
        }
    }

    public WebDavCertInfo getCertInfo() {
        return certInfo;
    }

    /**
     * @return true if a different certificate fingerprint was previously pinned for this origin.
     */
    public boolean isPinMismatch() {
        return pinMismatch;
    }

    /**
     * Walks the cause chain to find an {@link UntrustedCertificateException}, if any.
     */
    public static UntrustedCertificateException findInCauseChain(Throwable throwable) {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth < 16) {
            if (current instanceof UntrustedCertificateException) {
                return (UntrustedCertificateException) current;
            }
            current = current.getCause();
            depth++;
        }
        return null;
    }
}
