package eu.frigo.dispensa.sync.local;

import java.util.HashMap;
import java.util.Map;

import eu.frigo.dispensa.sync.core.pairing.PairingPayload;

/**
 * Builds and parses pairing payloads for Local Shared Folder (SAF) pantries.
 * Deliberately excludes device-local content:// URIs so the joining device
 * selects its own synced SAF folder.
 */
public final class LocalSafPairingHandler {
    public static final String PROVIDER_ID = "local_saf";

    public static final class LocalSafShareInfo {
        public final String remoteId;
        public final String pantryName;
        public final String ownerDeviceId;
        public final String ownerDeviceName;

        public LocalSafShareInfo(String remoteId, String pantryName, String ownerDeviceId, String ownerDeviceName) {
            this.remoteId = remoteId;
            this.pantryName = pantryName;
            this.ownerDeviceId = ownerDeviceId;
            this.ownerDeviceName = ownerDeviceName;
        }
    }

    private LocalSafPairingHandler() {}

    public static PairingPayload createPayload(String deviceName, String remoteId, String pantryName, String ownerDeviceId) {
        if (remoteId == null || remoteId.trim().isEmpty()) {
            throw new IllegalArgumentException("remoteId must not be empty");
        }
        Map<String, String> data = new HashMap<>();
        data.put("providerId", PROVIDER_ID);
        data.put("remoteId", remoteId.trim());
        data.put("pantryName", pantryName != null ? pantryName : "");
        data.put("ownerDeviceId", ownerDeviceId != null ? ownerDeviceId.trim() : "");
        return new PairingPayload(PROVIDER_ID, deviceName, data);
    }

    public static LocalSafShareInfo parsePayload(PairingPayload payload) {
        if (payload == null) {
            throw new IllegalArgumentException("Payload must not be null");
        }
        String effectiveProvider = payload.providerId != null
                ? payload.providerId
                : (payload.data != null ? payload.data.get("providerId") : null);
        if (!PROVIDER_ID.equals(effectiveProvider)) {
            throw new IllegalArgumentException("Invalid provider ID: " + effectiveProvider);
        }
        if (payload.data == null) {
            throw new IllegalArgumentException("Missing payload data");
        }
        String remoteId = payload.data.get("remoteId");
        if (remoteId == null || remoteId.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing remoteId in local_saf pairing payload");
        }
        String pantryName = payload.data.get("pantryName");
        String ownerDeviceId = payload.data.get("ownerDeviceId");
        return new LocalSafShareInfo(
                remoteId.trim(),
                pantryName != null ? pantryName : "",
                ownerDeviceId != null ? ownerDeviceId.trim() : "",
                payload.deviceName
        );
    }
}
