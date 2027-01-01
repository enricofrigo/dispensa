package eu.frigo.dispensa.activity;

import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;

import java.util.Calendar;
import java.util.List;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.adapter.ShoppingTransferAdapter;
import eu.frigo.dispensa.data.shoppinglist.ShoppingTransferItem;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.scanner.ExpiryDateOcrDelegate;
import eu.frigo.dispensa.util.DateConverter;
import eu.frigo.dispensa.util.LocaleHelper;
import eu.frigo.dispensa.viewmodel.ShoppingTransferViewModel;

public class ShoppingTransferActivity extends AppCompatActivity implements ShoppingTransferAdapter.Listener {

    private ShoppingTransferViewModel viewModel;
    private ShoppingTransferAdapter adapter;
    private MaterialButton confirmButton;
    private TextView emptyText;
    private RecyclerView recyclerView;

    private int pendingScanPosition = RecyclerView.NO_POSITION;

    private final ActivityResultLauncher<Intent> expiryScanLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null
                        && pendingScanPosition != RecyclerView.NO_POSITION) {
                    long scannedMs = result.getData().getLongExtra(ExpiryScanActivity.EXTRA_SCANNED_EXPIRY_DATE_MS, 0L);
                    if (scannedMs > 0L) {
                        viewModel.setExpiryDate(pendingScanPosition, scannedMs);
                    }
                }
                pendingScanPosition = RecyclerView.NO_POSITION;
            });

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LocaleHelper.applyLocaleOnCreate(this);
        setContentView(R.layout.activity_shopping_transfer);

        Toolbar toolbar = findViewById(R.id.toolbar_shopping_transfer);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        recyclerView = findViewById(R.id.recyclerViewShoppingTransfer);
        emptyText = findViewById(R.id.textViewEmptyTransfer);
        confirmButton = findViewById(R.id.buttonConfirmTransfer);

        adapter = new ShoppingTransferAdapter(this, ExpiryDateOcrDelegate.isAvailable());
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);

        viewModel = new ViewModelProvider(this).get(ShoppingTransferViewModel.class);
        viewModel.getLocations().observe(this, adapter::setLocations);
        viewModel.getItems().observe(this, items -> {
            adapter.setItems(items);
            boolean hasItems = items != null && !items.isEmpty();
            recyclerView.setVisibility(hasItems ? View.VISIBLE : View.GONE);
            emptyText.setVisibility(hasItems ? View.GONE : View.VISIBLE);
            updateConfirmButton();
        });

        confirmButton.setOnClickListener(v -> {
            confirmButton.setEnabled(false);
            viewModel.confirmTransfer(count -> runOnUiThread(() -> {
                Toast.makeText(
                        this,
                        getString(R.string.shopping_transfer_done, count),
                        Toast.LENGTH_SHORT
                ).show();
                finish();
            }));
        });

        viewModel.loadIfNeeded();
    }

    private void updateConfirmButton() {
        int count = viewModel.getSelectedCount();
        confirmButton.setEnabled(count > 0);
        confirmButton.setText(getString(R.string.shopping_transfer_confirm_count, count));
    }

    @Override
    public void onIncludeChanged(int position, boolean selected) {
        viewModel.setSelected(position, selected);
    }

    @Override
    public void onQuantityChanged(int position, int newQuantity) {
        viewModel.setQuantity(position, newQuantity);
    }

    @Override
    public void onPickLocation(int position, ShoppingTransferItem item) {
        List<StorageLocation> locations = viewModel.getLocations().getValue();
        if (locations == null || locations.isEmpty()) {
            return;
        }
        String[] labels = new String[locations.size()];
        int checkedIndex = -1;
        for (int i = 0; i < locations.size(); i++) {
            StorageLocation loc = locations.get(i);
            labels[i] = loc.getName();
            if (loc.getInternalKey() != null && loc.getInternalKey().equals(item.storageLocationKey)) {
                checkedIndex = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.shopping_transfer_location)
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> {
                    viewModel.setLocation(position, locations.get(which).getInternalKey());
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    public void onPickExpiry(int position, ShoppingTransferItem item) {
        Calendar cal = Calendar.getInstance();
        if (item.expiryDate != null && item.expiryDate > 0L) {
            cal.setTimeInMillis(item.expiryDate);
        }
        DatePickerDialog picker = new DatePickerDialog(
                this,
                (view, year, month, dayOfMonth) ->
                        viewModel.setExpiryDate(position, DateConverter.getTimestampForDate(year, month, dayOfMonth)),
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
        );
        picker.setButton(
                DatePickerDialog.BUTTON_NEUTRAL,
                getString(R.string.no_expiry_date_value),
                (dialog, which) -> viewModel.setExpiryDate(position, 0L)
        );
        picker.show();
    }

    @Override
    public void onScanExpiry(int position, ShoppingTransferItem item) {
        if (!ExpiryDateOcrDelegate.isAvailable()) {
            return;
        }
        pendingScanPosition = position;
        expiryScanLauncher.launch(new Intent(this, ExpiryScanActivity.class));
    }
}
