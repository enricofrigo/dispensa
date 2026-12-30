package eu.frigo.dispensa.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.activity.ManageDevicesActivity;
import eu.frigo.dispensa.adapter.ReorderLocationsAdapter;
import eu.frigo.dispensa.data.AppDatabase;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.activity.SyncOnboardingActivity;
import eu.frigo.dispensa.util.SimpleItemTouchHelperCallback;
import eu.frigo.dispensa.viewmodel.DispensaViewModel;
import eu.frigo.dispensa.viewmodel.LocationViewModel;

public class ManageLocationsFragment extends Fragment implements
        ReorderLocationsAdapter.OnStartDragListener,
        ReorderLocationsAdapter.OnLocationInteractionListener,
        SimpleItemTouchHelperCallback.ItemTouchHelperListener {

    private static final String TAG = "ManageLocationsFragment";
    private RecyclerView recyclerViewLocations;
    private ReorderLocationsAdapter adapter;
    private LocationViewModel locationViewModel;
    private DispensaViewModel dispensaViewModel;
    private ItemTouchHelper itemTouchHelper;
    private FloatingActionButton fabAddLocation;
    private MaterialToolbar toolbar;
    private SwitchMaterial switchTabStyle;

    public ManageLocationsFragment() {
        // Required empty public constructor
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        locationViewModel = new ViewModelProvider(this).get(LocationViewModel.class);
        dispensaViewModel = new ViewModelProvider(this).get(DispensaViewModel.class);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_manage_locations, container, false);
        toolbar = view.findViewById(R.id.toolbar_manage_locations);
        recyclerViewLocations = view.findViewById(R.id.recyclerView_locations);
        fabAddLocation = view.findViewById(R.id.fab_add_location);
        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        locationViewModel = new ViewModelProvider(requireActivity()).get(LocationViewModel.class);
        dispensaViewModel = new ViewModelProvider(requireActivity()).get(DispensaViewModel.class);

        switchTabStyle = view.findViewById(R.id.switch_tab_style);
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        switchTabStyle.setChecked(prefs.getBoolean(SettingsFragment.KEY_DEFUALT_ICON, false));
        switchTabStyle.setOnCheckedChangeListener((buttonView, isChecked) -> prefs.edit().putBoolean(SettingsFragment.KEY_DEFUALT_ICON, isChecked).apply());

        setupRecyclerView();
        observeLocations();

        fabAddLocation.setOnClickListener(v -> showAddLocationDialog());

        dispensaViewModel.getCurrentDispensaName().observe(getViewLifecycleOwner(), name -> {
            if (name != null) {
                toolbar.setSubtitle(name);
            }
        });

        toolbar.setTitle(getString(R.string.title_manage_locations));
    }

    private void setupRecyclerView() {
        adapter = new ReorderLocationsAdapter(new ArrayList<>(), this, this);
        recyclerViewLocations.setLayoutManager(new LinearLayoutManager(getContext()));
        recyclerViewLocations.setAdapter(adapter);

        SimpleItemTouchHelperCallback callback = new SimpleItemTouchHelperCallback(adapter, this);
        itemTouchHelper = new ItemTouchHelper(callback);
        itemTouchHelper.attachToRecyclerView(recyclerViewLocations);
    }

    private void observeLocations() {
        locationViewModel.getAllLocationsSorted().observe(getViewLifecycleOwner(), locations -> {
            if (locations != null) {
                boolean hasDefault = false;
                for (StorageLocation loc : locations) {
                    if (loc.isDefault()) {
                        hasDefault = true;
                        break;
                    }
                }

                List<StorageLocation> listWithAll = new ArrayList<>();
                StorageLocation allTab = new StorageLocation();
                allTab.setInternalKey(LocationViewModel.ALL_PRODUCTS_INTERNAL_KEY);
                allTab.setId(LocationViewModel.ALL_PRODUCTS_TAB_ID);
                allTab.setPredefined(true);
                allTab.setDefault(!hasDefault); // Se non c'è nessun default esplicitato, "Tutti" è il default
                allTab.setName(getString(R.string.tab_title_all_products));
                listWithAll.add(allTab);
                
                listWithAll.addAll(eu.frigo.dispensa.util.LocationFormatter.getOrderedHierarchically(locations));
                adapter.submitList(listWithAll);
            }
        });
    }

    @Override
    public void onStartDrag(RecyclerView.ViewHolder viewHolder) {
        if (itemTouchHelper != null) {
            itemTouchHelper.startDrag(viewHolder);
        }
    }

    @Override
    public void onEditLocation(StorageLocation location) {
        showEditLocationDialog(location);
    }

    @Override
    public void onDeleteLocation(StorageLocation location) {
        if (location.isPredefined) {
            Toast.makeText(getContext(), getString(R.string.error_delete_default_location), Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(requireContext())
                .setTitle(getString(R.string.delete_location_confirmation_title))
                .setMessage(String.format(getString(R.string.error_delete_location_confirmation), location.name))
                .setPositiveButton(getString(R.string.reomve), (dialog, which) -> {
                    locationViewModel.delete(location);
                    Toast.makeText(getContext(),
                            String.format(getString(R.string.notify_delete_location), location.name),
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(getString(R.string.cancel), null)
                .show();
    }

    public void onOrderChanged(List<StorageLocation> orderedLocations) {
        for (int i = 0; i < orderedLocations.size(); i++) {
            orderedLocations.get(i).setOrderIndex(i);
        }
        locationViewModel.updateOrder(orderedLocations);
        Toast.makeText(getContext(), getString(R.string.notify_saved), Toast.LENGTH_SHORT).show();
    }

    private void showAddLocationDialog() {
        showLocationDialog(null);
    }

    private void showEditLocationDialog(StorageLocation location) {
        showLocationDialog(location);
    }

    @Override
    public void onSetAsDefault(StorageLocation locationToSetAsDefault) {
        Log.d(TAG, "onSetAsDefault: " + locationToSetAsDefault);
        locationViewModel.setAsDefault(locationToSetAsDefault);
    }

    private void showLocationDialog(@Nullable final StorageLocation existingLocation) {
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext());
        String dialogTitle = existingLocation == null ? getString(R.string.add_new_location)
                : getString(R.string.edit_location);
        builder.setTitle(dialogTitle);

        android.widget.LinearLayout container = new android.widget.LinearLayout(requireContext());
        container.setOrientation(android.widget.LinearLayout.VERTICAL);
        int padPx = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(padPx, padPx / 2, padPx, 0);

        final EditText input = new EditText(getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        final int MAX_LOCATION_NAME_LENGTH = 25;
        InputFilter[] filters = new InputFilter[1];
        filters[0] = new InputFilter.LengthFilter(MAX_LOCATION_NAME_LENGTH);
        input.setFilters(filters);
        if (existingLocation != null) {
            input.setText(eu.frigo.dispensa.util.LocationFormatter.getLocalizedName(getContext(), existingLocation));
            if (existingLocation.isPredefined()) {
                input.setEnabled(false);
            }
        }
        container.addView(input);

        final android.widget.TextView typeLabel = new android.widget.TextView(requireContext());
        typeLabel.setText(R.string.location_storage_type_label);
        typeLabel.setPadding(0, padPx / 2, 0, padPx / 4);
        container.addView(typeLabel);

        final String[] typeValues = {
                null,
                StorageLocation.TYPE_FREEZER,
                StorageLocation.TYPE_FRIDGE,
                StorageLocation.TYPE_PANTRY
        };
        final String[] typeLabels = {
                getString(R.string.location_storage_type_none),
                getString(R.string.default_location_freezer_entry),
                getString(R.string.default_location_fridge_entry),
                getString(R.string.default_location_pantry_entry)
        };
        final android.widget.Spinner typeSpinner = new android.widget.Spinner(requireContext());
        android.widget.ArrayAdapter<String> typeAdapter = new android.widget.ArrayAdapter<>(
                requireContext(), android.R.layout.simple_spinner_item, typeLabels);
        typeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        typeSpinner.setAdapter(typeAdapter);

        if (existingLocation != null) {
            String currentType = eu.frigo.dispensa.util.CategoryShelfLifeHelper.resolveStorageType(existingLocation);
            for (int i = 0; i < typeValues.length; i++) {
                if (currentType != null && currentType.equals(typeValues[i])) {
                    typeSpinner.setSelection(i);
                    break;
                }
            }
            if (existingLocation.isPredefined()) {
                typeSpinner.setEnabled(false);
            }
        }
        container.addView(typeSpinner);

        // Parent location selector (max 1 level nesting, only for custom locations without children)
        final List<StorageLocation> allCurrentLocations = locationViewModel.getAllLocationsSorted().getValue();
        final List<String> parentKeys = new ArrayList<>();
        final List<String> parentLabels = new ArrayList<>();
        parentKeys.add(null);
        parentLabels.add(getString(R.string.location_parent_none));
        boolean existingHasChildren = existingLocation != null
                && eu.frigo.dispensa.util.LocationFormatter.hasChildren(existingLocation.getInternalKey(), allCurrentLocations);
        boolean allowParentSelection = (existingLocation == null || !existingLocation.isPredefined()) && !existingHasChildren;

        final android.widget.Spinner parentSpinner = new android.widget.Spinner(requireContext());
        if (allowParentSelection) {
            if (allCurrentLocations != null) {
                for (StorageLocation loc : eu.frigo.dispensa.util.LocationFormatter.getTopLevelLocations(allCurrentLocations)) {
                    if (loc == null || loc.getInternalKey() == null) continue;
                    if (existingLocation != null && loc.getInternalKey().equals(existingLocation.getInternalKey())) continue;
                    parentKeys.add(loc.getInternalKey());
                    parentLabels.add(eu.frigo.dispensa.util.LocationFormatter.getLocalizedName(requireContext(), loc));
                }
            }
            final android.widget.TextView parentLabel = new android.widget.TextView(requireContext());
            parentLabel.setText(R.string.location_parent_label);
            parentLabel.setPadding(0, padPx / 2, 0, padPx / 4);
            container.addView(parentLabel);

            android.widget.ArrayAdapter<String> parentAdapter = new android.widget.ArrayAdapter<>(
                    requireContext(), android.R.layout.simple_spinner_item, parentLabels);
            parentAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            parentSpinner.setAdapter(parentAdapter);

            if (existingLocation != null) {
                String currentParent = eu.frigo.dispensa.util.LocationFormatter.getEffectiveParentKey(existingLocation, allCurrentLocations);
                if (currentParent != null) {
                    int idx = parentKeys.indexOf(currentParent);
                    if (idx >= 0) {
                        parentSpinner.setSelection(idx);
                    }
                }
            }
            container.addView(parentSpinner);
        }

        // Icon picker (only for custom locations)
        final String[] selectedIconKey = { existingLocation != null ? existingLocation.getIconKey() : null };
        if (existingLocation == null || !existingLocation.isPredefined()) {
            final android.widget.LinearLayout iconHeader = new android.widget.LinearLayout(requireContext());
            iconHeader.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            iconHeader.setGravity(android.view.Gravity.CENTER_VERTICAL);
            iconHeader.setPadding(0, padPx / 2, 0, padPx / 4);

            final android.widget.TextView iconLabel = new android.widget.TextView(requireContext());
            iconLabel.setText(R.string.location_icon_label);
            iconLabel.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            iconHeader.addView(iconLabel);

            final android.widget.TextView clearIconBtn = new android.widget.TextView(requireContext());
            clearIconBtn.setText(R.string.location_icon_none);
            clearIconBtn.setPadding(padPx / 3, padPx / 6, padPx / 3, padPx / 6);
            clearIconBtn.setClickable(true);
            clearIconBtn.setFocusable(true);
            android.util.TypedValue outValue = new android.util.TypedValue();
            requireContext().getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, outValue, true);
            clearIconBtn.setBackgroundResource(outValue.resourceId);
            iconHeader.addView(clearIconBtn);
            container.addView(iconHeader);

            final android.widget.GridLayout iconGrid = new android.widget.GridLayout(requireContext());
            iconGrid.setColumnCount(5);
            iconGrid.setUseDefaultMargins(false);
            final float density = getResources().getDisplayMetrics().density;
            final int cellSize = (int) (46 * density);
            final int cellMargin = (int) (4 * density);
            final int iconPad = (int) (10 * density);

            final int colorPrimary = resolveThemeColor(com.google.android.material.R.attr.colorPrimary);
            final int colorPrimaryContainer = resolveThemeColor(com.google.android.material.R.attr.colorPrimaryContainer);
            final int colorOnPrimaryContainer = resolveThemeColor(com.google.android.material.R.attr.colorOnPrimaryContainer);
            final int colorNormal = resolveThemeColor(androidx.appcompat.R.attr.colorControlNormal);

            final List<android.widget.ImageButton> iconButtons = new ArrayList<>();
            final List<eu.frigo.dispensa.util.LocationIconCatalog.IconOption> iconOptions =
                    eu.frigo.dispensa.util.LocationIconCatalog.getAll();

            final Runnable updateSelectionUi = () -> {
                for (int i = 0; i < iconOptions.size(); i++) {
                    String key = iconOptions.get(i).key;
                    android.widget.ImageButton btn = iconButtons.get(i);
                    boolean isSelected = key.equals(selectedIconKey[0]);
                    android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                    bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                    if (isSelected) {
                        bg.setColor(colorPrimaryContainer);
                        bg.setStroke((int) (2 * density), colorPrimary);
                        btn.setImageTintList(android.content.res.ColorStateList.valueOf(colorOnPrimaryContainer));
                    } else {
                        bg.setColor(android.graphics.Color.TRANSPARENT);
                        btn.setImageTintList(android.content.res.ColorStateList.valueOf(colorNormal));
                    }
                    btn.setBackground(bg);
                }
                clearIconBtn.setAlpha(selectedIconKey[0] == null ? 0.4f : 1f);
                clearIconBtn.setEnabled(selectedIconKey[0] != null);
            };

            clearIconBtn.setOnClickListener(v -> {
                selectedIconKey[0] = null;
                updateSelectionUi.run();
            });

            for (eu.frigo.dispensa.util.LocationIconCatalog.IconOption option : iconOptions) {
                android.widget.ImageButton btn = new android.widget.ImageButton(requireContext());
                btn.setImageResource(option.drawableRes);
                btn.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                btn.setPadding(iconPad, iconPad, iconPad, iconPad);
                btn.setContentDescription(option.key);
                android.widget.GridLayout.LayoutParams lp = new android.widget.GridLayout.LayoutParams();
                lp.width = cellSize;
                lp.height = cellSize;
                lp.setMargins(cellMargin, cellMargin, cellMargin, cellMargin);
                btn.setLayoutParams(lp);
                btn.setOnClickListener(v -> {
                    selectedIconKey[0] = option.key.equals(selectedIconKey[0]) ? null : option.key;
                    updateSelectionUi.run();
                });
                iconButtons.add(btn);
                iconGrid.addView(btn);
            }
            updateSelectionUi.run();
            container.addView(iconGrid);
        }

        android.widget.ScrollView scrollView = new android.widget.ScrollView(requireContext());
        scrollView.addView(container);

        builder.setView(scrollView);
        builder.setPositiveButton(existingLocation == null ? getString(R.string.add) : getString(R.string.save),
                (dialog, which) -> {
                    String locationName = input.getText().toString().trim();
                    if (locationName.isEmpty()) {
                        Toast.makeText(getContext(), getString(R.string.error_empty_location), Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    String selectedType = typeValues[typeSpinner.getSelectedItemPosition()];
                    String selectedParentKey = (allowParentSelection && parentSpinner.getSelectedItemPosition() >= 0
                            && parentSpinner.getSelectedItemPosition() < parentKeys.size())
                            ? parentKeys.get(parentSpinner.getSelectedItemPosition())
                            : (existingLocation != null ? existingLocation.getParentKey() : null);

                    if (existingLocation == null) { // Aggiungi Nuova
                        StorageLocation newLocation = new StorageLocation(
                                locationName,
                                "custom_" + UUID.randomUUID().toString().substring(0, 8), // internalKey univoco
                                0, // orderIndex (gestito dal repository)
                                false, // isDefault
                                false // isPredefined
                        );
                        newLocation.setStorageType(selectedType);
                        newLocation.setIconKey(selectedIconKey[0]);
                        newLocation.setParentKey(selectedParentKey);
                        locationViewModel.insert(newLocation);

                        Toast.makeText(getContext(),
                                String.format(getString(R.string.notify_add_location), locationName),
                                Toast.LENGTH_SHORT).show();
                    } else {
                        if (!existingLocation.isPredefined()) {
                            existingLocation.setName(locationName);
                            existingLocation.setStorageType(selectedType);
                            existingLocation.setIconKey(selectedIconKey[0]);
                            existingLocation.setParentKey(selectedParentKey);
                        }
                        locationViewModel.update(existingLocation);
                        Toast.makeText(getContext(), getString(R.string.notify_update_location), Toast.LENGTH_SHORT)
                                .show();
                    }
                });
        builder.setNegativeButton(android.R.string.cancel, (dialog, which) -> dialog.cancel());
        builder.show();
    }

    private int resolveThemeColor(int attrRes) {
        android.util.TypedValue tv = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(attrRes, tv, true);
        if (tv.resourceId != 0) {
            return androidx.core.content.ContextCompat.getColor(requireContext(), tv.resourceId);
        }
        return tv.data;
    }
}