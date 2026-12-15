package eu.frigo.dispensa.adapter;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.List;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.ui.ConsumeLotCandidate;
import eu.frigo.dispensa.util.LocationFormatter;

/**
 * Horizontal selector adapter displaying product lots in the unified consume BottomSheet.
 */
public class ConsumeLotAdapter extends RecyclerView.Adapter<ConsumeLotAdapter.LotViewHolder> {

    public interface OnLotSelectedListener {
        void onLotSelected(@NonNull ConsumeLotCandidate candidate, int position);
    }

    private final List<ConsumeLotCandidate> candidates;
    private final OnLotSelectedListener listener;
    private int selectedPosition = 0;

    public ConsumeLotAdapter(
            @NonNull List<ConsumeLotCandidate> candidates,
            @NonNull OnLotSelectedListener listener) {
        this.candidates = candidates;
        this.listener = listener;
    }

    public int getSelectedPosition() {
        return selectedPosition;
    }

    @NonNull
    @Override
    public LotViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_consume_lot_card, parent, false);
        return new LotViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull LotViewHolder holder, int position) {
        ConsumeLotCandidate candidate = candidates.get(position);
        boolean isSelected = position == selectedPosition;
        holder.bind(candidate, isSelected);
        holder.itemView.setOnClickListener(v -> {
            int adapterPos = holder.getAdapterPosition();
            if (adapterPos == RecyclerView.NO_POSITION || adapterPos == selectedPosition) {
                return;
            }
            int previous = selectedPosition;
            selectedPosition = adapterPos;
            notifyItemChanged(previous);
            notifyItemChanged(selectedPosition);
            listener.onLotSelected(candidates.get(adapterPos), adapterPos);
        });
    }

    @Override
    public int getItemCount() {
        return candidates.size();
    }

    static class LotViewHolder extends RecyclerView.ViewHolder {
        private final MaterialCardView card;
        private final TextView textViewPantryLocation;
        private final ImageView imageViewSelectedCheck;
        private final TextView textViewStatusBadge;
        private final TextView textViewExpiry;
        private final TextView textViewQuantity;
        private final LinearProgressIndicator progressRemaining;

        LotViewHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.cardConsumeLot);
            textViewPantryLocation = itemView.findViewById(R.id.textViewLotPantryLocation);
            imageViewSelectedCheck = itemView.findViewById(R.id.imageViewLotSelectedCheck);
            textViewStatusBadge = itemView.findViewById(R.id.textViewLotStatusBadge);
            textViewExpiry = itemView.findViewById(R.id.textViewLotExpiry);
            textViewQuantity = itemView.findViewById(R.id.textViewLotQuantity);
            progressRemaining = itemView.findViewById(R.id.progressLotRemaining);
        }

        void bind(@NonNull ConsumeLotCandidate candidate, boolean isSelected) {
            Context context = itemView.getContext();
            Product product = candidate.product;

            // Dispensa • Posizione localizzata
            String locationDisplay = formatLocation(context, product.getStorageLocation(), candidate.locationDisplayName);
            String dispensaName = candidate.dispensaName;
            String headerText;
            if (dispensaName != null && !dispensaName.trim().isEmpty() && !locationDisplay.isEmpty()) {
                headerText = dispensaName + " • " + locationDisplay;
            } else if (dispensaName != null && !dispensaName.trim().isEmpty()) {
                headerText = dispensaName;
            } else {
                headerText = locationDisplay;
            }
            textViewPantryLocation.setText(headerText);

            // Stato selezione card
            float density = context.getResources().getDisplayMetrics().density;
            if (isSelected) {
                card.setStrokeColor(ContextCompat.getColor(context, R.color.md_theme_primary));
                card.setStrokeWidth(Math.round(2f * density));
                card.setCardBackgroundColor(ContextCompat.getColor(context, R.color.md_theme_surface));
                imageViewSelectedCheck.setVisibility(View.VISIBLE);
            } else {
                card.setStrokeColor(ContextCompat.getColor(context, R.color.md_theme_outlineVariant));
                card.setStrokeWidth(Math.round(1f * density));
                card.setCardBackgroundColor(ContextCompat.getColor(context, R.color.md_theme_surface));
                imageViewSelectedCheck.setVisibility(View.GONE);
            }

            // Badge Aperto / Chiuso + percentuale
            int pct = Math.max(0, Math.min(100, product.getRemainingPercentage()));
            if (candidate.isOpened()) {
                textViewStatusBadge.setText(context.getString(R.string.consume_lot_status_opened, pct));
                int bgColor = ContextCompat.getColor(context,
                        pct <= 25 ? R.color.product_expired_background : R.color.product_expiring_soon_background);
                int textColor = ContextCompat.getColor(context,
                        pct <= 25 ? R.color.product_expired_text : R.color.product_expiring_soon_text);
                ViewCompat.setBackgroundTintList(textViewStatusBadge, ColorStateList.valueOf(bgColor));
                textViewStatusBadge.setTextColor(textColor);
            } else {
                textViewStatusBadge.setText(context.getString(R.string.consume_lot_status_closed));
                ViewCompat.setBackgroundTintList(textViewStatusBadge,
                        ColorStateList.valueOf(ContextCompat.getColor(context, R.color.md_theme_primaryContainer)));
                textViewStatusBadge.setTextColor(ContextCompat.getColor(context, R.color.md_theme_onPrimaryContainer));
            }

            // Scadenza
            textViewExpiry.setText(context.getString(R.string.consume_lot_expiry_short, product.getExpiryDateString()));

            // Quantità + barra percentuale
            textViewQuantity.setText(context.getString(R.string.consume_lot_quantity_short, product.getQuantity()));
            progressRemaining.setProgress(pct);
            int indicatorColor;
            if (pct > 50) {
                indicatorColor = ContextCompat.getColor(context, R.color.md_theme_primary);
            } else if (pct > 25) {
                indicatorColor = ContextCompat.getColor(context, R.color.product_expiring_soon_stroke);
            } else {
                indicatorColor = ContextCompat.getColor(context, R.color.product_expired_stroke);
            }
            progressRemaining.setIndicatorColor(indicatorColor);
            progressRemaining.setTrackColor(ContextCompat.getColor(context, R.color.md_theme_surfaceVariant));
        }

        private static String formatLocation(Context context, String rawLocation, String resolvedCustomName) {
            if (rawLocation == null || rawLocation.trim().isEmpty()) {
                return resolvedCustomName != null ? resolvedCustomName.trim() : "";
            }
            String localized = LocationFormatter.getDisplayLocationName(context, rawLocation);
            if (localized != null) {
                return localized;
            }
            if (resolvedCustomName != null && !resolvedCustomName.trim().isEmpty()) {
                return resolvedCustomName.trim();
            }
            return rawLocation;
        }
    }
}
