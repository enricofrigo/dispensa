package eu.frigo.dispensa.adapter; // Crea un package adapter o simile

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Calendar;
import java.util.HashSet;
import java.util.Set;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.ui.SettingsFragment;
import eu.frigo.dispensa.util.DateConverter;

public class ProductListAdapter extends ListAdapter<ProductWithCategoryDefinitions, ProductListAdapter.ProductViewHolder> {

    private final OnProductInteractionListener interactionListener;
    private Set<String> shoppingListProductNames = new HashSet<>();

    public interface OnProductInteractionListener {
        void onProductItemClickedForQuantity(ProductWithCategoryDefinitions product);
        void onEditActionClicked(ProductWithCategoryDefinitions product);
        void onDeleteActionClicked(ProductWithCategoryDefinitions product);
        void onProductMoveClicked(ProductWithCategoryDefinitions product);
        void onShoppingCartToggled(ProductWithCategoryDefinitions product, boolean currentlyInList);
    }

    public ProductListAdapter(@NonNull DiffUtil.ItemCallback<ProductWithCategoryDefinitions> diffCallback, OnProductInteractionListener listener) {
        super(diffCallback);
        interactionListener=listener;
    }

    @NonNull
    @Override
    public ProductViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.list_item_product, parent, false);
        return new ProductViewHolder(itemView, interactionListener);
    }

    @SuppressLint("UnsafeOptInUsageError")
    @Override
    public void onBindViewHolder(@NonNull ProductViewHolder holder, int position) {
        holder.bind(getItem(position), shoppingListProductNames);
    }

    public void updateShoppingListNames(Set<String> names) {
        this.shoppingListProductNames = names != null ? names : new HashSet<>();
        notifyDataSetChanged();
    }

    static class ProductViewHolder extends RecyclerView.ViewHolder implements View.OnCreateContextMenuListener {
        private final TextView textViewQuantity;
        private final TextView textViewExpiryDate;
        private final TextView textViewProductName;
        private final ImageView imageViewProduct;
        private final MaterialCardView cardProductItem;
        private final OnProductInteractionListener listenerInternal;
        private final ImageButton buttonShoppingCart;
        private final ImageButton buttonConsumeProduct;
        private final ImageButton buttonDeleteProduct;
        private final LinearProgressIndicator progressRemaining;
        private ProductWithCategoryDefinitions currentProduct;
        private final ImageView imageViewOpenedIcon;

        ProductViewHolder(View itemView, OnProductInteractionListener listener) {
            super(itemView);
            this.listenerInternal = listener;
            textViewQuantity = itemView.findViewById(R.id.textViewItemQuantity);
            textViewExpiryDate = itemView.findViewById(R.id.textViewItemExpiryDate);
            textViewProductName = itemView.findViewById(R.id.textViewItemProductName);
            imageViewProduct = itemView.findViewById(R.id.imageViewItemProduct);
            cardProductItem = itemView.findViewById(R.id.card_product_item);
            imageViewOpenedIcon = itemView.findViewById(R.id.imageViewOpenedIcon);
            buttonShoppingCart = itemView.findViewById(R.id.buttonShoppingCart);
            buttonConsumeProduct = itemView.findViewById(R.id.buttonConsumeProduct);
            buttonDeleteProduct = itemView.findViewById(R.id.buttonDeleteProduct);
            progressRemaining = itemView.findViewById(R.id.progressRemaining);
            itemView.setOnCreateContextMenuListener(this);
        }

        void bind(ProductWithCategoryDefinitions product, Set<String> shoppingListNames) {
            this.currentProduct = product;

            int remaining = product.product.getRemainingPercentage();
            boolean isOpened = product.product.isOpened() || remaining < 100;

            if (isOpened) {
                imageViewOpenedIcon.setVisibility(View.VISIBLE);
            } else {
                imageViewOpenedIcon.setVisibility(View.GONE);
            }

            if (progressRemaining != null) {
                if (remaining < 100) {
                    progressRemaining.setProgressCompat(remaining, false);
                    progressRemaining.setVisibility(View.VISIBLE);
                    int progressColor;
                    if (remaining > 50) {
                        progressColor = ContextCompat.getColor(itemView.getContext(), R.color.md_theme_primary);
                    } else if (remaining > 25) {
                        progressColor = ContextCompat.getColor(itemView.getContext(), R.color.product_expiring_soon_stroke);
                    } else {
                        progressColor = ContextCompat.getColor(itemView.getContext(), R.color.product_expired_stroke);
                    }
                    progressRemaining.setIndicatorColor(progressColor);
                } else {
                    progressRemaining.setVisibility(View.GONE);
                }
            }

            if (product.product.getProductName() != null && !product.product.getProductName().isEmpty()) {
                textViewProductName.setText(product.product.getProductName());
                textViewProductName.setVisibility(View.VISIBLE);
            } else {
                textViewProductName.setText(product.product.getBarcode());
            }

            if (remaining < 100) {
                textViewQuantity.setText(itemView.getContext().getString(R.string.quantity_label_with_percentage, product.product.getQuantity(), remaining));
            } else {
                textViewQuantity.setText(itemView.getContext().getString(R.string.quantity_label, product.product.getQuantity()));
            }

            textViewExpiryDate.setText(itemView.getContext().getString(R.string.expiry_date_label, product.product.getExpiryDateString()));
            if (product.product.getImageUrl() != null && !product.product.getImageUrl().trim().isEmpty()) {
                Glide.with(itemView.getContext())
                        .load(product.product.getImageUrl())
                        .placeholder(R.drawable.ic_placeholder_image)
                        .error(R.drawable.ic_placeholder_image)
                        .into(imageViewProduct);
                imageViewProduct.setVisibility(View.VISIBLE);
            } else {
                imageViewProduct.setImageResource(R.drawable.ic_placeholder_image);
                imageViewProduct.setVisibility(View.VISIBLE);
            }

            // Shopping cart button
            String productName = product.product.getProductName();
            boolean inList = productName != null && shoppingListNames.contains(productName);
            if (inList) {
                buttonShoppingCart.setImageResource(R.drawable.ic_cart_minus);
                buttonShoppingCart.setContentDescription(itemView.getContext().getString(R.string.shopping_list_remove));
            } else {
                buttonShoppingCart.setImageResource(R.drawable.ic_cart_plus);
                buttonShoppingCart.setContentDescription(itemView.getContext().getString(R.string.shopping_list_add));
            }
            buttonShoppingCart.setOnClickListener(v -> {
                if (listenerInternal != null && currentProduct != null) {
                    String name = currentProduct.product.getProductName();
                    boolean currentlyInList = name != null && shoppingListNames.contains(name);

                    listenerInternal.onShoppingCartToggled(currentProduct, currentlyInList);
                }
            });

            if (buttonConsumeProduct != null) {
                buttonConsumeProduct.setOnClickListener(v -> {
                    if (listenerInternal != null && currentProduct != null) {
                        listenerInternal.onProductItemClickedForQuantity(currentProduct);
                    }
                });
            }

            if (buttonDeleteProduct != null) {
                buttonDeleteProduct.setOnClickListener(v -> {
                    if (listenerInternal != null && currentProduct != null) {
                        listenerInternal.onDeleteActionClicked(currentProduct);
                    }
                });
            }
            
            Long actualExpiry = product.product.getActualExpiryTimestamp();
            if (actualExpiry != null && actualExpiry > 0) {
                textViewExpiryDate.setText(String.format(textViewExpiryDate.getContext().getString(R.string.exp_date), product.product.getActualExpiryDateString()));
                textViewExpiryDate.setVisibility(View.VISIBLE);

                long todayTimestamp = DateConverter.getTodayNormalizedTimestamp();

                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(itemView.getContext());
                String daysBeforeStr = prefs.getString(SettingsFragment.KEY_EXPIRY_DAYS_BEFORE, "3");
                int daysBeforeWarning;
                try {
                    daysBeforeWarning = Integer.parseInt(daysBeforeStr);
                } catch (NumberFormatException e) {
                    daysBeforeWarning = 3;
                }

                Calendar warningCalendar = Calendar.getInstance();
                warningCalendar.setTimeInMillis(todayTimestamp);
                warningCalendar.add(Calendar.DAY_OF_YEAR, daysBeforeWarning);
                Log.d("ProductViewHolder", "Warning date set to: " + warningCalendar.getTime());
                long warningTimestamp = warningCalendar.getTimeInMillis();

                // Stato 1: Scaduto
                if (actualExpiry < todayTimestamp) {
                    textViewExpiryDate.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.product_expired_text));
                    if (cardProductItem != null) {
                        cardProductItem.setStrokeColor(ContextCompat.getColor(itemView.getContext(), R.color.product_expired_stroke));
                        cardProductItem.setStrokeWidth(itemView.getResources().getDimensionPixelSize(R.dimen.card_stroke_width_highlighted)); // Definisci questa dimen
                    }
                }
                // Stato 2: In scadenza a breve
                else if (actualExpiry <= warningTimestamp) {
                    textViewExpiryDate.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.product_expiring_soon_text));
                    if (cardProductItem != null) {
                        cardProductItem.setStrokeColor(ContextCompat.getColor(itemView.getContext(), R.color.product_expiring_soon_stroke));
                        cardProductItem.setStrokeWidth(itemView.getResources().getDimensionPixelSize(R.dimen.card_stroke_width_highlighted));
                    }
                }
                // Stato 3: Non in scadenza a breve / Non scaduto
                else {
                    textViewExpiryDate.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.md_theme_onSurfaceVariant));
                    if (cardProductItem != null) {
                        cardProductItem.setStrokeColor(ContextCompat.getColor(itemView.getContext(), R.color.md_theme_outlineVariant));
                        cardProductItem.setStrokeWidth(itemView.getResources().getDimensionPixelSize(R.dimen.card_stroke_width_default));
                    }
                }
            } else {
                textViewExpiryDate.setText(String.format(itemView.getContext().getString(R.string.exp_date),itemView.getContext().getString(R.string.not_defined)));
                textViewExpiryDate.setTextColor(ContextCompat.getColor(itemView.getContext(), R.color.md_theme_onSurfaceVariant));
                if (cardProductItem != null) {
                    cardProductItem.setStrokeColor(ContextCompat.getColor(itemView.getContext(), R.color.md_theme_outlineVariant));
                    cardProductItem.setStrokeWidth(itemView.getResources().getDimensionPixelSize(R.dimen.card_stroke_width_default));
                }
            }
            itemView.setOnClickListener(v -> {
                if (listenerInternal != null && currentProduct != null) {
                    listenerInternal.onEditActionClicked(currentProduct);
                }
            });
        }
        @Override
        public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
            MenuItem edit = menu.add(Menu.NONE, Menu.NONE, 1, itemView.getContext().getString(R.string.edit));
            MenuItem delete = menu.add(Menu.NONE, Menu.NONE, 2, itemView.getContext().getString(R.string.delete));
            MenuItem usa = menu.add(Menu.NONE, Menu.NONE, 3, itemView.getContext().getString(R.string.use));
            MenuItem sposta = menu.add(Menu.NONE, Menu.NONE, 4, itemView.getContext().getString(R.string.move));
            edit.setOnMenuItemClickListener(item -> {
                listenerInternal.onEditActionClicked(currentProduct);
                return true;
            });

            delete.setOnMenuItemClickListener(item -> {
                listenerInternal.onDeleteActionClicked(currentProduct);
                return true;
            });

            usa.setOnMenuItemClickListener(item -> {
                listenerInternal.onProductItemClickedForQuantity(currentProduct);
                return true;
            });
            sposta.setOnMenuItemClickListener(item -> {
                listenerInternal.onProductMoveClicked(currentProduct);
                return true;
            });
        }
    }

    public static class ProductDiff extends DiffUtil.ItemCallback<ProductWithCategoryDefinitions> {
        @Override
        public boolean areItemsTheSame(@NonNull ProductWithCategoryDefinitions oldItem, @NonNull ProductWithCategoryDefinitions newItem) {
            return oldItem.product.getId() == newItem.product.getId();
        }

        @Override
        public boolean areContentsTheSame(@NonNull ProductWithCategoryDefinitions oldItem, @NonNull ProductWithCategoryDefinitions newItem) {
            Product oldP = oldItem.product;
            Product newP = newItem.product;
            if (oldP == null || newP == null) return false;

            return oldP.quantity == newP.quantity &&
                    oldP.remainingPercentage == newP.remainingPercentage &&
                    oldP.openedDate == newP.openedDate &&
                    oldP.shelfLifeAfterOpeningDays == newP.shelfLifeAfterOpeningDays &&
                    java.util.Objects.equals(oldP.getBarcode(), newP.getBarcode()) &&
                    java.util.Objects.equals(oldP.getProductName(), newP.getProductName()) &&
                    java.util.Objects.equals(oldP.getImageUrl(), newP.getImageUrl()) &&
                    java.util.Objects.equals(oldP.getExpiryDate(), newP.getExpiryDate()) &&
                    java.util.Objects.equals(oldP.getStorageLocation(), newP.getStorageLocation()) &&
                    java.util.Objects.equals(oldP.getNote(), newP.getNote());
        }
    }
}