package eu.frigo.dispensa.deeplink;

import android.net.Uri;

import androidx.annotation.Nullable;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * Pure parser for {@code dispensa://} deep links.
 * <p>
 * Supported URIs:
 * <ul>
 *     <li>{@code dispensa://shopping/add?item={nome}&qty={n}}</li>
 *     <li>{@code dispensa://pantry/scan?mode={in|out}}</li>
 *     <li>{@code dispensa://pantry/consume?query={nome}}</li>
 *     <li>{@code dispensa://pantry/add-manual?name={nome}&expiry={YYYY-MM-DD}&location={location}&qty={n}}</li>
 * </ul>
 */
public final class DeepLinkParser {

    public static final String SCHEME = "dispensa";
    public static final String HOST_SHOPPING = "shopping";
    public static final String HOST_PANTRY = "pantry";

    public static final String PATH_ADD = "/add";
    public static final String PATH_SCAN = "/scan";
    public static final String PATH_CONSUME = "/consume";
    public static final String PATH_ADD_MANUAL = "/add-manual";
    public static final String PATH_VOICE_ADD = "/voice-add";

    private DeepLinkParser() {
    }

    @Nullable
    public static DeepLinkAction parse(@Nullable Uri uri) {
        if (uri == null || !SCHEME.equalsIgnoreCase(uri.getScheme())) {
            return null;
        }
        String host = uri.getHost();
        if (host == null) {
            return null;
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        String path = uri.getPath();
        String normalizedPath = path != null ? path.toLowerCase(Locale.ROOT) : "";

        if (HOST_SHOPPING.equals(normalizedHost)) {
            if (PATH_ADD.equals(normalizedPath) || normalizedPath.isEmpty() || "/".equals(normalizedPath)) {
                String item = trimToNull(uri.getQueryParameter("item"));
                int qty = parsePositiveInt(uri.getQueryParameter("qty"), 1);
                return new DeepLinkAction.ShoppingAdd(item, qty);
            }
            return null;
        }

        if (HOST_PANTRY.equals(normalizedHost)) {
            if (PATH_SCAN.equals(normalizedPath)) {
                String modeRaw = trimToNull(uri.getQueryParameter("mode"));
                DeepLinkAction.ScanMode mode = "out".equalsIgnoreCase(modeRaw)
                        ? DeepLinkAction.ScanMode.OUT
                        : DeepLinkAction.ScanMode.IN;
                return new DeepLinkAction.PantryScan(mode);
            }
            if (PATH_CONSUME.equals(normalizedPath)) {
                String query = trimToNull(uri.getQueryParameter("query"));
                if (query == null) {
                    return null;
                }
                return new DeepLinkAction.PantryConsume(query);
            }
            if (PATH_VOICE_ADD.equals(normalizedPath)) {
                return new DeepLinkAction.PantryVoiceAdd();
            }
            if (PATH_ADD_MANUAL.equals(normalizedPath)) {
                String name = trimToNull(uri.getQueryParameter("name"));
                if (name == null) {
                    return null;
                }
                String expiryRaw = trimToNull(uri.getQueryParameter("expiry"));
                Long expiryEpochMs = null;
                boolean expiryInvalid = false;
                if (expiryRaw != null) {
                    expiryEpochMs = parseIsoDateToEpochMs(expiryRaw);
                    if (expiryEpochMs == null) {
                        expiryInvalid = true;
                    }
                }
                String location = trimToNull(uri.getQueryParameter("location"));
                int qty = parsePositiveInt(uri.getQueryParameter("qty"), 1);
                return new DeepLinkAction.PantryAddManual(name, expiryEpochMs, location, qty, expiryInvalid);
            }
        }

        return null;
    }

    @Nullable
    public static Long parseIsoDateToEpochMs(@Nullable String isoDate) {
        if (isoDate == null || isoDate.trim().isEmpty()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(isoDate.trim());
            return date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    @Nullable
    private static String trimToNull(@Nullable String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static int parsePositiveInt(@Nullable String raw, int defaultValue) {
        if (raw == null || raw.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? parsed : defaultValue;
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
