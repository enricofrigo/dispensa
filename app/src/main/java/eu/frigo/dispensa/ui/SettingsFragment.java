package eu.frigo.dispensa.ui;

import static eu.frigo.dispensa.sync.core.store.SyncCursorStoreImpl.KEY_LAST_SYNC;
import static eu.frigo.dispensa.sync.core.store.SyncCursorStoreImpl.PREF_NAME;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.Calendar;
import java.util.Locale;
import java.util.Objects;

import eu.frigo.dispensa.BuildConfig;
import eu.frigo.dispensa.R;
import eu.frigo.dispensa.sync.core.engine.InstallationIdProvider;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.activity.SyncWebDavConfigActivity;
import eu.frigo.dispensa.util.LocaleHelper;
import eu.frigo.dispensa.work.ExpiryCheckWorkerScheduler;

public class SettingsFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener {

    public static String KEY_EXPIRY_DAYS_BEFORE = "pref_expiry_days_before";
    public static String KEY_LANGUAGE_PREFERENCE = "language_preference";
    public static final String KEY_NOTIFICATION_TIME_HOUR = "pref_notification_time_hour";
    public static final String KEY_NOTIFICATION_TIME_MINUTE = "pref_notification_time_minute";
    public static final String KEY_PREF_ENABLE_OFF_API = "pref_key_enable_off_api";
    public static final String KEY_PREF_DEFAULT_SHELF_LIFE = "pref_key_default_shelf_life";
    public static final String KEY_PREF_DEFAULT_EXPIRY_DAYS = "pref_key_default_expiry_days";
    public static final String KEY_OFF_CACHE_LIMIT = "pref_off_cache_limit";
    public static final String KEY_OFF_CACHE_TTL_DAYS = "pref_off_cache_ttl_days";
    public static final String KEY_OFF_CACHE_CLEAR = "pref_off_cache_clear";
    public static final String KEY_OFF_RELOAD_IMAGES = "pref_off_reload_images";
    public static final String KEY_DEFUALT_ICON = "pref_predefined_tab_icon";
    public static final String KEY_SYNC_CONFIG = "pref_sync_config";
    public static final String KEY_SYNC_STATUS = "pref_sync_status";
    public static final String KEY_THEME_PREFERENCE = "theme_preference";
    public static final String KEY_DEVICE_NAME = "pref_key_device_name";
    public static final String KEY_REPORT_ISSUE_TELEGRAM = "pref_report_issue_telegram";
    public static final String KEY_REPORT_ISSUE_GITHUB = "pref_report_issue_github";

    public static final String URL_TELEGRAM_ISSUES_BOT = "https://t.me/dispensaissuesbot";
    public static final String URL_GITHUB_ISSUES = "https://github.com/enricofrigo/dispensa/issues";

