package eu.frigo.dispensa.ui; // o il tuo package ui

import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import android.util.DisplayMetrics;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import eu.frigo.dispensa.activity.MainActivity;
import eu.frigo.dispensa.R;
import eu.frigo.dispensa.adapter.ProductListAdapter;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.util.DateConverter;
import eu.frigo.dispensa.util.LocationFormatter;
import eu.frigo.dispensa.viewmodel.LocationViewModel;
import eu.frigo.dispensa.viewmodel.ProductViewModel;
import eu.frigo.dispensa.viewmodel.ShoppingListViewModel;

public class ProductListFragment extends Fragment implements SharedPreferences.OnSharedPreferenceChangeListener {

    private static final String ARG_LOCATION_INTERNAL_KEY = "location_internal_key";
    private static final String ARG_IS_ALL_PRODUCTS_MODE = "is_all_products_mode";
    public String storageLocationFilter;
    private ProductViewModel productViewModel;
    private LocationViewModel locationViewModel;
    private ShoppingListViewModel shoppingListViewModel;
    public ProductListAdapter productListAdapter;
    private RecyclerView recyclerView;
    private SwipeRefreshLayout swipeRefreshLayout;
    public static final String PREF_LAYOUT_MANAGER_KEY = "layout_manager_type";
    private String currentLayoutPreferenceKey;
    public static final String LAYOUT_GRID = "grid";
    public static final String LAYOUT_LIST = "list";
    private List<ProductWithCategoryDefinitions> originalProductList = new ArrayList<>();
    private LiveData<List<ProductWithCategoryDefinitions>> productsLiveData = new MutableLiveData<>();
    private String currentSearchQuery = "";
    private ProductSortOrder currentSortOrder = ProductSortOrder.EXPIRY_ASC;
    private boolean isAllProductsMode = true;
    private long specificLocationId = -1L;
    public enum ExpiryFilter {
        ALL,
        EXPIRING_SOON,
        EXPIRED,
        OPENED
    }

    private String locationInternalKeyFilter;
    private TabLayout tabLayoutSubLocations;
    private List<StorageLocation> currentChildLocations = new ArrayList<>();
    private List<String> lastObservedLocationKeys = new ArrayList<>();
    @Nullable
    private String selectedSubLocationKey = null;
    private boolean isUpdatingSubTabs = false;
    private ChipGroup chipGroupFilters;
    private Chip chipFilterAll;
    private Chip chipFilterExpiringSoon;
    private Chip chipFilterExpired;
    private Chip chipFilterOpened;
    private TextView textViewEmptyFilter;
    private ExpiryFilter currentExpiryFilter = ExpiryFilter.ALL;

