package eu.frigo.dispensa.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;
import java.util.function.Consumer;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.util.LocationFormatter;

/**
 * Material 3 BottomSheet for quick 1-tap disambiguation when {@code dispensa://pantry/consume?query=...}
 * matches multiple variants/brands or lots in the active pantry.
 */
public final class ConsumeDisambiguationBottomSheet {

    private ConsumeDisambiguationBottomSheet() {
    }

    public static void show(
            @NonNull Context context,
            @NonNull String query,
            @NonNull List<Product> candidates,
            @NonNull Consumer<Product> onProductSelected) {
        if (candidates.isEmpty()) {
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.bottom_sheet_consume_disambiguation, null);
        dialog.setContentView(view);

        TextView subtitleView = view.findViewById(R.id.textViewDisambiguationSubtitle);
        subtitleView.setText(context.getString(R.string.deeplink_disambiguation_subtitle, query));

        RecyclerView recyclerView = view.findViewById(R.id.recyclerViewDisambiguation);
        recyclerView.setLayoutManager(new LinearLayoutManager(context));
        recyclerView.setAdapter(new CandidateAdapter(context, candidates, selected -> {
            dialog.dismiss();
            onProductSelected.accept(selected);
        }));

        dialog.show();
    }

    private static final class CandidateAdapter extends RecyclerView.Adapter<CandidateAdapter.ViewHolder> {

        private final Context context;
        private final List<Product> items;
        private final Consumer<Product> onClick;

        CandidateAdapter(Context context, List<Product> items, Consumer<Product> onClick) {
            this.context = context;
            this.items = items;
            this.onClick = onClick;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View itemView = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_consume_disambiguation, parent, false);
            return new ViewHolder(itemView);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Product product = items.get(position);
            String name = product.getProductName();
            if (name == null || name.trim().isEmpty()) {
                name = product.getBarcode();
            }
            holder.nameView.setText(name);

            String locKey = product.getStorageLocation();
            String locDisplay = null;
            if (locKey != null) {
                locDisplay = LocationFormatter.getDisplayLocationName(context, locKey);
                if (locDisplay == null) {
                    locDisplay = locKey;
                }
            } else {
                locDisplay = "";
            }

            String expiryStr = product.getActualExpiryDateString();
            String meta = locDisplay
                    + " • " + context.getString(R.string.expiry_date_label, expiryStr)
                    + " • " + context.getString(R.string.quantity_label, product.getQuantity());
            if (product.getRemainingPercentage() < 100) {
                meta = meta + " (" + product.getRemainingPercentage() + "%)";
            }
            holder.metaView.setText(meta);

            holder.itemView.setOnClickListener(v -> onClick.accept(product));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class ViewHolder extends RecyclerView.ViewHolder {
            final TextView nameView;
            final TextView metaView;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                nameView = itemView.findViewById(R.id.textViewDisambiguationItemName);
                metaView = itemView.findViewById(R.id.textViewDisambiguationItemMeta);
            }
        }
    }
}
