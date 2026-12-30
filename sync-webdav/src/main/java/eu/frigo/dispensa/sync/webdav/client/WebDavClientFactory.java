package eu.frigo.dispensa.sync.webdav.client;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Objects;
import androidx.preference.PreferenceManager;
import eu.frigo.dispensa.sync.core.crypto.CredentialCipher;
import eu.frigo.dispensa.sync.core.engine.SyncManager;

/**
 * Singleton provider for WebDavClient.
 * Manages a single instance initialized from preferences.
 */
public class WebDavClientFactory {
    private static WebDavClientFactory instance;
    private WebDavClient client;
    private String lastUrl;
    private String lastUser;
    private String lastPass;
    private String lastCertPin;

    private WebDavClientFactory() {}

    public static synchronized WebDavClientFactory getInstance() {
        if (instance == null) {
            instance = new WebDavClientFactory();
        }
        return instance;
    }

    /**
     * Returns the singleton WebDavClient instance.
     * Recreates it if not initialized or if preferences changed.
     */
    public synchronized WebDavClient getClient(Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String url = prefs.getString(SyncManager.KEY_WEBDAV_URL, "");
        String user = prefs.getString(SyncManager.KEY_WEBDAV_USER, "");
        String rawPass = prefs.getString(SyncManager.KEY_WEBDAV_PASS, "");
        if (rawPass != null && !rawPass.isEmpty() && !rawPass.startsWith(CredentialCipher.PREFIX)) {
            String encrypted = CredentialCipher.encryptIfNeeded(rawPass);
            prefs.edit().putString(SyncManager.KEY_WEBDAV_PASS, encrypted).apply();
        }
        String pass = CredentialCipher.decryptIfNeeded(rawPass);
        String certPin = WebDavCertificatePinStore.getPin(context, url);

        if (client == null
                || !Objects.equals(url, lastUrl)
                || !Objects.equals(user, lastUser)
                || !Objects.equals(pass, lastPass)
                || !Objects.equals(certPin, lastCertPin)) {
            lastUrl = url;
            lastUser = user;
            lastPass = pass;
            lastCertPin = certPin;
            client = new WebDavClient(url, user, pass, certPin);
        }
        return client;
    }

    /**
     * Explicitly initializes or updates the client with specific credentials.
     * Useful during onboarding or when settings change.
     */
    public synchronized WebDavClient getClient(String url, String user, String pass) {
        return getClient(url, user, pass, null);
    }

    /**
     * Explicitly initializes or updates the client with specific credentials and an optional
     * pinned SHA-256 certificate fingerprint.
     */
    public synchronized WebDavClient getClient(String url, String user, String pass, String trustedCertSha256) {
        String plainPass = CredentialCipher.decryptIfNeeded(pass);
        String normalizedPin = WebDavCertInfo.normalizeFingerprint(trustedCertSha256);
        lastUrl = url;
        lastUser = user;
        lastPass = plainPass;
        lastCertPin = normalizedPin;
        client = new WebDavClient(url, user, plainPass, normalizedPin);
        return client;
    }

    /**
     * Explicitly initializes or updates the client using the stored certificate pin for {@code url}.
     */
    public synchronized WebDavClient getClient(Context context, String url, String user, String pass) {
        String certPin = WebDavCertificatePinStore.getPin(context, url);
        return getClient(url, user, pass, certPin);
    }

    /**
     * Resets the client instance so it will be recreated on next access.
     */
    public synchronized void reset() {
        client = null;
        lastUrl = null;
        lastUser = null;
        lastPass = null;
        lastCertPin = null;
    }
}
