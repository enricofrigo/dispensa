package eu.frigo.dispensa.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.shoppinglist.ShoppingTransferItem;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.util.DateConverter;

public class ShoppingTransferAdapter extends RecyclerView.Adapter<ShoppingTransferAdapter.ViewHolder> {

    public interface Listener {
        void onIncludeChanged(int position, boolean selected);
        void onQuantityChanged(int position, int newQuantity);
        void onPickLocation(int position, ShoppingTransferItem item);
        void onPickExpiry(int position, ShoppingTransferItem item);
        void onScanExpiry(int position, ShoppingTransferItem item);
    }

    private final Listener listener;
    private final boolean ocrAvailable;
    private List<ShoppingTransferItem> items = Collections.emptyList();
    private Map<String, String> locationNameByKey = new HashMap<>();

    public ShoppingTransferAdapter(@NonNull Listener listener, boolean ocrAvailable) {
        this.listener = listener;
        this.ocrAvailable = ocrAvailable;
    }

    public void setItems(@Nullable List<ShoppingTransferItem> newItems) {
        this.items = newItems != null ? newItems : Collections.emptyList();
        notifyDataSetChanged();
    }

    public void setLocations(@Nullable List<StorageLocation> locations) {
        Map<String, String> map = new HashMap<>();
        if (locations != null) {
            for (StorageLocation loc : locations) {
                if (loc != null && loc.getInternalKey() != null) {
                    map.put(loc.getInternalKey(), loc.getName());
                }
            }
        }
        this.locationNameByKey = map;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.list_item_shopping_transfer, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ShoppingTransferItem item = items.get(position);
        holder.nameText.setText(item.name);
        holder.quantityText.setText(String.valueOf(item.quantity));

        if (item.imageUrl != null && !item.imageUrl.trim().isEmpty()) {
            Glide.with(holder.itemView.getContext())
                    .load(item.imageUrl.trim())
                    .placeholder(R.drawable.ic_placeholder_image)
                    .error(R.drawable.ic_placeholder_image)
                    .into(holder.thumbnail);
        } else {
            Glide.with(holder.itemView.getContext()).clear(holder.thumbnail);
            holder.thumbnail.setImageResource(R.drawable.ic_placeholder_image);
        }

        String locationLabel = item.storageLocationKey != null
                ? locationNameByKey.getOrDefault(item.storageLocationKey, item.storageLocationKey)
                : "";
        holder.locationButton.setText(locationLabel != null && !locationLabel.isEmpty()
                ? locationLabel
                : holder.itemView.getContext().getString(R.string.shopping_transfer_location));

        if (item.expiryDate != null && item.expiryDate > 0L) {
            holder.expiryButton.setText(DateConverter.formatTimestampToDisplayDate(item.expiryDate));
        } else {
            holder.expiryButton.setText(R.string.no_expiry_date_value);
        }

        holder.includeCheckBox.setOnCheckedChangeListener(null);
        holder.includeCheckBox.setChecked(item.selected);
        holder.itemView.setAlpha(item.selected ? 1.0f : 0.5f);

        holder.includeCheckBox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                holder.itemView.setAlpha(isChecked ? 1.0f : 0.5f);
                listener.onIncludeChanged(pos, isChecked);
            }
        });

        holder.minusButton.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && item.quantity > 1) {
                listener.onQuantityChanged(pos, item.quantity - 1);
            }
        });

        holder.plusButton.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onQuantityChanged(pos, item.quantity + 1);
            }
        });

        holder.locationButton.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onPickLocation(pos, item);
            }
        });

        holder.expiryButton.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onPickExpiry(pos, item);
            }
        });

        holder.scanButton.setVisibility(ocrAvailable ? View.VISIBLE : View.GONE);
        holder.scanButton.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onScanExpiry(pos, item);
            }
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView thumbnail;
        final TextView nameText;
        final TextView quantityText;
        final ImageButton minusButton;
        final ImageButton plusButton;
        final CheckBox includeCheckBox;
        final MaterialButton locationButton;
        final MaterialButton expiryButton;
        final ImageButton scanButton;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            thumbnail = itemView.findViewById(R.id.imageViewTransferThumbnail);
            nameText = itemView.findViewById(R.id.textViewTransferName);
            quantityText = itemView.findViewById(R.id.textViewTransferQuantity);
            minusButton = itemView.findViewById(R.id.buttonTransferQtyMinus);
            plusButton = itemView.findViewById(R.id.buttonTransferQtyPlus);
            includeCheckBox = itemView.findViewById(R.id.checkBoxTransferInclude);
            locationButton = itemView.findViewById(R.id.buttonTransferLocation);
            expiryButton = itemView.findViewById(R.id.buttonTransferExpiry);
            scanButton = itemView.findViewById(R.id.buttonTransferScanExpiry);
        }
    }
}
