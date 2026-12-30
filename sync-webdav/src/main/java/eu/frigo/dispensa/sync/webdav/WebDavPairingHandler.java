package eu.frigo.dispensa.sync.webdav;

import java.util.HashMap;
import java.util.Map;
import eu.frigo.dispensa.sync.core.pairing.PairingPayload;

public class WebDavPairingHandler {
    
    public static PairingPayload createPayload(String deviceName, WebDavConfig config) {
        Map<String, String> data = new HashMap<>();
        data.put("url", config.url);
        data.put("user", config.username);
        data.put("pass", config.password);
        data.put("path", config.path);
        data.put("pantryKey", config.pantryKey);
        data.put("pantryName", config.pantryName);
        data.put("ownerDeviceId", config.ownerDeviceId);
        data.put("remoteId", config.remoteId);
        data.put("providerId", "webdav");
        data.put("isShared", String.valueOf(config.isShared));
        if (config.certFingerprint != null && !config.certFingerprint.trim().isEmpty()) {
            data.put("certFingerprint", config.certFingerprint.trim());
        }
        
        return new PairingPayload("webdav", deviceName, data);
    }
    
    public static WebDavConfig parsePayload(PairingPayload payload) {
        if (!"webdav".equals(payload.providerId)) {
            throw new IllegalArgumentException("Invalid provider ID");
        }
        
        return new WebDavConfig(
            payload.data.get("url"),
            payload.data.get("user"),
            payload.data.get("pass"),
            payload.data.get("path"),
            payload.data.get("pantryKey"),
            payload.data.get("pantryName"),
            payload.data.get("ownerDeviceId"),
            payload.data.get("remoteId"),
            Boolean.parseBoolean(payload.data.get("isShared")),
            payload.data.get("certFingerprint")
        );
    }
}
