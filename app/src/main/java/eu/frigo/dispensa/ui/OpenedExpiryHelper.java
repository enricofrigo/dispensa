package eu.frigo.dispensa.ui;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import java.util.Calendar;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.util.DateConverter;

/**
 * Shared helper that checks whether a product's shelf-life duration after opening
 * exceeds its printed expiry date and, if so, prompts the user to choose which
 * date to keep.
 */
public final class OpenedExpiryHelper {

    public interface OnExpiryChoiceListener {
        /** Keep the original marked expiry date and mark the product as opened. */
        void onUseOriginalExpiry(long openedTimestampMs);

        /** Replace the product's expiry date with the calculated post-opening date and mark opened. */
        void onUseOpenedExpiry(long openedTimestampMs, long newExpiryTimestampMs);

        /** Cancel opening the product without modifying anything. */
        default void onCancel() {
        }
    }

    private OpenedExpiryHelper() {
    }

    /**
     * Computes the post-opening expiry date normalized to local noon, matching {@link DateConverter}.
     */
    public static long computeOpenedExpiryTimestamp(long openedTimestampMs, int shelfLifeDays) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(openedTimestampMs);
        cal.add(Calendar.DAY_OF_YEAR, shelfLifeDays);
        cal.set(Calendar.HOUR_OF_DAY, 12);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /**
     * Returns true when {@code openedTimestampMs + shelfLifeDays} falls on a strictly later
     * calendar day than {@code originalExpiryMs}.
     */
    public static boolean exceedsOriginalExpiry(
            @Nullable Long originalExpiryMs,
            long openedTimestampMs,
            int shelfLifeDays) {
        if (originalExpiryMs == null || originalExpiryMs <= 0L || shelfLifeDays <= 0) {
            return false;
        }
        long openedExpiryMs = computeOpenedExpiryTimestamp(openedTimestampMs, shelfLifeDays);
        return toStartOfDay(openedExpiryMs) > toStartOfDay(originalExpiryMs);
    }

    private static long toStartOfDay(long timestampMs) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(timestampMs);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    /**
     * If the calculated post-opening expiry exceeds the marked date, displays a dialog letting
     * the user choose between the two dates (or cancel). Otherwise immediately invokes
     * {@link OnExpiryChoiceListener#onUseOriginalExpiry(long)}.
     */
    public static void confirmOrProceed(
            @NonNull Context context,
            @Nullable Long originalExpiryMs,
            long openedTimestampMs,
            int shelfLifeDays,
            @NonNull OnExpiryChoiceListener listener) {
        if (!exceedsOriginalExpiry(originalExpiryMs, openedTimestampMs, shelfLifeDays)) {
            listener.onUseOriginalExpiry(openedTimestampMs);
            return;
        }

        long newOpenedExpiryMs = computeOpenedExpiryTimestamp(openedTimestampMs, shelfLifeDays);
        String newDateStr = DateConverter.formatTimestampToDisplayDate(newOpenedExpiryMs);
        String originalDateStr = DateConverter.formatTimestampToDisplayDate(originalExpiryMs);

        new AlertDialog.Builder(context)
                .setTitle(R.string.opened_expiry_conflict_title)
                .setMessage(context.getString(
                        R.string.opened_expiry_conflict_message,
                        shelfLifeDays,
                        newDateStr,
                        originalDateStr))
                .setPositiveButton(
                        context.getString(R.string.opened_expiry_use_new, newDateStr),
                        (dialog, which) -> listener.onUseOpenedExpiry(openedTimestampMs, newOpenedExpiryMs))
                .setNegativeButton(
                        context.getString(R.string.opened_expiry_use_original, originalDateStr),
                        (dialog, which) -> listener.onUseOriginalExpiry(openedTimestampMs))
                .setNeutralButton(
                        android.R.string.cancel,
                        (dialog, which) -> listener.onCancel())
                .setOnCancelListener(dialog -> listener.onCancel())
                .show();
    }
}
