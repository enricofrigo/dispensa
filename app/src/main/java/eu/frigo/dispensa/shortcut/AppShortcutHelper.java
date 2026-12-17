package eu.frigo.dispensa.shortcut;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.content.pm.ShortcutManagerCompat;

/**
 * Manages Android App Shortcuts via {@link ShortcutManagerCompat} (100% FOSS-safe,
 * compatible with both {@code play} and {@code fdroid} flavors).
 * <p>
 * Core shortcuts ({@code scan_in}, {@code scan_out}, {@code shopping_list}) are declared
 * statically in {@code res/xml/shortcuts.xml} so the launcher resolves their labels natively
 * without duplicates. Dynamic shortcuts are cleared here to avoid duplicate entries.
 */
public final class AppShortcutHelper {

    private static final String TAG = "AppShortcutHelper";

    private AppShortcutHelper() {
    }

    public static void publishDynamicShortcuts(@NonNull Context context) {
        try {
            ShortcutManagerCompat.removeAllDynamicShortcuts(context.getApplicationContext());
        } catch (Exception e) {
            Log.w(TAG, "Unable to sync dynamic shortcuts", e);
        }
    }
}
