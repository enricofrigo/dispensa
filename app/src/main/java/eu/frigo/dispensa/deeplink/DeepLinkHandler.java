package eu.frigo.dispensa.deeplink;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.data.product.SyntheticBarcodeGenerator;
import eu.frigo.dispensa.util.LocationFormatter;
import eu.frigo.dispensa.viewmodel.ProductViewModel;
import eu.frigo.dispensa.viewmodel.ShoppingListViewModel;

/**
 * Coordinates execution of parsed {@code dispensa://} deep links outside {@code MainActivity}.
 */
public final class DeepLinkHandler {

    public interface Host {
        @NonNull
        Context getContext();

        void runOnUi(@NonNull Runnable action);

        void openShoppingList(@Nullable String addedItemName, int addedQuantity);

        void launchScannerIn();

        void launchScannerOut();

        void launchVoiceAdd();

        void consumeProductImmediately(@NonNull Product product);

        void showConsumeCandidates(
                @NonNull List<Product> matches,
                @NonNull Map<Integer, String> dispensaNamesById,
                @NonNull Map<String, String> locationNamesByKey);

        void selectLocationTab(@Nullable String internalKey);

        void showSnackbar(@NonNull String message, @Nullable String actionLabel, @Nullable Runnable action);
    }

    private final Host host;
    private final ProductViewModel productViewModel;
    private final ShoppingListViewModel shoppingListViewModel;

    public DeepLinkHandler(
            @NonNull Host host,
            @NonNull ProductViewModel productViewModel,
            @NonNull ShoppingListViewModel shoppingListViewModel) {
        this.host = host;
        this.productViewModel = productViewModel;
        this.shoppingListViewModel = shoppingListViewModel;
    }

    /**
     * Parses and handles an incoming {@link Intent}. Returns {@code true} if the intent
     * contained a recognized {@code dispensa://} deep link and was handled.
     */
    public boolean handleIntent(@Nullable Intent intent) {
        if (intent == null || !Intent.ACTION_VIEW.equals(intent.getAction())) {
            return false;
        }
        Uri data = intent.getData();
        DeepLinkAction action = DeepLinkParser.parse(data);
        if (action == null) {
            return false;
        }

        if (action instanceof DeepLinkAction.ShoppingAdd) {
            handleShoppingAdd((DeepLinkAction.ShoppingAdd) action);
        } else if (action instanceof DeepLinkAction.PantryScan) {
            handlePantryScan((DeepLinkAction.PantryScan) action);
        } else if (action instanceof DeepLinkAction.PantryConsume) {
            handlePantryConsume((DeepLinkAction.PantryConsume) action);
        } else if (action instanceof DeepLinkAction.PantryAddManual) {
            handlePantryAddManual((DeepLinkAction.PantryAddManual) action);
        } else if (action instanceof DeepLinkAction.PantryVoiceAdd) {
            host.launchVoiceAdd();
        }
        return true;
    }

    private void handleShoppingAdd(@NonNull DeepLinkAction.ShoppingAdd action) {
        if (action.hasItem() && action.itemName != null) {
            shoppingListViewModel.addItem(action.itemName, action.quantity);
            host.openShoppingList(action.itemName, action.quantity);
        } else {
            host.openShoppingList(null, 0);
        }
    }

    private void handlePantryScan(@NonNull DeepLinkAction.PantryScan action) {
        if (action.mode == DeepLinkAction.ScanMode.OUT) {
            host.launchScannerOut();
        } else {
            host.launchScannerIn();
        }
    }

    private void handlePantryConsume(@NonNull DeepLinkAction.PantryConsume action) {
        productViewModel.getConsumeCandidatesByQueryAsync(action.query,
                (matches, dispensaNamesById, locationNamesByKey) -> host.runOnUi(() -> {
                    if (matches == null || matches.isEmpty()) {
                        Context ctx = host.getContext();
                        String msg = ctx.getString(R.string.deeplink_consume_not_found, action.query);
                        host.showSnackbar(msg, ctx.getString(R.string.action_add_to_cart), () -> {
                            shoppingListViewModel.addItem(action.query, 1);
                            host.openShoppingList(action.query, 1);
                        });
                    } else if (matches.size() == 1) {
                        host.consumeProductImmediately(matches.get(0));
                    } else {
                        host.showConsumeCandidates(matches, dispensaNamesById, locationNamesByKey);
                    }
                }));
    }

    private void handlePantryAddManual(@NonNull DeepLinkAction.PantryAddManual action) {
        saveManualProduct(action.name, action.expiryEpochMs, action.rawLocation, action.quantity, action.expiryInvalid);
    }

    public void saveManualProduct(
            @NonNull String name,
            @Nullable Long expiryEpochMs,
            @Nullable String rawLocation,
            int quantity,
            boolean expiryInvalid) {
        Context appContext = host.getContext().getApplicationContext();
        String syntheticBarcode;
        try {
            syntheticBarcode = SyntheticBarcodeGenerator.generate(name);
        } catch (IllegalArgumentException e) {
            host.showSnackbar(appContext.getString(R.string.deeplink_invalid_parameters), null, null);
            return;
        }

        productViewModel.insertOrIncrementManualProductAsync(
                name,
                syntheticBarcode,
                expiryEpochMs,
                quantity,
                locations -> LocationResolver.resolveInternalKey(appContext, rawLocation, locations),
                result -> host.runOnUi(() -> {
                    if (result == null || result.savedProduct == null) {
                        return;
                    }
                    host.selectLocationTab(result.resolvedLocationKey);

                    Context ctx = host.getContext();
                    String locDisplay = LocationFormatter.getDisplayLocationName(ctx, result.resolvedLocationKey);
                    if (locDisplay == null || locDisplay.trim().isEmpty()) {
                        locDisplay = (result.resolvedLocationName != null && !result.resolvedLocationName.trim().isEmpty())
                                ? result.resolvedLocationName
                                : result.resolvedLocationKey;
                    }
                    String msg = expiryInvalid
                            ? ctx.getString(R.string.deeplink_manual_added_invalid_expiry, name, locDisplay)
                            : ctx.getString(R.string.deeplink_manual_added, name, locDisplay);

                    Runnable undo = () -> {
                        if (result.wasIncremented && result.previousProduct != null) {
                            productViewModel.update(result.previousProduct);
                        } else {
                            productViewModel.delete(result.savedProduct);
                        }
                    };
                    host.showSnackbar(msg, ctx.getString(R.string.cancel).toUpperCase(), undo);
                })
        );
    }
}
