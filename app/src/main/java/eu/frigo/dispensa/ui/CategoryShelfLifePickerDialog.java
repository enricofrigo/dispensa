package eu.frigo.dispensa.ui;

import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.activity.CategoryManagerActivity;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.CategoryDefinitionDao;
import eu.frigo.dispensa.data.category.PredefinedCategories;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.util.CategoryShelfLifeHelper;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * Shared dialog helper used by AddProductActivity (both play and fdroid) to let
 * users pick a category with a default shelf-life recommendation for the selected
 * storage location type (FREEZER / FRIDGE / PANTRY).
 */
public final class CategoryShelfLifePickerDialog {

    public interface OnCategoryShelfLifeSelectedListener {
        void onSelected(@NonNull CategoryDefinition category, int shelfLifeDays, long suggestedExpiryMillis);
    }

    private CategoryShelfLifePickerDialog() {
    }

    public static void show(
            @NonNull Context context,
            @Nullable StorageLocation selectedLocation,
            @NonNull OnCategoryShelfLifeSelectedListener listener
    ) {
        String storageType = CategoryShelfLifeHelper.resolveStorageType(selectedLocation);
        if (storageType == null) {
            Toast.makeText(context, R.string.category_no_storage_type_hint, Toast.LENGTH_LONG).show();
            return;
        }

        Single.fromCallable(() -> {
            CategoryDefinitionDao dao = AppDatabase.getDatabase(context.getApplicationContext()).categoryDefinitionDao();
            PredefinedCategories.seedIfMissing(dao);
            List<CategoryDefinition> all = dao.getAllCategoryDefinitionsSync();
            List<CategoryDefinition> matching = new ArrayList<>();
            for (CategoryDefinition c : all) {
                Integer days = c.getShelfLifeDaysForStorageType(storageType);
                if (days != null && days > 0) {
                    matching.add(c);
                }
            }
            return matching;
        })
        .subscribeOn(Schedulers.io())
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe(matching -> {
            if (matching.isEmpty()) {
                new AlertDialog.Builder(context)
                        .setTitle(R.string.category_suggest_expiry_title)
                        .setMessage(R.string.category_no_presets_for_type)
                        .setPositiveButton(R.string.title_manage_categories, (d, w) ->
                                context.startActivity(new Intent(context, CategoryManagerActivity.class)))
                        .setNegativeButton(R.string.cancel, null)
                        .show();
                return;
            }

            CharSequence[] labels = new CharSequence[matching.size()];
            for (int i = 0; i < matching.size(); i++) {
                CategoryDefinition cat = matching.get(i);
                int days = cat.getShelfLifeDaysForStorageType(storageType);
                labels[i] = CategoryShelfLifeHelper.getLocalizedDisplayName(context, cat)
                        + " (" + CategoryShelfLifeHelper.formatShelfLifeShort(context, days) + ")";
            }

            new AlertDialog.Builder(context)
                    .setTitle(R.string.category_suggest_expiry_title)
                    .setItems(labels, (d, which) -> {
                        CategoryDefinition chosen = matching.get(which);
                        int days = chosen.getShelfLifeDaysForStorageType(storageType);
                        long expiry = CategoryShelfLifeHelper.computeExpiryDateMillis(System.currentTimeMillis(), days);
                        listener.onSelected(chosen, days, expiry);
                    })
                    .setNeutralButton(R.string.title_manage_categories, (d, w) ->
                            context.startActivity(new Intent(context, CategoryManagerActivity.class)))
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }, err -> Toast.makeText(context, err.getMessage(), Toast.LENGTH_SHORT).show());
    }
}
