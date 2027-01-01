package eu.frigo.dispensa.activity;

import android.content.Context;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.content.Intent;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.snackbar.Snackbar;

import java.util.List;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.adapter.ShoppingListAdapter;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;
import eu.frigo.dispensa.util.LocaleHelper;
import eu.frigo.dispensa.viewmodel.ShoppingListViewModel;

public class ShoppingListActivity extends AppCompatActivity
        implements ShoppingListAdapter.OnShoppingItemInteractionListener {

    public static final String EXTRA_ADDED_ITEM_NAME = "EXTRA_ADDED_ITEM_NAME";
    public static final String EXTRA_ADDED_ITEM_QTY = "EXTRA_ADDED_ITEM_QTY";

    private ShoppingListViewModel shoppingListViewModel;
    private ShoppingListAdapter adapter;
    private TextView textViewEmpty;
    private List<ShoppingItem> currentItems;
    private View coordinatorLayout;
    private View cardInput;
    private View layoutMoveChecked;
    private MaterialButton buttonMoveChecked;
    private int checkedCount = 0;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LocaleHelper.applyLocaleOnCreate(this);
        setContentView(R.layout.activity_shopping_list);
        coordinatorLayout = findViewById(R.id.shopping_list_coordinator);
        cardInput = findViewById(R.id.cardInput);
        layoutMoveChecked = findViewById(R.id.layoutMoveCheckedToInventory);
        buttonMoveChecked = findViewById(R.id.buttonMoveCheckedToInventory);
        if (buttonMoveChecked != null) {
            buttonMoveChecked.setOnClickListener(v -> showTransferModeDialog());
        }

        Toolbar toolbar = findViewById(R.id.toolbar_shopping_list);
        toolbar.setTitle(R.string.shopping_list_title);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        RecyclerView recyclerView = findViewById(R.id.recyclerViewShoppingList);
        textViewEmpty = findViewById(R.id.textViewEmptyShoppingList);

        adapter = new ShoppingListAdapter(new ShoppingListAdapter.ShoppingItemDiff(), this);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);

        shoppingListViewModel = new ViewModelProvider(this).get(ShoppingListViewModel.class);
        shoppingListViewModel.getCurrentDispensaName().observe(this, dispensaName -> {
            if (getSupportActionBar() != null) {
                if (dispensaName != null && !dispensaName.trim().isEmpty()) {
                    getSupportActionBar().setSubtitle(dispensaName.trim());
                } else {
                    getSupportActionBar().setSubtitle(null);
                }
            }
        });
        shoppingListViewModel.getAllItems().observe(this, items -> {
            this.currentItems = items;
            int checked = 0;
            if (items != null && !items.isEmpty()) {
                for (ShoppingItem si : items) {
                    if (si != null && si.isChecked()) {
                        checked++;
                    }
                }
                adapter.submitList(items);
                textViewEmpty.setVisibility(View.GONE);
                recyclerView.setVisibility(View.VISIBLE);
            } else {
                adapter.submitList(null);
                textViewEmpty.setVisibility(View.VISIBLE);
                recyclerView.setVisibility(View.GONE);
            }
            updateMoveCheckedBar(checked);
        });
        shoppingListViewModel.getItemThumbnails().observe(this, adapter::setThumbnails);

        EditText editTextName = findViewById(R.id.editTextItemName);
        EditText editTextQuantity = findViewById(R.id.editTextItemQuantity);
        ImageButton buttonAdd = findViewById(R.id.buttonAddItem);

        buttonAdd.setOnClickListener(v -> {
            String name = editTextName.getText().toString().trim();
            if (name.isEmpty()) {
                editTextName.setError(getString(R.string.error_empty_item_name));
                return;
            }

            int quantity = 1;
            try {
                quantity = Integer.parseInt(editTextQuantity.getText().toString());
            } catch (NumberFormatException ignored) {}

            shoppingListViewModel.addItem(name, quantity);

            editTextName.setText("");
            editTextQuantity.setText("1");
            editTextName.requestFocus();
        });

        if (savedInstanceState == null) {
            handleDeepLinkAddedItemFeedback(getIntent());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleDeepLinkAddedItemFeedback(intent);
    }

    private void handleDeepLinkAddedItemFeedback(Intent intent) {
        if (intent == null || !intent.hasExtra(EXTRA_ADDED_ITEM_NAME)) {
            return;
        }
        String addedName = intent.getStringExtra(EXTRA_ADDED_ITEM_NAME);
        int addedQty = Math.max(1, intent.getIntExtra(EXTRA_ADDED_ITEM_QTY, 1));
        intent.removeExtra(EXTRA_ADDED_ITEM_NAME);
        intent.removeExtra(EXTRA_ADDED_ITEM_QTY);
        if (addedName == null || addedName.trim().isEmpty()) {
            return;
        }
        View anchorRoot = coordinatorLayout != null ? coordinatorLayout : findViewById(android.R.id.content);
        if (anchorRoot != null) {
            Snackbar snackbar = Snackbar.make(
                    anchorRoot,
                    getString(R.string.deeplink_shopping_added, addedName),
                    Snackbar.LENGTH_LONG
            );
            if (cardInput != null) {
                snackbar.setAnchorView(cardInput);
            }
            snackbar.setAction(getString(R.string.cancel).toUpperCase(),
                    v -> shoppingListViewModel.decrementOrRemoveItem(addedName, addedQty));
            snackbar.show();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_shopping_list, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_move_checked_to_inventory) {
            showTransferModeDialog();
            return true;
        } else if (item.getItemId() == R.id.action_clear_checked) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.shopping_list_clear_checked)
                    .setMessage(R.string.shopping_list_clear_confirm)
                    .setPositiveButton(R.string.ok, (dialog, which) ->
                            shoppingListViewModel.clearChecked())
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        } else if (item.getItemId() == R.id.action_share) {
            shareShoppingList();
            return true;
        } else if (item.getItemId() == R.id.action_stock_targets) {
            startActivity(new Intent(this, StockTargetsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void updateMoveCheckedBar(int count) {
        this.checkedCount = count;
        if (layoutMoveChecked == null || buttonMoveChecked == null) {
            return;
        }
        if (count > 0) {
            layoutMoveChecked.setVisibility(View.VISIBLE);
            buttonMoveChecked.setText(getString(R.string.shopping_transfer_move_button, count));
        } else {
            layoutMoveChecked.setVisibility(View.GONE);
        }
    }

    private void showTransferModeDialog() {
        if (checkedCount <= 0) {
            View anchorRoot = coordinatorLayout != null ? coordinatorLayout : findViewById(android.R.id.content);
            if (anchorRoot != null) {
                Snackbar sb = Snackbar.make(anchorRoot, R.string.shopping_transfer_empty, Snackbar.LENGTH_SHORT);
                if (cardInput != null) {
                    sb.setAnchorView(cardInput);
                }
                sb.show();
            }
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.shopping_transfer_dialog_title)
                .setMessage(getString(R.string.shopping_transfer_dialog_message, checkedCount))
                .setPositiveButton(R.string.shopping_transfer_dates_now, (dialog, which) ->
                        startActivity(new Intent(this, ShoppingTransferActivity.class)))
                .setNeutralButton(R.string.shopping_transfer_dates_later, (dialog, which) ->
                        shoppingListViewModel.moveCheckedToInventoryWithoutExpiry(movedCount ->
                                runOnUiThread(() -> {
                                    View anchorRoot = coordinatorLayout != null ? coordinatorLayout : findViewById(android.R.id.content);
                                    if (anchorRoot != null) {
                                        Snackbar sb = Snackbar.make(
                                                anchorRoot,
                                                getString(R.string.shopping_transfer_done, movedCount),
                                                Snackbar.LENGTH_LONG);
                                        if (cardInput != null) {
                                            sb.setAnchorView(cardInput);
                                        }
                                        sb.show();
                                    }
                                })))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void shareShoppingList() {
        if (currentItems == null || currentItems.isEmpty()) {
            return;
        }

        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.share_shopping_list_title)).append(":\n\n");
        for (ShoppingItem item : currentItems) {
            sb.append(item.getName());
            if (item.getQuantity() > 1) {
                sb.append(" (x").append(item.getQuantity()).append(")");
            }
            sb.append("\n");
        }

        Intent sendIntent = new Intent();
        sendIntent.setAction(Intent.ACTION_SEND);
        sendIntent.putExtra(Intent.EXTRA_TEXT, sb.toString());
        sendIntent.setType("text/plain");

        Intent shareIntent = Intent.createChooser(sendIntent, null);
        startActivity(shareIntent);
    }

    @Override
    public void onItemCheckedChanged(eu.frigo.dispensa.data.shoppinglist.ShoppingItem item) {
        shoppingListViewModel.toggleChecked(item);
    }

    @Override
    public void onItemEditRequested(ShoppingItem item) {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_edit_shopping_item, null);
        EditText editTextName = dialogView.findViewById(R.id.editTextEditName);
        EditText editTextQuantity = dialogView.findViewById(R.id.editTextEditQuantity);

        editTextName.setText(item.getName());
        editTextQuantity.setText(String.valueOf(item.getQuantity()));

        new AlertDialog.Builder(this)
                .setTitle(R.string.edit)
                .setView(dialogView)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String newName = editTextName.getText().toString().trim();
                    if (!newName.isEmpty()) {
                        item.setName(newName);
                        try {
                            int newQuantity = Integer.parseInt(editTextQuantity.getText().toString());
                            item.setQuantity(newQuantity);
                        } catch (NumberFormatException ignored) {}
                        shoppingListViewModel.updateItem(item);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
