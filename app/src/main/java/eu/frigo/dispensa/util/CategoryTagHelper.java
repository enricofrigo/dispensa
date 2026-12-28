package eu.frigo.dispensa.util;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Normalizes manually entered category tags to OpenFoodFacts-compatible
 * {@code <lang>:<tag>} format using the active app locale as default prefix.
 */
public final class CategoryTagHelper {

    public static final String DEFAULT_LANGUAGE_PREFIX = "en";
    private static final Pattern EXPLICIT_LANG_PREFIX_PATTERN = Pattern.compile("^[a-zA-Z]{2}:.*$");
    private static final Pattern VALID_LANG_CODE_PATTERN = Pattern.compile("^[a-z]{2}$");

    private CategoryTagHelper() {
    }

    /**
     * Normalizes a raw user-entered tag using the locale configured in the app.
     *
     * @return normalized {@code xx:tag} string, or {@code null} if input is blank or prefix-only.
     */
    @Nullable
    public static String normalizeTag(@Nullable String rawTag, @Nullable Context context) {
        Locale appLocale = context != null ? LocaleHelper.getAppLocale(context) : null;
        return normalizeTag(rawTag, appLocale);
    }

    /**
     * Normalizes a raw user-entered tag using the provided locale when no explicit
     * two-letter language prefix ({@code xx:}) is present.
     *
     * @return normalized {@code xx:tag} string, or {@code null} if input is blank or prefix-only.
     */
    @Nullable
    public static String normalizeTag(@Nullable String rawTag, @Nullable Locale appLocale) {
        if (rawTag == null) {
            return null;
        }
        String trimmed = rawTag.trim();
        if (trimmed.isEmpty()) {
            return null;
        }

        if (EXPLICIT_LANG_PREFIX_PATTERN.matcher(trimmed).matches()) {
            String value = trimmed.substring(3).trim();
            if (value.isEmpty()) {
                return null;
            }
            String prefix = trimmed.substring(0, 2).toLowerCase(Locale.ROOT);
            return prefix + ":" + value;
        }

        return resolveLanguagePrefix(appLocale) + ":" + trimmed;
    }

    /**
     * Extracts a valid lowercase two-letter language prefix from the given locale,
     * falling back to {@link #DEFAULT_LANGUAGE_PREFIX} ({@code "en"}).
     */
    @NonNull
    public static String resolveLanguagePrefix(@Nullable Locale locale) {
        if (locale == null) {
            return DEFAULT_LANGUAGE_PREFIX;
        }
        String language = locale.getLanguage();
        if (language == null) {
            return DEFAULT_LANGUAGE_PREFIX;
        }
        String normalized = language.trim().toLowerCase(Locale.ROOT);
        if (VALID_LANG_CODE_PATTERN.matcher(normalized).matches()) {
            return normalized;
        }
        return DEFAULT_LANGUAGE_PREFIX;
    }
}
