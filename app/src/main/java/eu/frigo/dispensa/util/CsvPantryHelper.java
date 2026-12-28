package eu.frigo.dispensa.util;

import android.app.Activity;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.Repository;
import eu.frigo.dispensa.data.backup.CsvPantryCodec;
import eu.frigo.dispensa.data.dispensa.Dispensa;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.data.product.Product;

/**
 * Coordinates external CSV export and validated all-or-nothing (with explicit user confirmation
 * on row errors) CSV import into Room via {@link Repository}.
 */
public final class CsvPantryHelper {
    private static final int MAX_DISPLAYED_ERRORS = 10;

    public interface ImportCallback {
        void onComplete(int importedCount, int createdPantriesCount);
        void onError(String message);
    }

    private CsvPantryHelper() {
    }

    public static void exportDispensaToCsv(Activity activity, Dispensa dispensa, Uri uri, Runnable onSuccess, ImportCallback onError) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(activity);
                List<StorageLocation> locations = db.storageLocationDao().getAllLocationsSortedSync(dispensa.id);
                Map<String, String> locationKeyToName = new HashMap<>();
                if (locations != null) {
                    for (StorageLocation loc : locations) {
                        if (loc != null && loc.getInternalKey() != null) {
                            locationKeyToName.put(loc.getInternalKey(), loc.getName());
                        }
                    }
                }

                List<Product> products = db.productDao().getActiveProductsByDispensaSync(dispensa.id);
                List<CsvPantryCodec.CsvRow> rows = new ArrayList<>();
                if (products != null) {
                    for (Product p : products) {
                        String locName = p.getStorageLocation() != null
                                ? locationKeyToName.getOrDefault(p.getStorageLocation(), p.getStorageLocation())
                                : "";
                        rows.add(new CsvPantryCodec.CsvRow(
                                0,
                                dispensa.getName(),
                                p.getProductName(),
                                p.getExpiryDate(),
                                p.getQuantity(),
                                locName,
                                p.getBarcode(),
                                p.getNote()
                        ));
                    }
                }

