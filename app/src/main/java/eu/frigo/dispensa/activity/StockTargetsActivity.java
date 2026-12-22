package eu.frigo.dispensa.activity;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.adapter.StockTargetAdapter;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.stocktarget.ProductStockTarget;
import eu.frigo.dispensa.ui.StockTargetDialogHelper;
import eu.frigo.dispensa.util.LocaleHelper;
import eu.frigo.dispensa.viewmodel.ShoppingListViewModel;

public class StockTargetsActivity extends AppCompatActivity
        implements StockTargetAdapter.OnStockTargetInteractionListener {

    private ShoppingListViewModel viewModel;
    private StockTargetAdapter adapter;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LocaleHelper.applyLocaleOnCreate(this);
        setContentView(R.layout.activity_stock_targets);

        Toolbar toolbar = findViewById(R.id.toolbar_stock_targets);
        toolbar.setTitle(R.string.stock_target_label);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        RecyclerView recyclerView = findViewById(R.id.recyclerViewStockTargets);
        TextView emptyView = findViewById(R.id.textViewEmptyStockTargets);

        adapter = new StockTargetAdapter(this);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);

        viewModel = new ViewModelProvider(this).get(ShoppingListViewModel.class);
        viewModel.getCurrentDispensaName().observe(this, dispensaName -> {
            if (getSupportActionBar() != null) {
                if (dispensaName != null && !dispensaName.trim().isEmpty()) {
                    getSupportActionBar().setSubtitle(dispensaName.trim());
                } else {
                    getSupportActionBar().setSubtitle(null);
                }
            }
        });
        viewModel.getAllStockTargets().observe(this, targets -> {
            if (targets != null && !targets.isEmpty()) {
                adapter.submitList(targets);
                recyclerView.setVisibility(View.VISIBLE);
                emptyView.setVisibility(View.GONE);
            } else {
                adapter.submitList(null);
                recyclerView.setVisibility(View.GONE);
                emptyView.setVisibility(View.VISIBLE);
            }
        });
    }

    @Override
    public void onEditRequested(ProductStockTarget target) {
        Product placeholder = new Product();
        placeholder.setProductName(target.displayName);
        placeholder.setBarcode(target.barcode);
        placeholder.dispensaId = target.dispensaId;
        StockTargetDialogHelper.show(
                this,
                placeholder,
                target.targetQuantity,
                newQuantity -> viewModel.updateOrDeleteStockTarget(target, newQuantity));
    }

    @Override
    public void onDeleteRequested(ProductStockTarget target) {
        viewModel.updateOrDeleteStockTarget(target, 0);
    }
}
