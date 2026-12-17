package eu.frigo.dispensa.data.product;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Generates deterministic synthetic barcodes ({@code LOCAL_<12_HEX>}) for fresh/artisanal
 * products without a physical EAN/UPC barcode.
 * <p>
 * The same normalized product name always produces the exact same synthetic barcode across
 * devices, while ensuring external APIs such as Open Food Facts can reliably skip them.
 */
public final class SyntheticBarcodeGenerator {

    public static final String PREFIX = "LOCAL_";
    public static final int HASH_HEX_LENGTH = 12;

    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern MULTI_WHITESPACE_PATTERN = Pattern.compile("\\s+");
    private static final char[] HEX_UPPER = "0123456789ABCDEF".toCharArray();

    private SyntheticBarcodeGenerator() {
    }

    /**
     * Normalizes a product name for deterministic hashing and accent-insensitive matching:
     * trim, NFD decomposition + diacritics removal, lowercase ({@link Locale#ROOT}),
     * and collapse consecutive whitespace into a single space.
     */
    public static String normalizeName(String rawName) {
        if (rawName == null) {
            return "";
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        String decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD);
        String withoutDiacritics = DIACRITICS_PATTERN.matcher(decomposed).replaceAll("");
        String lower = withoutDiacritics.toLowerCase(Locale.ROOT);
        return MULTI_WHITESPACE_PATTERN.matcher(lower).replaceAll(" ").trim();
    }

    /**
     * Generates a deterministic synthetic barcode {@code LOCAL_<12_HEX>} from the product name.
     *
     * @throws IllegalArgumentException if {@code productName} is null or blank after normalization
     */
    public static String generate(String productName) {
        String normalized = normalizeName(productName);
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Product name must not be blank");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(PREFIX.length() + HASH_HEX_LENGTH);
            sb.append(PREFIX);
            int bytesNeeded = HASH_HEX_LENGTH / 2;
            for (int i = 0; i < bytesNeeded; i++) {
                int v = hash[i] & 0xFF;
                sb.append(HEX_UPPER[v >>> 4]);
                sb.append(HEX_UPPER[v & 0x0F]);
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    /**
     * Returns {@code true} if the given barcode is a synthetic internal barcode
     * that must never be queried against external barcode APIs (e.g. Open Food Facts).
     */
    public static boolean isSynthetic(String barcode) {
        if (barcode == null) {
            return false;
        }
        return barcode.trim().startsWith(PREFIX);
    }
}
