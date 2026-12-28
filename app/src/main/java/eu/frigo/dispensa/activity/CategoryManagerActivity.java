package eu.frigo.dispensa.activity;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.adapter.CategoryManagerAdapter;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.data.category.CategoryDefinitionDao;
import eu.frigo.dispensa.data.category.PredefinedCategories;
import eu.frigo.dispensa.util.CategoryShelfLifeHelper;
import eu.frigo.dispensa.util.CategoryTagHelper;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

public class CategoryManagerActivity extends AppCompatActivity implements CategoryManagerAdapter.Listener {

    private static final int FILTER_ALL = 0;
    private static final int FILTER_CUSTOM = 1;
    private static final int FILTER_PREDEFINED = 2;

    private CategoryManagerAdapter adapter;
    private TextView emptyView;
    private RecyclerView recyclerView;

    private final List<CategoryDefinition> allCategories = new ArrayList<>();
    private final Map<Integer, Integer> usageCounts = new HashMap<>();
    private String searchQuery = "";
    private int currentFilter = FILTER_ALL;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_category_manager);

        MaterialToolbar toolbar = findViewById(R.id.toolbar_category_manager);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.title_manage_categories);
        }

        recyclerView = findViewById(R.id.recycler_categories);
        emptyView = findViewById(R.id.tv_categories_empty);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new CategoryManagerAdapter(this);
        recyclerView.setAdapter(adapter);

        TextInputEditText searchEdit = findViewById(R.id.edit_search_categories);
        searchEdit.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                applyFilters();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        ChipGroup filterGroup = findViewById(R.id.chip_group_category_filter);
        filterGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.contains(R.id.chip_filter_custom)) {
                currentFilter = FILTER_CUSTOM;
            } else if (checkedIds.contains(R.id.chip_filter_predefined)) {
                currentFilter = FILTER_PREDEFINED;
            } else {
                currentFilter = FILTER_ALL;
            }
            applyFilters();
        });

        findViewById(R.id.fab_add_category).setOnClickListener(v -> showEditDialog(null));

        loadCategories();
    }

    private void loadCategories() {
        Single.fromCallable(() -> {
            CategoryDefinitionDao dao = AppDatabase.getDatabase(getApplicationContext()).categoryDefinitionDao();
            PredefinedCategories.seedIfMissing(dao);
            List<CategoryDefinition> list = dao.getAllCategoryDefinitionsSync();
            Map<Integer, Integer> counts = new HashMap<>();
            for (CategoryDefinition c : list) {
                counts.put(c.categoryId, dao.countProductLinksForCategory(c.categoryId));
            }
            return new Object[]{list, counts};
        })
        .subscribeOn(Schedulers.io())
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe(result -> {
            @SuppressWarnings("unchecked")
            List<CategoryDefinition> list = (List<CategoryDefinition>) result[0];
            @SuppressWarnings("unchecked")
            Map<Integer, Integer> counts = (Map<Integer, Integer>) result[1];
            allCategories.clear();
            allCategories.addAll(list);
            usageCounts.clear();
            usageCounts.putAll(counts);
            applyFilters();
        }, err -> Toast.makeText(this, err.getMessage(), Toast.LENGTH_SHORT).show());
    }

    private void applyFilters() {
        List<CategoryManagerAdapter.CategoryRow> filtered = new ArrayList<>();
        for (CategoryDefinition cat : allCategories) {
            if (currentFilter == FILTER_CUSTOM && cat.isPredefined) continue;
            if (currentFilter == FILTER_PREDEFINED && !cat.isPredefined) continue;

            if (!searchQuery.isEmpty()) {
                String localized = CategoryShelfLifeHelper.getLocalizedDisplayName(this, cat).toLowerCase(Locale.ROOT);
                String tag = cat.tagName != null ? cat.tagName.toLowerCase(Locale.ROOT) : "";
                if (!localized.contains(searchQuery) && !tag.contains(searchQuery)) {
                    continue;
                }
            }
            Integer count = usageCounts.get(cat.categoryId);
            filtered.add(new CategoryManagerAdapter.CategoryRow(cat, count != null ? count : 0));
        }

        adapter.setItems(filtered);
        boolean isEmpty = filtered.isEmpty();
        emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        recyclerView.setVisibility(isEmpty ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onEditCategory(@NonNull CategoryDefinition category) {
        showEditDialog(category);
    }

    @Override
    public void onDeleteCategory(@NonNull CategoryDefinition category, int productCount) {
        String name = CategoryShelfLifeHelper.getLocalizedDisplayName(this, category);
        new AlertDialog.Builder(this)
                .setTitle(R.string.category_delete_title)
                .setMessage(getString(R.string.category_delete_message, name, productCount))
                .setPositiveButton(R.string.delete, (d, w) ->
                        Single.fromCallable(() -> {
                            AppDatabase.getDatabase(getApplicationContext()).categoryDefinitionDao().delete(category);
                            return true;
                        })
                        .subscribeOn(Schedulers.io())
                        .observeOn(AndroidSchedulers.mainThread())
                        .subscribe(ok -> {
                            Toast.makeText(this, R.string.notify_saved, Toast.LENGTH_SHORT).show();
                            loadCategories();
                        }))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showEditDialog(@Nullable CategoryDefinition existing) {
        View view = getLayoutInflater().inflate(R.layout.dialog_edit_category, null);
        EditText nameEdit = view.findViewById(R.id.edit_category_name);
        TextView tagPreview = view.findViewById(R.id.tv_category_tag_preview);
        LinearLayout swatchContainer = view.findViewById(R.id.layout_color_swatches);
        EditText freezerEdit = view.findViewById(R.id.edit_days_freezer);
        EditText fridgeEdit = view.findViewById(R.id.edit_days_fridge);
        EditText pantryEdit = view.findViewById(R.id.edit_days_pantry);

        final String[] selectedColor = {
                existing != null && existing.colorHex != null && !existing.colorHex.trim().isEmpty()
                        ? existing.colorHex.trim()
                        : CategoryShelfLifeHelper.COLOR_PRESETS[0]
        };

        if (existing != null) {
            nameEdit.setText(CategoryShelfLifeHelper.getLocalizedDisplayName(this, existing));
            nameEdit.setEnabled(!existing.isPredefined);
            tagPreview.setText(existing.tagName);
            if (existing.freezerShelfLifeDays != null && existing.freezerShelfLifeDays > 0) {
                freezerEdit.setText(String.valueOf(existing.freezerShelfLifeDays));
            }
            if (existing.fridgeShelfLifeDays != null && existing.fridgeShelfLifeDays > 0) {
                fridgeEdit.setText(String.valueOf(existing.fridgeShelfLifeDays));
            }
            if (existing.pantryShelfLifeDays != null && existing.pantryShelfLifeDays > 0) {
                pantryEdit.setText(String.valueOf(existing.pantryShelfLifeDays));
            }
        } else {
            nameEdit.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    String normalized = CategoryTagHelper.normalizeTag(s != null ? s.toString() : "", CategoryManagerActivity.this);
                    tagPreview.setText(normalized != null ? normalized : "");
                }
                @Override
                public void afterTextChanged(Editable s) {}
            });
        }

        renderColorSwatches(swatchContainer, selectedColor);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(existing == null ? R.string.category_add_new : R.string.category_edit_title)
                .setView(view)
                .setPositiveButton(R.string.save, (d, w) -> {
                    Integer freezerDays = parseOptionalDays(freezerEdit);
                    Integer fridgeDays = parseOptionalDays(fridgeEdit);
                    Integer pantryDays = parseOptionalDays(pantryEdit);

                    if (existing == null) {
                        String rawName = nameEdit.getText() != null ? nameEdit.getText().toString().trim() : "";
                        String tag = CategoryTagHelper.normalizeTag(rawName, this);
                        if (tag == null) {
                            Toast.makeText(this, R.string.category_name_required, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        CategoryDefinition created = new CategoryDefinition(tag);
                        created.displayNameIt = CategoryShelfLifeHelper.stripLanguagePrefix(tag);
                        created.languageCode = tag.substring(0, 2);
                        created.colorHex = selectedColor[0];
                        created.freezerShelfLifeDays = freezerDays;
                        created.fridgeShelfLifeDays = fridgeDays;
                        created.pantryShelfLifeDays = pantryDays;
                        created.isPredefined = false;
                        saveCategoryAsync(created, true);
                    } else {
                        if (!existing.isPredefined) {
                            String rawName = nameEdit.getText() != null ? nameEdit.getText().toString().trim() : "";
                            if (!rawName.isEmpty()) {
                                existing.displayNameIt = rawName;
                            }
                        }
                        existing.colorHex = selectedColor[0];
                        existing.freezerShelfLifeDays = freezerDays;
                        existing.fridgeShelfLifeDays = fridgeDays;
                        existing.pantryShelfLifeDays = pantryDays;
                        saveCategoryAsync(existing, false);
                    }
                })
                .setNegativeButton(R.string.cancel, null);

        if (existing != null && existing.isPredefined) {
            CategoryDefinition preset = PredefinedCategories.findDefaultByTag(existing.tagName);
            if (preset != null) {
                builder.setNeutralButton(R.string.category_reset_defaults, (d, w) -> {
                    existing.colorHex = preset.colorHex;
                    existing.freezerShelfLifeDays = preset.freezerShelfLifeDays;
                    existing.fridgeShelfLifeDays = preset.fridgeShelfLifeDays;
                    existing.pantryShelfLifeDays = preset.pantryShelfLifeDays;
                    saveCategoryAsync(existing, false);
                });
            }
        }

        builder.show();
    }

    private void renderColorSwatches(LinearLayout container, String[] selectedColor) {
        container.removeAllViews();
        int sizePx = (int) (36 * getResources().getDisplayMetrics().density);
        int marginPx = (int) (8 * getResources().getDisplayMetrics().density);
        int strokePx = (int) (3 * getResources().getDisplayMetrics().density);

        for (String hex : CategoryShelfLifeHelper.COLOR_PRESETS) {
            View swatch = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sizePx, sizePx);
            lp.setMargins(0, 0, marginPx, 0);
            swatch.setLayoutParams(lp);

            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(Color.parseColor(hex));
            if (hex.equalsIgnoreCase(selectedColor[0])) {
                bg.setStroke(strokePx, Color.BLACK);
            }
            swatch.setBackground(bg);

            swatch.setOnClickListener(v -> {
                selectedColor[0] = hex;
                renderColorSwatches(container, selectedColor);
            });
            container.addView(swatch);
        }
    }

    private void saveCategoryAsync(@NonNull CategoryDefinition category, boolean isNew) {
        Single.fromCallable(() -> {
            CategoryDefinitionDao dao = AppDatabase.getDatabase(getApplicationContext()).categoryDefinitionDao();
            if (isNew) {
                long id = dao.insertIgnore(category);
                if (id == -1) {
                    throw new IllegalStateException(getString(R.string.category_already_exists));
                }
            } else {
                dao.update(category);
            }
            return true;
        })
        .subscribeOn(Schedulers.io())
        .observeOn(AndroidSchedulers.mainThread())
        .subscribe(ok -> {
            Toast.makeText(this, R.string.notify_saved, Toast.LENGTH_SHORT).show();
            loadCategories();
        }, err -> Toast.makeText(this, err.getMessage(), Toast.LENGTH_LONG).show());
    }

    @Nullable
    private Integer parseOptionalDays(@NonNull EditText edit) {
        String text = edit.getText() != null ? edit.getText().toString().trim() : "";
        if (text.isEmpty()) {
            return null;
        }
        try {
            int val = Integer.parseInt(text);
            return val > 0 ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