    private Preference notificationTimePreference;
    private ListPreference languagePreference;
    private Preference syncStatusPreference;
    private Preference reloadOffImagesPreference;
    private boolean offReloadTriggeredInSession = false;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.preferences, rootKey);

        EditTextPreference deviceNamePref = findPreference(KEY_DEVICE_NAME);
        if (deviceNamePref != null) {
            if (deviceNamePref.getText() == null || deviceNamePref.getText().isEmpty()) {
                deviceNamePref.setText(android.os.Build.MODEL);
            }
        }
        
        syncStatusPreference = findPreference(KEY_SYNC_STATUS);
        updateSyncStatus();

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        boolean syncEnabled = prefs.getBoolean(SyncManager.KEY_SYNC_ENABLED, false);
        updateSyncPreferencesVisibility(syncEnabled);

        Preference sharedPantriesPref = findPreference("pref_shared_pantries");
        if (sharedPantriesPref != null) {
            sharedPantriesPref.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(requireContext(), eu.frigo.dispensa.activity.SharedDispenseActivity.class));
                return true;
            });
        }

        Preference manageCategoriesPref = findPreference("pref_manage_categories");
        if (manageCategoriesPref != null) {
            manageCategoriesPref.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(requireContext(), eu.frigo.dispensa.activity.CategoryManagerActivity.class));
                return true;
            });
        }

        Preference replayOnboardingPref = findPreference("pref_replay_onboarding");
        if (replayOnboardingPref != null) {
            replayOnboardingPref.setOnPreferenceClickListener(preference -> {
                OnboardingTourHelper.resetTour(requireContext());
                requireActivity().finish();
                return true;
            });
        }

        Preference reportTelegramPref = findPreference(KEY_REPORT_ISSUE_TELEGRAM);
        if (reportTelegramPref != null) {
            reportTelegramPref.setOnPreferenceClickListener(preference -> {
                openExternalUrl(buildTelegramBotUrl(
                        BuildConfig.VERSION_NAME,
                        BuildConfig.FLAVOR,
                        android.os.Build.VERSION.SDK_INT
                ));
                return true;
            });
        }

        Preference reportGithubPref = findPreference(KEY_REPORT_ISSUE_GITHUB);
        if (reportGithubPref != null) {
            reportGithubPref.setOnPreferenceClickListener(preference -> {
                openExternalUrl(URL_GITHUB_ISSUES);
                return true;
            });
        }

        Preference syncConfigPref = findPreference(KEY_SYNC_CONFIG);
        if (syncConfigPref != null) {
            syncConfigPref.setOnPreferenceClickListener(preference -> {
                showProviderConfigurationChooser();
                return true;
            });
        }

        Preference syncNowPref = findPreference("pref_sync_now");
        if (syncNowPref != null) {
            syncNowPref.setOnPreferenceClickListener(preference -> {
                eu.frigo.dispensa.sync.core.engine.SyncCoordinatorImpl.getInstance(requireContext()).triggerManualSync();
                android.widget.Toast.makeText(requireContext(), R.string.sync_preparing_server, android.widget.Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference syncDiagLogPref = findPreference("pref_sync_diagnostic_log");
        if (syncDiagLogPref != null) {
            syncDiagLogPref.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(requireContext(), eu.frigo.dispensa.activity.SyncDiagnosticLogActivity.class));
                return true;
            });
        }

        notificationTimePreference = findPreference(getString(R.string.pref_key_exp_time));
        if (notificationTimePreference != null) {
            updateNotificationTimeSummary();
            notificationTimePreference.setOnPreferenceClickListener(preference -> {
                showTimePickerDialog();
                return true;
            });
        }

        EditTextPreference daysBeforePref = findPreference(KEY_EXPIRY_DAYS_BEFORE);
        if (daysBeforePref != null) {
            daysBeforePref.setOnPreferenceChangeListener((preference, newValue) -> {
                try {
                    int days = Integer.parseInt((String) newValue);
                    if (days >= 0 && days <= 3650) { // Esempio di range valido
                        return true;
                    }
                } catch (NumberFormatException e) {
                    Log.e("SettingsFragment", "Errore durante la conversione a numero: " + e.getMessage());
                }
                android.widget.Toast.makeText(getContext(), getString(R.string.pref_exp_days_error), android.widget.Toast.LENGTH_SHORT).show();
                return false;
            });
        }
        
        EditTextPreference defaultShelfLifePref = findPreference(KEY_PREF_DEFAULT_SHELF_LIFE);
        if (defaultShelfLifePref != null) {
            defaultShelfLifePref.setOnPreferenceChangeListener((preference, newValue) -> {
                if (newValue == null || ((String) newValue).trim().isEmpty()) {
                    return true;
                }
                try {
                    int days = Integer.parseInt((String) newValue);
                    if (days >= 0 && days <= 3650) {
                        return true;
                    }
                } catch (NumberFormatException e) {
                    Log.e("SettingsFragment", "Errore conversione default shelf life: " + e.getMessage());
                }
                android.widget.Toast.makeText(getContext(), getString(R.string.pref_exp_days_error), android.widget.Toast.LENGTH_SHORT).show();
                return false;
            });
        }

        EditTextPreference defaultExpiryDaysPref = findPreference(KEY_PREF_DEFAULT_EXPIRY_DAYS);
        if (defaultExpiryDaysPref != null) {
            defaultExpiryDaysPref.setOnPreferenceChangeListener((preference, newValue) -> {
                if (newValue == null || ((String) newValue).trim().isEmpty()) {
                    return true;
                }
                try {
                    int days = Integer.parseInt((String) newValue);
                    if (days >= 0 && days <= 3650) {
                        return true;
                    }
                } catch (NumberFormatException e) {
                    Log.e("SettingsFragment", "Errore conversione default expiry days: " + e.getMessage());
                }
                android.widget.Toast.makeText(getContext(), getString(R.string.pref_exp_days_error), android.widget.Toast.LENGTH_SHORT).show();
                return false;
            });
        }
        languagePreference = findPreference(KEY_LANGUAGE_PREFERENCE);
        if (languagePreference != null) {
            String currentLangValue = PreferenceManager.getDefaultSharedPreferences(requireContext())
                    .getString(KEY_LANGUAGE_PREFERENCE, "en");
            languagePreference.setValue(currentLangValue);
            updateLanguagePreferenceSummary(currentLangValue);
        }

        Preference clearCachePref = findPreference(KEY_OFF_CACHE_CLEAR);
        if (clearCachePref != null) {
            clearCachePref.setOnPreferenceClickListener(preference -> {
                clearOpenFoodFactCache();
                return true;
            });
        }

        reloadOffImagesPreference = findPreference(KEY_OFF_RELOAD_IMAGES);
        if (reloadOffImagesPreference != null) {
            updateReloadOffImagesPreferenceState();
            reloadOffImagesPreference.setOnPreferenceClickListener(preference -> {
                promptBulkReloadOpenFoodFactsImages();
                return true;
            });
        }
        Preference appId = findPreference(InstallationIdProvider.PREF_INSTALLATION_ID);
        if (appId != null) {
            String installationId = InstallationIdProvider.getOrCreateInstallationId(getContext());
            appId.setSummary(installationId);
            appId.setOnPreferenceClickListener(preference -> {
                Context context = getContext();
                if (context != null) {
                    android.content.ClipboardManager clipboard = (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        android.content.ClipData clip = android.content.ClipData.newPlainText(getString(R.string.pref_installation_id_title), installationId);
                        clipboard.setPrimaryClip(clip);
                        android.widget.Toast.makeText(context, R.string.installation_id_copied, android.widget.Toast.LENGTH_SHORT).show();
                    }
                }
                return true;
            });
        }

        ListPreference themePref = findPreference(KEY_THEME_PREFERENCE);
        if (themePref != null) {
            String themeValue = PreferenceManager.getDefaultSharedPreferences(requireContext())
                    .getString(KEY_THEME_PREFERENCE, "system");
            themePref.setValue(themeValue);
            updateThemePreferenceSummary(themePref, themeValue);
        }
    }

    @Override
    public void onViewCreated(@androidx.annotation.NonNull android.view.View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        observeOffImageReloadWork();
    }

    private void updateReloadOffImagesPreferenceState() {
        if (reloadOffImagesPreference == null || getContext() == null) {
            return;
        }
        boolean offEnabled = eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsRetrofitClient
                .isOpenFoodFactsApiEnabled(getContext());
        reloadOffImagesPreference.setEnabled(offEnabled);
        if (!offEnabled) {
            reloadOffImagesPreference.setSummary(R.string.pref_off_reload_images_disabled_summary);
        } else {
            reloadOffImagesPreference.setSummary(R.string.pref_off_reload_images_summary);
        }
    }

    private void promptBulkReloadOpenFoodFactsImages() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        if (!eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsRetrofitClient.isOpenFoodFactsApiEnabled(context)) {
            android.widget.Toast.makeText(context, R.string.pref_off_reload_images_disabled_summary, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        Context appContext = context.getApplicationContext();
        eu.frigo.dispensa.data.AppDatabase.databaseWriteExecutor.execute(() -> {
            eu.frigo.dispensa.data.AppDatabase db = eu.frigo.dispensa.data.AppDatabase.getDatabase(appContext);
            int missingCount = eu.frigo.dispensa.network.openfoodfacts.OpenFoodFactsImageResolver
                    .findProductsNeedingImageReload(appContext, db, -1).size();
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (!isAdded() || getContext() == null) {
                    return;
                }
                if (missingCount <= 0) {
                    android.widget.Toast.makeText(getContext(), R.string.off_reload_images_none_missing, android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle(R.string.off_reload_images_confirm_title)
                        .setMessage(getString(R.string.off_reload_images_confirm_message, missingCount))
                        .setPositiveButton(R.string.off_reload_images_action_download, (dialog, which) -> {
                            offReloadTriggeredInSession = true;
                            eu.frigo.dispensa.work.OpenFoodFactsImageReloadScheduler.enqueueForAllPantries(requireContext());
                            android.widget.Toast.makeText(requireContext(), R.string.off_reload_images_started, android.widget.Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show();
            });
        });
    }

    private void observeOffImageReloadWork() {
        if (reloadOffImagesPreference == null || getContext() == null) {
            return;
        }
        eu.frigo.dispensa.work.OpenFoodFactsImageReloadScheduler.getWorkInfosLiveData(requireContext())
                .observe(getViewLifecycleOwner(), workInfos -> {
                    if (reloadOffImagesPreference == null || !isAdded()) {
                        return;
                    }
                    if (workInfos == null || workInfos.isEmpty()) {
                        updateReloadOffImagesPreferenceState();
                        return;
                    }
                    androidx.work.WorkInfo info = workInfos.get(0);
                    androidx.work.WorkInfo.State state = info.getState();
                    if (state == androidx.work.WorkInfo.State.RUNNING) {
                        int current = info.getProgress().getInt(eu.frigo.dispensa.work.OpenFoodFactsImageReloadWorker.KEY_PROGRESS_CURRENT, 0);
                        int total = info.getProgress().getInt(eu.frigo.dispensa.work.OpenFoodFactsImageReloadWorker.KEY_PROGRESS_TOTAL, 0);
                        reloadOffImagesPreference.setEnabled(false);
                        if (total > 0) {
                            reloadOffImagesPreference.setSummary(getString(R.string.off_reload_images_progress, current, total));
                        } else {
                            reloadOffImagesPreference.setSummary(R.string.off_reload_images_started);
                        }
                    } else if (state == androidx.work.WorkInfo.State.ENQUEUED) {
                        reloadOffImagesPreference.setEnabled(false);
                        reloadOffImagesPreference.setSummary(R.string.off_reload_images_queued);
                    } else {
                        updateReloadOffImagesPreferenceState();
                        if (offReloadTriggeredInSession && state == androidx.work.WorkInfo.State.SUCCEEDED) {
                            offReloadTriggeredInSession = false;
                            int updated = info.getOutputData().getInt(eu.frigo.dispensa.work.OpenFoodFactsImageReloadWorker.KEY_RESULT_UPDATED, 0);
                            int notFound = info.getOutputData().getInt(eu.frigo.dispensa.work.OpenFoodFactsImageReloadWorker.KEY_RESULT_NOT_FOUND, 0);
                            android.widget.Toast.makeText(
                                    requireContext(),
                                    getString(R.string.off_reload_images_completed, updated, notFound),
                                    android.widget.Toast.LENGTH_LONG
                            ).show();
                        }
                    }
                });
    }

    private void clearOpenFoodFactCache() {
        Context context = requireContext();
        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
            eu.frigo.dispensa.data.AppDatabase db = eu.frigo.dispensa.data.AppDatabase.getDatabase(context);
            eu.frigo.dispensa.data.openfoodfacts.OpenFoodFactCacheManager.clearAllCache(context, db);
            
            // Pulizia dati orfani (entity senza dispensa)
            eu.frigo.dispensa.data.Repository.getInstance(requireActivity().getApplication()).cleanOrphanData();

            // Pulizia immagini orfane (file su disco senza riferimento nel DB o viceversa)
            eu.frigo.dispensa.data.Repository.cleanOrphanImages(context, count -> {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                    android.widget.Toast.makeText(context, 
                            getString(R.string.notify_cache_cleared) + " e " + getString(R.string.notify_clean_images_done, count), 
                            android.widget.Toast.LENGTH_LONG).show()
                );
            });
        });
    }

    private void cleanOrphanImages() {
        Context context = requireContext();
        eu.frigo.dispensa.data.Repository.cleanOrphanImages(context, count ->
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                        android.widget.Toast.makeText(context,
                getString(R.string.notify_clean_images_done, count),
                android.widget.Toast.LENGTH_SHORT).show()));
    }
    private void showTimePickerDialog() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        int currentHour = prefs.getInt(KEY_NOTIFICATION_TIME_HOUR, 9); // Default 9 AM
        int currentMinute = prefs.getInt(KEY_NOTIFICATION_TIME_MINUTE, 0); // Default 00 minutes

        MaterialTimePicker timePicker = new MaterialTimePicker.Builder()
                .setTimeFormat(DateFormat.is24HourFormat(getContext()) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                .setHour(currentHour)
                .setMinute(currentMinute)
                .setTitleText(getString(R.string.pref_key_exp_time_title))
                .build();

        timePicker.addOnPositiveButtonClickListener(dialog -> {
            int selectedHour = timePicker.getHour();
            int selectedMinute = timePicker.getMinute();

            SharedPreferences.Editor editor = prefs.edit();
            editor.putInt(KEY_NOTIFICATION_TIME_HOUR, selectedHour);
            editor.putInt(KEY_NOTIFICATION_TIME_MINUTE, selectedMinute);
            editor.apply();
            updateNotificationTimeSummary();
            ExpiryCheckWorkerScheduler.rescheduleWorker(requireContext());
        });
        timePicker.show(getParentFragmentManager(), "TIME_PICKER_TAG");
    }
    private void updateNotificationTimeSummary() {
        if (notificationTimePreference != null) {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
            int hour = prefs.getInt(KEY_NOTIFICATION_TIME_HOUR, 9);
            int minute = prefs.getInt(KEY_NOTIFICATION_TIME_MINUTE, 0);
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, hour);
            cal.set(Calendar.MINUTE, minute);
            notificationTimePreference.setSummary(String.format(Locale.getDefault(), "%02d:%02d", hour, minute));
        }
    }
    @Override
    public void onResume() {
        super.onResume();
        Objects.requireNonNull(getPreferenceManager().getSharedPreferences()).registerOnSharedPreferenceChangeListener(this);
        updateNotificationTimeSummary();
        updateSyncStatus();
        if (languagePreference != null) {
            String currentLangValue = PreferenceManager.getDefaultSharedPreferences(requireContext())
                    .getString(KEY_LANGUAGE_PREFERENCE, "en");
            Log.d("locale SettingsFragment", "onResume - Valore lingua letto (con chiave hardcoded): " + currentLangValue);
            updateLanguagePreferenceSummary(currentLangValue);
        }
    }
    @Override
    public void onPause() {
        super.onPause();
        Objects.requireNonNull(getPreferenceManager().getSharedPreferences()).unregisterOnSharedPreferenceChangeListener(this);
    }
    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        Context context = getContext();
        if (KEY_LANGUAGE_PREFERENCE.equals(key)) {
            if (context == null) return;
            String langCode = sharedPreferences.getString(key, "en");
            LocaleListCompat appLocale = LocaleListCompat.forLanguageTags(langCode);
            AppCompatDelegate.setApplicationLocales(appLocale);
            updateLanguagePreferenceSummary(langCode);
            SharedPreferences.Editor editor = PreferenceManager.getDefaultSharedPreferences(requireContext()).edit();
            editor.putString(KEY_LANGUAGE_PREFERENCE, langCode);
            editor.commit();
            LocaleHelper.setLocale(context,langCode);
            triggerRebirthWithAlarmManager(context);
        } else if (KEY_THEME_PREFERENCE.equals(key)) {
            String themeValue = sharedPreferences.getString(key, "system");
            eu.frigo.dispensa.util.ThemeHelper.applyThemePreference(themeValue);
            ListPreference themePref = findPreference(KEY_THEME_PREFERENCE);
            if (themePref != null) {
                updateThemePreferenceSummary(themePref, themeValue);
            }
        } else if (SyncManager.KEY_SYNC_ENABLED.equals(key)) {
            boolean enabled = sharedPreferences.getBoolean(key, false);
            updateSyncPreferencesVisibility(enabled);
        } else if (KEY_PREF_ENABLE_OFF_API.equals(key)) {
            updateReloadOffImagesPreferenceState();
        }
    }

    private void updateSyncPreferencesVisibility(boolean enabled) {
        Preference sharedPantriesPref = findPreference("pref_shared_pantries");
        Preference configPref = findPreference(KEY_SYNC_CONFIG);
        Preference syncNowPref = findPreference("pref_sync_now");
        Preference statusPref = findPreference(KEY_SYNC_STATUS);
        Preference logMaxAgePref = findPreference(SyncManager.KEY_LOG_MAX_AGE_DAYS);
        Preference logMaxSizePref = findPreference(SyncManager.KEY_LOG_MAX_FILE_BYTES);
        Preference syncDebouncePref = findPreference(SyncManager.KEY_SYNC_DEBOUNCE_SECONDS);

        if (sharedPantriesPref != null) sharedPantriesPref.setVisible(enabled);
        if (configPref != null) configPref.setVisible(enabled);
        if (syncNowPref != null) syncNowPref.setVisible(enabled);
        if (statusPref != null) statusPref.setVisible(enabled);
        if (syncDebouncePref != null) syncDebouncePref.setVisible(enabled);
        if (logMaxAgePref != null) logMaxAgePref.setVisible(enabled);
        if (logMaxSizePref != null) logMaxSizePref.setVisible(enabled);
    }

    private void showProviderConfigurationChooser() {
        java.util.List<eu.frigo.dispensa.sync.sharing.SharingProvider> providers =
                eu.frigo.dispensa.sync.sharing.PantrySharingService.getInstance().getAllProviders();
        if (providers.isEmpty()) return;

        String[] items = new String[providers.size()];
        for (int i = 0; i < providers.size(); i++) {
            eu.frigo.dispensa.sync.sharing.SharingProvider p = providers.get(i);
            String status = p.isConfigured(requireContext()) ? "" : " " + getString(R.string.not_configured_badge);
            items[i] = p.getDisplayName(requireContext()) + status;
        }

        new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle(R.string.pref_providers_title)
                .setItems(items, (dialog, which) -> {
                    eu.frigo.dispensa.sync.sharing.SharingProvider selected = providers.get(which);
                    Intent intent = selected.getConfigIntent(requireContext());
                    if (intent != null) {
                        startActivity(intent);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void updateThemePreferenceSummary(ListPreference themePreference, String themeValue) {
        if (themePreference == null || themeValue == null) return;
        CharSequence[] entries = themePreference.getEntries();
        CharSequence[] entryValues = themePreference.getEntryValues();
        if (entries != null && entryValues != null) {
            for (int i = 0; i < entryValues.length; i++) {
                if (entryValues[i].toString().equals(themeValue)) {
                    themePreference.setSummary(entries[i]);
                    break;
                }
            }
        }
    }
    private void updateLanguagePreferenceSummary(String languageValue) {
        if (languagePreference == null) {
            Log.w("locale SettingsFragment", "updateLanguagePreferenceSummary chiamato ma languagePreference è null");
            return;
        }
        if (languageValue == null) {
            Log.w("locale SettingsFragment", "updateLanguagePreferenceSummary chiamato con languageValue null");
            return;
        }

        CharSequence[] entries = languagePreference.getEntries();
        CharSequence[] entryValues = languagePreference.getEntryValues();

        if (entries == null || entryValues == null || entries.length != entryValues.length) {
            Log.e("locale SettingsFragment", "Entries o EntryValues non validi per languagePreference.");
            languagePreference.setSummary(languageValue); // Fallback al codice lingua
            return;
        }

        boolean found = false;
        for (int i = 0; i < entryValues.length; i++) {
            if (entryValues[i].toString().equals(languageValue)) {
                languagePreference.setSummary(entries[i]);
                found = true;
                break;
            }
        }

        if (!found) {
            languagePreference.setSummary(languageValue);
        }
    }

    private void updateSyncStatus() {
        if (syncStatusPreference != null) {
            SharedPreferences prefs = requireContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            boolean enabled = PreferenceManager.getDefaultSharedPreferences(requireContext()).getBoolean(SyncManager.KEY_SYNC_ENABLED, false);
            if (!enabled) {
                syncStatusPreference.setSummary(R.string.sync_status_disconnected);
            } else {
                long lastSync = getLatestSyncTimestamp(prefs);
                String time;
                if (lastSync <= 0L) {
                    time = "Never";
                } else {
                    java.util.Date date = new java.util.Date(lastSync);
                    time = DateFormat.getDateFormat(requireContext()).format(date)
                            + " " + DateFormat.getTimeFormat(requireContext()).format(date);
                }
                syncStatusPreference.setSummary(getString(R.string.sync_last_time, time));
            }
        }
    }

    private static long getLatestSyncTimestamp(SharedPreferences cursorPrefs) {
        if (cursorPrefs == null) return 0L;
        long latest = cursorPrefs.getLong(KEY_LAST_SYNC, 0L);
        String prefix = KEY_LAST_SYNC + "_";
        for (java.util.Map.Entry<String, ?> entry : cursorPrefs.getAll().entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith(prefix) && entry.getValue() instanceof Long) {
                long ts = (Long) entry.getValue();
                if (ts > latest) {
                    latest = ts;
                }
            }
        }
        return latest;
    }

    public static void triggerRebirthWithAlarmManager(Context context) {
        if (context == null) {return;}
        System.exit(0);
    }

    private void openExternalUrl(String url) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            android.widget.Toast.makeText(
                    requireContext(),
                    R.string.error_no_app_for_link,
                    android.widget.Toast.LENGTH_SHORT
            ).show();
        }
    }

    static String buildTelegramBotUrl(String versionName, String flavor, int sdkInt) {
        String safeVersion = (versionName == null ? "" : versionName.trim())
                .replace('.', '_')
                .replaceAll("[^A-Za-z0-9_-]", "");
        String safeFlavor = (flavor == null ? "" : flavor.trim())
                .replaceAll("[^A-Za-z0-9_-]", "");
        if (!safeFlavor.isEmpty() && safeVersion.endsWith("-" + safeFlavor)) {
            safeVersion = safeVersion.substring(0, safeVersion.length() - safeFlavor.length() - 1);
        }
        StringBuilder payload = new StringBuilder();
        if (!safeVersion.isEmpty()) {
            payload.append("v").append(safeVersion);
        }
        if (!safeFlavor.isEmpty()) {
            if (payload.length() > 0) payload.append("_");
            payload.append(safeFlavor);
        }
        if (sdkInt > 0) {
            if (payload.length() > 0) payload.append("_");
            payload.append("api").append(sdkInt);
        }
        if (payload.length() == 0) {
            return URL_TELEGRAM_ISSUES_BOT;
        }
        String startParam = payload.length() > 64 ? payload.substring(0, 64) : payload.toString();
        return URL_TELEGRAM_ISSUES_BOT + "?start=" + startParam;
    }
}