    public static ProductListFragment newInstance(@Nullable String internalKey) {
        ProductListFragment fragment = new ProductListFragment();
        Bundle args = new Bundle();
        if (internalKey != null) {
            args.putString(ARG_LOCATION_INTERNAL_KEY, internalKey);
        }
        args.putBoolean(ARG_IS_ALL_PRODUCTS_MODE, false);
        fragment.setArguments(args);
        Log.d("PLF_Factory", "newInstanceForLocation created with ID: " + internalKey);
        return fragment;
    }
    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            locationInternalKeyFilter = getArguments().getString(ARG_LOCATION_INTERNAL_KEY);
            if (locationInternalKeyFilter == null) {
                locationInternalKeyFilter = LocationViewModel.ALL_PRODUCTS_INTERNAL_KEY;
                Log.w("ProductListFragment", "onCreate: locationInternalKeyFilter is null after getting from args.");
            }
        } else {
            // locationInternalKeyFilter = LocationViewModel.ALL_PRODUCTS_INTERNAL_KEY;
            Log.w("ProductListFragment", "onCreate: getArguments() is null.");
        }        currentLayoutPreferenceKey = PREF_LAYOUT_MANAGER_KEY;
        productViewModel = new ViewModelProvider(requireActivity()).get(ProductViewModel.class);
        locationViewModel = new ViewModelProvider(requireActivity()).get(LocationViewModel.class);
        shoppingListViewModel = new ViewModelProvider(requireActivity()).get(ShoppingListViewModel.class);
        PreferenceManager.getDefaultSharedPreferences(requireContext())
                .registerOnSharedPreferenceChangeListener(this);
        Log.d("ProductListFragment", "onCreate called with storageLocationFilter: " + storageLocationFilter);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_product_list, container, false); // Crea questo layout
        recyclerView = view.findViewById(R.id.recyclerViewProductsFragment);
        tabLayoutSubLocations = view.findViewById(R.id.tabLayoutSubLocations);
        chipGroupFilters = view.findViewById(R.id.chipGroupFilters);

        if (tabLayoutSubLocations != null) {
            tabLayoutSubLocations.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
                @Override
                public void onTabSelected(TabLayout.Tab tab) {
                    if (isUpdatingSubTabs) return;
                    Object tag = tab.getTag();
                    selectedSubLocationKey = (tag instanceof String) ? (String) tag : null;
                    locationViewModel.setActiveSubLocation(locationInternalKeyFilter, selectedSubLocationKey);
                    filterAndSubmitList();
                }

                @Override
                public void onTabUnselected(TabLayout.Tab tab) {
                }

                @Override
                public void onTabReselected(TabLayout.Tab tab) {
                }
            });
        }
        chipFilterAll = view.findViewById(R.id.chipFilterAll);
        chipFilterExpiringSoon = view.findViewById(R.id.chipFilterExpiringSoon);
        chipFilterExpired = view.findViewById(R.id.chipFilterExpired);
        chipFilterOpened = view.findViewById(R.id.chipFilterOpened);
        textViewEmptyFilter = view.findViewById(R.id.textViewEmptyFilter);

        if (chipGroupFilters != null) {
            chipGroupFilters.setOnCheckedStateChangeListener((group, checkedIds) -> {
                if (checkedIds.contains(R.id.chipFilterExpiringSoon)) {
                    currentExpiryFilter = ExpiryFilter.EXPIRING_SOON;
                } else if (checkedIds.contains(R.id.chipFilterExpired)) {
                    currentExpiryFilter = ExpiryFilter.EXPIRED;
                } else if (checkedIds.contains(R.id.chipFilterOpened)) {
                    currentExpiryFilter = ExpiryFilter.OPENED;
                } else {
                    currentExpiryFilter = ExpiryFilter.ALL;
                }
                filterAndSubmitList();
            });
        }

        productListAdapter = new ProductListAdapter(new ProductListAdapter.ProductDiff(), (ProductListAdapter.OnProductInteractionListener) getActivity());
        recyclerView.setAdapter(productListAdapter);
        swipeRefreshLayout = view.findViewById(R.id.swipeRefreshLayout);
        swipeRefreshLayout.setOnRefreshListener(() -> {
            productViewModel.refreshProducts();
            swipeRefreshLayout.setRefreshing(false);
        });
        swipeRefreshLayout.setColorSchemeResources(android.R.color.holo_blue_bright,
                android.R.color.holo_green_light,
                android.R.color.holo_orange_light,
                android.R.color.holo_red_light);
        setupRecyclerViewLayout();
        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        // Prendi il valore iniziale della query, se disponibile
        String initialQuery = productViewModel.getSearchQuery().getValue();
        currentSearchQuery = (initialQuery == null) ? "" : initialQuery.toLowerCase(Locale.getDefault());
        ProductSortOrder initialSort = productViewModel.getSortOrder().getValue();
        currentSortOrder = initialSort != null ? initialSort : ProductSortOrder.EXPIRY_ASC;
        Log.d("ProductListFragment", "Fragment (" + getUniqueKeyPart() + "): Query iniziale impostata a: '" + currentSearchQuery + "' in onViewCreated");
        observeProducts();
        observeSubLocations();
        observeSearchQuery();
        observeSortOrder();
        observeShoppingList();
    }

    private void observeShoppingList() {
        shoppingListViewModel.getAllItemNames().observe(getViewLifecycleOwner(), names -> {
            if (productListAdapter != null) {
                java.util.Set<String> nameSet = names != null ? new java.util.HashSet<>(names) : new java.util.HashSet<>();
                productListAdapter.updateShoppingListNames(nameSet);
            }
        });
    }
    private void setupRecyclerViewLayout() {
        if (recyclerView == null || productListAdapter == null) return;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        String layoutType = prefs.getString(currentLayoutPreferenceKey, LAYOUT_LIST);

        if (layoutType.equals(LAYOUT_GRID)) {
            DisplayMetrics displayMetrics = getResources().getDisplayMetrics();
            float dpWidth = displayMetrics.widthPixels / displayMetrics.density;
            int desiredColumnWidthDp = 180;
            int spanCount = Math.max(2, (int) (dpWidth / desiredColumnWidthDp));
            recyclerView.setLayoutManager(new GridLayoutManager(getContext(), spanCount));
        } else {
            recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        }
    }
    public void toggleLayoutManager() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        String currentLayout = prefs.getString(currentLayoutPreferenceKey, LAYOUT_LIST);
        String newLayout = currentLayout.equals(LAYOUT_LIST) ? LAYOUT_GRID : LAYOUT_LIST;
        Log.d("ProductListFragment", "Toggling layout to: " + currentLayoutPreferenceKey);
        prefs.edit().putString(currentLayoutPreferenceKey, newLayout).apply();
        // setupRecyclerViewLayout() sarà chiamato da onSharedPreferenceChanged
        // o puoi chiamarlo direttamente se preferisci un aggiornamento immediato
        //setupRecyclerViewLayout(); // Rimuovilo se usi onSharedPreferenceChanged
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        Log.d("ProductListFragment", "onSharedPreferenceChanged called with key: " + key);
        if (key != null) {
            setupRecyclerViewLayout(); // Aggiorna il layout quando la preferenza cambia
            // Potrebbe essere necessario invalidare l'icona del menu in MainActivity
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).invalidateOptionsMenu();
            }
            if (key.equals(SettingsFragment.KEY_EXPIRY_DAYS_BEFORE)) {
                filterAndSubmitList();
            }
        }
    }
    public void onDestroy() {
        super.onDestroy();
        Log.d("ProductListFragment", "onDestroy called");
        PreferenceManager.getDefaultSharedPreferences(requireContext())
                .unregisterOnSharedPreferenceChangeListener(this);
    }
    private void observeSubLocations() {
        if (locationInternalKeyFilter == null
                || locationInternalKeyFilter.equals(LocationViewModel.ALL_PRODUCTS_INTERNAL_KEY)) {
            if (tabLayoutSubLocations != null) {
                tabLayoutSubLocations.setVisibility(View.GONE);
            }
            return;
        }
        locationViewModel.getAllLocationsSorted().observe(getViewLifecycleOwner(), allLocations -> {
            List<StorageLocation> children = LocationFormatter.getChildLocations(locationInternalKeyFilter, allLocations);
            currentChildLocations = children;

            if (children.isEmpty()) {
                selectedSubLocationKey = null;
                locationViewModel.setActiveSubLocation(locationInternalKeyFilter, null);
                if (tabLayoutSubLocations != null) {
                    tabLayoutSubLocations.setVisibility(View.GONE);
                }
                List<String> singleKey = new ArrayList<>();
                singleKey.add(locationInternalKeyFilter);
                if (!singleKey.equals(lastObservedLocationKeys)) {
                    lastObservedLocationKeys = singleKey;
                    observeProductsForKeys(singleKey);
                }
                filterAndSubmitList();
                return;
            }

            // Validate current selection still exists
            String desiredSelection = selectedSubLocationKey != null
                    ? selectedSubLocationKey
                    : locationViewModel.getActiveSubLocation(locationInternalKeyFilter);
            boolean selectionExists = false;
            if (desiredSelection != null) {
                for (StorageLocation child : children) {
                    if (desiredSelection.equals(child.getInternalKey())) {
                        selectionExists = true;
                        break;
                    }
                }
            }
            if (!selectionExists) {
                desiredSelection = null;
            }
            selectedSubLocationKey = desiredSelection;
            locationViewModel.setActiveSubLocation(locationInternalKeyFilter, selectedSubLocationKey);

            // Rebuild sub-tabs
            if (tabLayoutSubLocations != null) {
                isUpdatingSubTabs = true;
                try {
                    tabLayoutSubLocations.removeAllTabs();
                    TabLayout.Tab allTab = tabLayoutSubLocations.newTab();
                    allTab.setText(getString(R.string.tab_title_all_products));
                    allTab.setTag(null);
                    tabLayoutSubLocations.addTab(allTab, selectedSubLocationKey == null);

                    for (StorageLocation child : children) {
                        TabLayout.Tab childTab = tabLayoutSubLocations.newTab();
                        childTab.setText(LocationFormatter.getLocalizedName(requireContext(), child));
                        Integer iconRes = LocationFormatter.getIcon(child);
                        if (iconRes != null) {
                            childTab.setIcon(iconRes);
                        }
                        childTab.setTag(child.getInternalKey());
                        boolean isSelected = child.getInternalKey() != null
                                && child.getInternalKey().equals(selectedSubLocationKey);
                        tabLayoutSubLocations.addTab(childTab, isSelected);
                    }
                    tabLayoutSubLocations.setVisibility(View.VISIBLE);
                } finally {
                    isUpdatingSubTabs = false;
                }
            }

            List<String> keys = new ArrayList<>();
            keys.add(locationInternalKeyFilter);
            for (StorageLocation child : children) {
                if (child.getInternalKey() != null) {
                    keys.add(child.getInternalKey());
                }
            }
            if (!keys.equals(lastObservedLocationKeys)) {
                lastObservedLocationKeys = keys;
                observeProductsForKeys(keys);
            } else {
                filterAndSubmitList();
            }
        });
    }

    private void observeProductsForKeys(List<String> keys) {
        if (productsLiveData != null) {
            productsLiveData.removeObservers(getViewLifecycleOwner());
        }
        if (keys.size() == 1) {
            productsLiveData = productViewModel.getProductsByLocationInternalKey(keys.get(0));
        } else {
            productsLiveData = productViewModel.getProductsByLocationInternalKeys(keys);
        }
        if (productsLiveData == null) {
            originalProductList = new ArrayList<>();
            filterAndSubmitList();
            return;
        }
        productsLiveData.observe(getViewLifecycleOwner(), products -> {
            if (products != null) {
                originalProductList = new ArrayList<>(products);
            } else {
                originalProductList = new ArrayList<>();
            }
            filterAndSubmitList();
        });
    }

    private void observeProducts() {

        if (locationInternalKeyFilter == null || locationInternalKeyFilter.equals(LocationViewModel.ALL_PRODUCTS_INTERNAL_KEY)) {
            Log.d("ProductListFragment", "Observing ALL products for " + getUniqueKeyPart());
            productsLiveData = productViewModel.getAllProductsWithCategories();
        } else {
            Log.d("ProductListFragment", "Observing products for location internalKey: " + locationInternalKeyFilter + " for " + getUniqueKeyPart());
            lastObservedLocationKeys = new ArrayList<>();
            lastObservedLocationKeys.add(locationInternalKeyFilter);
            productsLiveData = productViewModel.getProductsByLocationInternalKey(locationInternalKeyFilter);
        }
        if (productsLiveData == null) {
            Log.e("ProductListFragment", "productsLiveData is NULL for " + getUniqueKeyPart() + ". Mode: All=" + isAllProductsMode + ", LocID=" + specificLocationId);
            originalProductList = new ArrayList<>();
            filterAndSubmitList();
            return;
        }
        productsLiveData.observe(getViewLifecycleOwner(), products -> {
            if (products != null) {
                originalProductList = new ArrayList<>(products); // Copia la lista ricevuta in originalProductList
                Log.d("ProductListFragment", "Fragment (" + getUniqueKeyPart() + "): Prodotti originali ricevuti e originalProductList aggiornata. Dimensione: " + originalProductList.size());
            } else {
                originalProductList = new ArrayList<>(); // Se i prodotti sono null, inizializza a lista vuota
                Log.d("ProductListFragment", "Fragment (" + getUniqueKeyPart() + "): Prodotti ricevuti sono null. originalProductList svuotata.");
            }
            filterAndSubmitList(); // Applica comunque il filtro (che risulterà in una lista vuota per l'adapter)
        });
    }
    private void observeSearchQuery() {
        productViewModel.getSearchQuery().observe(getViewLifecycleOwner(), query -> {
            String newQuery = (query == null) ? "" : query.toLowerCase(Locale.getDefault());
            Log.d("ProductListFragment", "Fragment (" + getUniqueKeyPart() + "): Nuova query di ricerca ricevuta: '" + newQuery + "'");

            if (!currentSearchQuery.equals(newQuery)) {
                currentSearchQuery = newQuery;
                Log.d("ProductListFragment", "Fragment (" + getUniqueKeyPart() + "): currentSearchQuery aggiornata a: '" + currentSearchQuery + "'. Si procede al filtro.");

                if (!originalProductList.isEmpty() || !currentSearchQuery.isEmpty()) {
                    filterAndSubmitList();
                } else {
                    Log.d("ProductListFragment", "Fragment (" + getUniqueKeyPart() + "): Query cambiata, ma originalProductList è vuota e la nuova query è vuota. Non si filtra.");
                }
            } else {
                Log.d("ProductListFragment", "Fragment (" + getUniqueKeyPart() + "): Query ricevuta ('" + newQuery + "') è uguale alla currentSearchQuery. Non si rifiltra.");
            }
        });
    }
    private void observeSortOrder() {
        productViewModel.getSortOrder().observe(getViewLifecycleOwner(), order -> {
            ProductSortOrder resolved = order != null ? order : ProductSortOrder.EXPIRY_ASC;
            if (currentSortOrder != resolved) {
                currentSortOrder = resolved;
                filterAndSubmitList();
            }
        });
    }

    private void filterAndSubmitList() {
        List<ProductWithCategoryDefinitions> locationFilteredList = new ArrayList<>();
        if (selectedSubLocationKey == null) {
            locationFilteredList.addAll(originalProductList);
        } else {
            for (ProductWithCategoryDefinitions productWithDefs : originalProductList) {
                if (productWithDefs.product != null
                        && selectedSubLocationKey.equals(productWithDefs.product.getStorageLocation())) {
                    locationFilteredList.add(productWithDefs);
                }
            }
        }

        List<ProductWithCategoryDefinitions> queryMatchingList = new ArrayList<>();
        if (currentSearchQuery.isEmpty()) {
            queryMatchingList.addAll(locationFilteredList);
        } else {
            for (ProductWithCategoryDefinitions productWithDefs : locationFilteredList) {
                if (ProductSearchMatcher.matches(productWithDefs, currentSearchQuery)) {
                    queryMatchingList.add(productWithDefs);
                }
            }
        }

        long todayTimestamp = DateConverter.getTodayNormalizedTimestamp();
        int daysBeforeWarning = 3;
        if (getContext() != null) {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getContext());
            String daysBeforeStr = prefs.getString(SettingsFragment.KEY_EXPIRY_DAYS_BEFORE, "3");
            try {
                daysBeforeWarning = Integer.parseInt(daysBeforeStr);
            } catch (NumberFormatException e) {
                daysBeforeWarning = 3;
            }
        }
        Calendar warningCalendar = Calendar.getInstance();
        warningCalendar.setTimeInMillis(todayTimestamp);
        warningCalendar.add(Calendar.DAY_OF_YEAR, daysBeforeWarning);
        long warningTimestamp = warningCalendar.getTimeInMillis();

        int totalCount = queryMatchingList.size();
        int expiredCount = 0;
        int expiringSoonCount = 0;
        int openedCount = 0;

        for (ProductWithCategoryDefinitions item : queryMatchingList) {
            if (item.product != null) {
                if (item.product.isOpened() || item.product.getRemainingPercentage() < 100) {
                    openedCount++;
                }
                Long actualExpiry = item.product.getActualExpiryTimestamp();
                if (actualExpiry != null && actualExpiry > 0) {
                    if (actualExpiry < todayTimestamp) {
                        expiredCount++;
                    } else if (actualExpiry <= warningTimestamp) {
                        expiringSoonCount++;
                    }
                }
            }
        }

        if (chipFilterAll != null) {
            chipFilterAll.setText(getString(R.string.filter_all_count, totalCount));
        }
        if (chipFilterExpiringSoon != null) {
            chipFilterExpiringSoon.setText(getString(R.string.filter_expiring_soon_count, expiringSoonCount));
        }
        if (chipFilterExpired != null) {
            chipFilterExpired.setText(getString(R.string.filter_expired_count, expiredCount));
        }
        if (chipFilterOpened != null) {
            chipFilterOpened.setText(getString(R.string.filter_opened_count, openedCount));
        }

        List<ProductWithCategoryDefinitions> finalFilteredList = new ArrayList<>();
        for (ProductWithCategoryDefinitions item : queryMatchingList) {
            if (currentExpiryFilter == ExpiryFilter.ALL) {
                finalFilteredList.add(item);
            } else if (currentExpiryFilter == ExpiryFilter.OPENED) {
                if (item.product != null && (item.product.isOpened() || item.product.getRemainingPercentage() < 100)) {
                    finalFilteredList.add(item);
                }
            } else if (item.product != null) {
                Long actualExpiry = item.product.getActualExpiryTimestamp();
                if (actualExpiry != null && actualExpiry > 0) {
                    if (currentExpiryFilter == ExpiryFilter.EXPIRED && actualExpiry < todayTimestamp) {
                        finalFilteredList.add(item);
                    } else if (currentExpiryFilter == ExpiryFilter.EXPIRING_SOON && actualExpiry >= todayTimestamp && actualExpiry <= warningTimestamp) {
                        finalFilteredList.add(item);
                    }
                }
            }
        }

        if (textViewEmptyFilter != null) {
            if (finalFilteredList.isEmpty() && totalCount > 0) {
                textViewEmptyFilter.setVisibility(View.VISIBLE);
            } else {
                textViewEmptyFilter.setVisibility(View.GONE);
            }
        }

        Log.d("ProductListFragment", "Fragment (" + getUniqueKeyPart() + "): Lista finale filtrata (" + currentExpiryFilter + ", query='" + currentSearchQuery + "'): " + finalFilteredList.size() + " elementi.");

        currentSortOrder.sort(finalFilteredList, Locale.getDefault());

        if (productListAdapter != null) {
            productListAdapter.submitList(finalFilteredList);
            if (!finalFilteredList.isEmpty()) {
                recyclerView.post(() -> {
                    Log.d("PLF_Debug", "Forcing requestLayout for " + getUniqueKeyPart() + " because problem persists.");
                    recyclerView.requestLayout();
                });
            }
        } else {
            Log.e("ProductListFragment", "ProductListAdapter è null in filterAndSubmitList!");
        }
    }
    private String getUniqueKeyPart() {
        return (locationInternalKeyFilter == null) ? "unknown_key" : locationInternalKeyFilter;
    }
}
