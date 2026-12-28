package eu.frigo.dispensa.sync.core.model;

import com.google.gson.annotations.SerializedName;

import java.util.HashMap;
import java.util.Map;

/**
 * Single structured audit entry stored in the remote pantry change log (JSON Lines format).
 * Keeping fields structured instead of pre-formatted prose allows each device to render
 * entries in its own UI language.
 */
public class PantryLogEntry {
    @SerializedName("event_id")
    public String eventId;

    @SerializedName("device_id")
    public String deviceId;

    @SerializedName("device_name")
    public String deviceName;

    @SerializedName("timestamp")
    public long timestamp;

    @SerializedName("action")
    public String action;

    @SerializedName("entity_name")
    public String entityName;

    @SerializedName("meta")
    public Map<String, Object> meta;

    /** Transient UI flag indicating this entry comes from local pending sync_outbox. */
    public transient boolean pending;

    public PantryLogEntry() {
        this.meta = new HashMap<>();
    }

    public PantryLogEntry(
            String eventId,
            String deviceId,
            String deviceName,
            long timestamp,
            String action,
            String entityName,
            Map<String, Object> meta
    ) {
        this.eventId = eventId;
        this.deviceId = deviceId;
        this.deviceName = deviceName;
        this.timestamp = timestamp;
        this.action = action;
        this.entityName = entityName;
        this.meta = (meta != null) ? new HashMap<>(meta) : new HashMap<>();
    }
}
