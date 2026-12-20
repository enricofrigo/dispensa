package eu.frigo.dispensa.sync;

import android.content.SharedPreferences;

import eu.frigo.dispensa.data.sync.JoinedPantryConfig;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.local.LocalSafPairingHandler;
import eu.frigo.dispensa.sync.webdav.client.WebDavUrlPolicy;

/**
 * Pure helper methods for SyncOnboardingActivity to keep provider resolution,
 * WebDAV parameter extraction, and URL validation clean and unit-testable.
 */
public final class SyncOnboardingHelper {

    public static final String PROVIDER_WEBDAV = "webdav";
    public static final String PROVIDER_GDRIVE = "gdrive";
    public static final String PROVIDER_LOCAL_SAF = LocalSafPairingHandler.PROVIDER_ID;

    public static final class WebDavShareParams {
        public final String url;
        public final String username;
        public final String password;
        public final String path;
        public final String pantryKey;
        public final boolean isShared;

        public WebDavShareParams(String url, String username, String password, String path, String pantryKey, boolean isShared) {
            this.url = url != null ? url.trim() : "";
            this.username = username != null ? username : "";
            this.password = password != null ? password : "";
            this.path = (path != null && !path.trim().isEmpty()) ? path : SyncManager.DEFAULT_PATH;
            this.pantryKey = pantryKey != null ? pantryKey : "";
            this.isShared = isShared;
        }
    }

    private SyncOnboardingHelper() {}

    public static String resolveEffectiveShareProvider(
            JoinedPantryConfig config,
            boolean isGDriveShare,
            boolean hasSafConfigured,
            boolean hasWebDavConfigured
    ) {
        if (isGDriveShare) {
            return PROVIDER_GDRIVE;
        }
        if (config != null && config.providerId != null && !config.providerId.trim().isEmpty()) {
            return config.providerId.trim();
        }
        if (hasWebDavConfigured) {
            return PROVIDER_WEBDAV;
        }
        if (hasSafConfigured) {
            return PROVIDER_LOCAL_SAF;
        }
        return PROVIDER_WEBDAV;
    }

    public static String resolveLocalSafUri(JoinedPantryConfig config, String defaultPrefUri) {
        if (config != null
                && PROVIDER_LOCAL_SAF.equals(config.providerId)
                && config.url != null
                && !config.url.trim().isEmpty()) {
            return config.url.trim();
        }
        if (defaultPrefUri != null && !defaultPrefUri.trim().isEmpty()) {
            return defaultPrefUri.trim();
        }
        return null;
    }

    public static WebDavShareParams resolveWebDavShareParams(JoinedPantryConfig config, SharedPreferences prefs) {
        if (config != null
                && PROVIDER_WEBDAV.equals(config.providerId)
                && config.url != null
                && !config.url.trim().isEmpty()) {
            return new WebDavShareParams(
                    config.url,
                    config.username,
                    config.password,
                    config.path,
                    config.pantryKey,
                    config.isShared
            );
        }
        String url = prefs != null ? prefs.getString(SyncManager.KEY_WEBDAV_URL, "") : "";
        String user = prefs != null ? prefs.getString(SyncManager.KEY_WEBDAV_USER, "") : "";
        String pass = prefs != null ? prefs.getString(SyncManager.KEY_WEBDAV_PASS, "") : "";
        String path = prefs != null ? prefs.getString(SyncManager.KEY_WEBDAV_PATH, SyncManager.DEFAULT_PATH) : SyncManager.DEFAULT_PATH;
        String pantryKey = prefs != null ? prefs.getString(SyncManager.SYNC_WEBDAV_PANTRY_KEY, "") : "";
        boolean isShared = prefs != null && prefs.getBoolean(SyncManager.KEY_WEBDAV_MODE_SHARED, false);
        return new WebDavShareParams(url, user, pass, path, pantryKey, isShared);
    }

    public static WebDavUrlPolicy.ValidationResult validateWebDavUrl(String url) {
        return WebDavUrlPolicy.validate(url);
    }
}
