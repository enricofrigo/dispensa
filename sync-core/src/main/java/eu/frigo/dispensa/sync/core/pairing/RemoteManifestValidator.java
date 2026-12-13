package eu.frigo.dispensa.sync.core.pairing;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;

import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.core.model.PantryManifest;
import eu.frigo.dispensa.sync.core.store.SharedFolderStore;

/**
 * Validates remote pantry manifest compatibility during onboarding/join,
 * clearly distinguishing missing/inaccessible folders and missing manifests
 * from an actual protocol version mismatch.
 */
public final class RemoteManifestValidator {

    public enum Status {
        COMPATIBLE,
        FOLDER_INACCESSIBLE_OR_DELETED,
        MANIFEST_NOT_FOUND,
        VERSION_MISMATCH
    }

    public static final class Result {
        public final Status status;
        public final PantryManifest manifest;
        public final int remoteVersion;

        public Result(Status status, PantryManifest manifest, int remoteVersion) {
            this.status = status;
            this.manifest = manifest;
            this.remoteVersion = remoteVersion;
        }
    }

    private static final Gson GSON = new Gson();

    private RemoteManifestValidator() {}

    public static Result validate(SharedFolderStore store, String pantryPath) {
        String normalizedPath = (pantryPath == null || pantryPath.trim().isEmpty())
                ? ""
                : (pantryPath.endsWith("/") ? pantryPath : pantryPath + "/");
        String manifestPath = normalizedPath + SyncManager.MANIFEST_JSON;

        Boolean manifestExists = store.exists(manifestPath).blockingGet();
        if (manifestExists == null || !manifestExists) {
            if (!isFolderAccessible(store, normalizedPath)) {
                return new Result(Status.FOLDER_INACCESSIBLE_OR_DELETED, null, -1);
            }
            return new Result(Status.MANIFEST_NOT_FOUND, null, -1);
        }

        byte[] data = store.read(manifestPath).blockingGet();
        if (data == null || data.length == 0) {
            return new Result(Status.MANIFEST_NOT_FOUND, null, -1);
        }

        PantryManifest manifest = GSON.fromJson(new String(data, StandardCharsets.UTF_8), PantryManifest.class);
        if (manifest == null) {
            return new Result(Status.MANIFEST_NOT_FOUND, null, -1);
        }

        if (manifest.version != SyncManager.CURRENT_SYNC_VERSION) {
            return new Result(Status.VERSION_MISMATCH, manifest, manifest.version);
        }

        return new Result(Status.COMPATIBLE, manifest, manifest.version);
    }

    private static boolean isFolderAccessible(SharedFolderStore store, String normalizedPath) {
        try {
            Boolean folderExists = store.exists(normalizedPath).blockingGet();
            return Boolean.TRUE.equals(folderExists);
        } catch (RuntimeException e) {
            String msg = e.getMessage();
            Throwable cause = e.getCause();
            String causeMsg = cause != null ? cause.getMessage() : null;
            if (isAccessOrNotFoundError(msg) || isAccessOrNotFoundError(causeMsg)) {
                return false;
            }
            throw e;
        }
    }

    private static boolean isAccessOrNotFoundError(String msg) {
        if (msg == null) return false;
        return msg.contains("HTTP 403") || msg.contains("HTTP 404");
    }
}
