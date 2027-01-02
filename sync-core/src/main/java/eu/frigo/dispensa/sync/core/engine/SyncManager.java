package eu.frigo.dispensa.sync.core.engine;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;

import eu.frigo.dispensa.sync.core.provider.SyncProvider;
import eu.frigo.dispensa.sync.core.provider.SyncProviderLoader;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.subjects.BehaviorSubject;

public class SyncManager {
    public static final String KEY_WEBDAV_URL = "sync_webdav_url";
    public static final String KEY_WEBDAV_USER = "sync_webdav_user";
    public static final String KEY_WEBDAV_PASS = "sync_webdav_pass";
    public static final String KEY_WEBDAV_PATH = "sync_webdav_path";
    public static final String KEY_WEBDAV_MODE_SHARED = "sync_webdav_mode_shared";
    public static final String KEY_SYNC_ENABLED = "pref_sync_enabled";
    public static final String SYNC_WEBDAV_PANTRY_KEY = "sync_webdav_pantry_key";
    public static final String SYNC_WEBDAV_PANTRY_NAME = "sync_webdav_pantry_name";
    public static final String SYNC_WEBDAV_DISPENSA_ID = "sync_webdav_dispensa_id";
    public static final String SYNC_WEBDAV_SYNCED_IDS = "sync_webdav_synced_ids";
    public static final String KEY_DEVICE_NAME = "pref_key_device_name";
    public static final String KEY_LOG_MAX_AGE_DAYS = "pref_sync_log_max_age_days";
    public static final String KEY_LOG_MAX_FILE_BYTES = "pref_sync_log_max_file_bytes";
    public static final String KEY_SYNC_DEBOUNCE_SECONDS = "pref_sync_debounce_seconds";
    public static final String DEFAULT_PATH = "/";
    
    public static final String APP_FOLDER_NAME = "Dispensa";
    public static final int CURRENT_SYNC_VERSION = 3;
    public static final String LEGACY_SYNC_PATH = "dispensa-sync/";
    
    public static String getSyncPath(String remoteId) {
        String id = (remoteId == null || remoteId.trim().isEmpty()) ? "default" : remoteId.trim();
        return "pantry-" + id + "-sync/";
    }

    public static final String DEFAULT_EVENTS_FOLDER = "events/";
    public static final String DEFAULT_DEVICES_FOLDER = "devices/";
    public static final String DEFAULT_SNAPSHOTS_FOLDER = "snapshots/";
    public static final String DEFAULT_LOGS_FOLDER = "logs/";
    public static final String MANIFEST_JSON = "manifest.json";

    private static SyncManager instance;
    private final BehaviorSubject<SyncProvider> currentProvider = BehaviorSubject.create();
    private final Map<String, SyncProviderLoader> loaders = new HashMap<>();

    private SyncManager() {}

    public static synchronized SyncManager getInstance() {
        if (instance == null) {
            instance = new SyncManager();
        }
        return instance;
    }

    public void registerLoader(SyncProviderLoader loader) {
        loaders.put(loader.getProviderType(), loader);
    }

    public void setProvider(SyncProvider provider) {
        currentProvider.onNext(provider);
    }

    public BehaviorSubject<SyncProvider> getCurrentProvider() {
        return currentProvider;
    }

    public boolean isCurrentDeviceOwner(Context context, String createdByDevice) {
        return InstallationIdProvider.isCurrentInstallationGroupOwner(context, createdByDevice);
    }

    public boolean isLinkedToRemoteGroup(Context context) {
        android.content.SharedPreferences prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context);
        return prefs.contains(SYNC_WEBDAV_PANTRY_KEY);
    }

    public Single<SyncProvider> getOrInitProvider(Context context) {
        SyncProvider active = currentProvider.getValue();
        if (active != null) return Single.just(active);

        return reloadProvider(context);
    }

    public Single<SyncProvider> reloadProvider(Context context) {
        if (loaders.isEmpty()) return Single.error(new IllegalStateException("No loaders registered"));

        return Observable.fromIterable(loaders.values())
                .concatMapSingle(loader -> loader.load(context))
                .filter(java.util.Objects::nonNull)
                .firstElement()
                .doOnSuccess(this::setProvider)
                .toSingle();
    }
}