                String csv = CsvPantryCodec.exportToCsv(rows, true);
                try (OutputStream os = activity.getContentResolver().openOutputStream(uri)) {
                    if (os == null) {
                        throw new IOException("Unable to open output stream");
                    }
                    os.write(csv.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }

                activity.runOnUiThread(onSuccess);
            } catch (Exception e) {
                activity.runOnUiThread(() -> onError.onError(e.getMessage()));
            }
        });
    }

    public static void validateAndImportCsv(
            Activity activity,
            Uri uri,
            @Nullable Dispensa targetDispensa,
            ImportCallback callback
    ) {
        AppDatabase.databaseWriteExecutor.execute(() -> {
            CsvPantryCodec.ParseResult result;
            try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                if (is == null) {
                    activity.runOnUiThread(() -> callback.onError(activity.getString(R.string.csv_error_open_file)));
                    return;
                }
                result = CsvPantryCodec.parseAndValidate(is);
            } catch (Exception e) {
                activity.runOnUiThread(() -> callback.onError(e.getMessage()));
                return;
            }

            if (result.hasFatalError()) {
                String msg = formatFatalError(activity, result.fatalError);
                activity.runOnUiThread(() -> new AlertDialog.Builder(activity)
                        .setTitle(R.string.csv_validation_failed_title)
                        .setMessage(msg)
                        .setPositiveButton(R.string.ok, null)
                        .show());
                return;
            }

            if (!result.rowErrors.isEmpty()) {
                String details = formatRowErrors(activity, result);
                activity.runOnUiThread(() -> {
                    AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                            .setTitle(R.string.csv_validation_failed_title)
                            .setMessage(details)
                            .setNegativeButton(R.string.cancel, null);
                    if (!result.validRows.isEmpty()) {
                        builder.setPositiveButton(
                                activity.getString(R.string.csv_import_valid_only, result.validRows.size()),
                                (dialog, which) -> AppDatabase.databaseWriteExecutor.execute(
                                        () -> persistRows(activity, result.validRows, targetDispensa, callback)
                                )
                        );
                    }
                    builder.show();
                });
                return;
            }

            if (result.validRows.isEmpty()) {
                activity.runOnUiThread(() -> callback.onError(activity.getString(R.string.csv_error_empty)));
                return;
            }

            persistRows(activity, result.validRows, targetDispensa, callback);
        });
    }

    private static void persistRows(
            Activity activity,
            List<CsvPantryCodec.CsvRow> rows,
            @Nullable Dispensa targetDispensa,
            ImportCallback callback
    ) {
        try {
            AppDatabase db = AppDatabase.getDatabase(activity);
            Repository repo = Repository.getInstance(activity.getApplication());
            int[] counts = new int[2]; // [importedProducts, createdPantries]

            db.runInTransaction(() -> {
                Map<String, Integer> pantryNameToId = new HashMap<>();
                List<Dispensa> existingPantries = db.dispensaDao().getAllDispenseSync();
                if (existingPantries != null) {
                    for (Dispensa d : existingPantries) {
                        if (d != null && d.getName() != null) {
                            pantryNameToId.put(d.getName().trim().toLowerCase(Locale.ROOT), d.id);
                        }
                    }
                }

                Map<Integer, Map<String, String>> pantryLocationsCache = new HashMap<>();
                String fallbackPantryName = activity.getString(R.string.csv_default_pantry_name);

                for (CsvPantryCodec.CsvRow row : rows) {
                    int dispensaId;
                    if (targetDispensa != null) {
                        dispensaId = targetDispensa.id;
                    } else {
                        String rawPantry = (row.pantry != null && !row.pantry.trim().isEmpty())
                                ? row.pantry.trim()
                                : fallbackPantryName;
                        String key = rawPantry.toLowerCase(Locale.ROOT);
                        Integer existingId = pantryNameToId.get(key);
                        if (existingId != null) {
                            dispensaId = existingId;
                        } else {
                            Dispensa newDispensa = new Dispensa(rawPantry, false);
                            long insertedId = repo.insertDispensaSync(newDispensa, true);
                            dispensaId = (int) insertedId;
                            pantryNameToId.put(key, dispensaId);
                            counts[1]++;
                        }
                    }

                    String locationKey = resolveOrCreateLocationKey(db, repo, pantryLocationsCache, dispensaId, row.location);
                    Product product = new Product(
                            row.barcode != null ? row.barcode : "",
                            row.quantity > 0 ? row.quantity : 1,
                            row.expiryTimestampMs,
                            row.name,
                            null,
                            locationKey,
                            0L,
                            -1,
                            row.notes
                    );
                    product.dispensaId = dispensaId;
                    product.lastModified = System.currentTimeMillis();
                    repo.insert(product);
                    counts[0]++;
                }
            });

            activity.runOnUiThread(() -> callback.onComplete(counts[0], counts[1]));
        } catch (Exception e) {
            activity.runOnUiThread(() -> callback.onError(e.getMessage()));
        }
    }

    private static String resolveOrCreateLocationKey(
            AppDatabase db,
            Repository repo,
            Map<Integer, Map<String, String>> cache,
            int dispensaId,
            @Nullable String rawLocation
    ) {
        if (rawLocation == null || rawLocation.trim().isEmpty()) {
            return "pantry";
        }
        String trimmed = rawLocation.trim();
        Map<String, String> locMap = cache.get(dispensaId);
        if (locMap == null) {
            locMap = new HashMap<>();
            List<StorageLocation> existing = db.storageLocationDao().getAllLocationsSortedSync(dispensaId);
            if (existing != null) {
                for (StorageLocation loc : existing) {
                    if (loc == null) continue;
                    if (loc.getInternalKey() != null) {
                        locMap.put(loc.getInternalKey().trim().toLowerCase(Locale.ROOT), loc.getInternalKey());
                    }
                    if (loc.getName() != null) {
                        locMap.put(loc.getName().trim().toLowerCase(Locale.ROOT), loc.getInternalKey());
                    }
                }
            }
            cache.put(dispensaId, locMap);
        }

        String normalized = trimmed.toLowerCase(Locale.ROOT);
        String existingKey = locMap.get(normalized);
        if (existingKey != null) {
            return existingKey;
        }

        String newKey = "csv_" + UUID.randomUUID().toString().substring(0, 8);
        StorageLocation created = new StorageLocation();
        created.setName(trimmed);
        created.setInternalKey(newKey);
        created.dispensaId = dispensaId;
        created.setOrderIndex(locMap.size());
        created.setDefault(false);
        repo.insertLocation(created);
        locMap.put(normalized, newKey);
        return newKey;
    }

    private static String formatFatalError(Activity activity, CsvPantryCodec.FatalError error) {
        switch (error) {
            case FILE_TOO_LARGE:
                return activity.getString(R.string.csv_error_file_too_large);
            case TOO_MANY_ROWS:
                return activity.getString(R.string.csv_error_too_many_rows, CsvPantryCodec.MAX_ROWS);
            case MISSING_NAME_COLUMN:
                return activity.getString(R.string.csv_error_missing_name_column);
            case EMPTY_FILE:
            default:
                return activity.getString(R.string.csv_error_empty);
        }
    }

    private static String formatRowErrors(Activity activity, CsvPantryCodec.ParseResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append(activity.getString(R.string.csv_validation_errors_summary, result.rowErrors.size(), result.validRows.size()));
        sb.append("\n\n");
        int limit = Math.min(MAX_DISPLAYED_ERRORS, result.rowErrors.size());
        for (int i = 0; i < limit; i++) {
            CsvPantryCodec.RowError err = result.rowErrors.get(i);
            String reason;
            switch (err.type) {
                case MISSING_NAME:
                    reason = activity.getString(R.string.csv_row_err_missing_name);
                    break;
                case INVALID_EXPIRY:
                    reason = activity.getString(R.string.csv_row_err_invalid_expiry, err.rawValue);
                    break;
                case INVALID_QUANTITY:
                    reason = activity.getString(R.string.csv_row_err_invalid_quantity, err.rawValue);
                    break;
                default:
                    reason = err.rawValue;
                    break;
            }
            sb.append("• ").append(activity.getString(R.string.csv_row_err_line, err.lineNumber, reason)).append('\n');
        }
        if (result.rowErrors.size() > limit) {
            sb.append("• ... (+").append(result.rowErrors.size() - limit).append(")\n");
        }
        return sb.toString().trim();
    }
}
