package eu.frigo.dispensa.adapter;

import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItem;
import eu.frigo.dispensa.data.shoppinglist.ShoppingItemThumbnailResolver;

public class ShoppingListAdapter extends ListAdapter<ShoppingItem, ShoppingListAdapter.ShoppingViewHolder> {

    private static final String PAYLOAD_THUMBNAIL = "payload_thumbnail";

    private final OnShoppingItemInteractionListener listener;
    private Map<String, String> thumbnails = Collections.emptyMap();

    public interface OnShoppingItemInteractionListener {
        void onItemCheckedChanged(ShoppingItem item);
        void onItemEditRequested(ShoppingItem item);
    }

    public ShoppingListAdapter(@NonNull DiffUtil.ItemCallback<ShoppingItem> diffCallback,
                               OnShoppingItemInteractionListener listener) {
        super(diffCallback);
        this.listener = listener;
    }

    public void setThumbnails(@Nullable Map<String, String> newThumbnails) {
        Map<String, String> safe = newThumbnails != null ? newThumbnails : Collections.emptyMap();
        if (Objects.equals(this.thumbnails, safe)) {
            return;
        }
        this.thumbnails = safe;
        int count = getItemCount();
        if (count > 0) {
            notifyItemRangeChanged(0, count, PAYLOAD_THUMBNAIL);
        }
    }

    @NonNull
    @Override
    public ShoppingViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.list_item_shopping, parent, false);
        return new ShoppingViewHolder(itemView);
    }

    @Override
    public void onBindViewHolder(@NonNull ShoppingViewHolder holder, int position) {
        ShoppingItem item = getItem(position);
        holder.bind(item, thumbnails.get(ShoppingItemThumbnailResolver.itemKey(item)), listener);
    }

    @Override
    public void onBindViewHolder(@NonNull ShoppingViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(PAYLOAD_THUMBNAIL)) {
            ShoppingItem item = getItem(position);
            holder.bindThumbnail(thumbnails.get(ShoppingItemThumbnailResolver.itemKey(item)));
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    static class ShoppingViewHolder extends RecyclerView.ViewHolder {

        private final ImageView imageViewThumbnail;
        private final TextView textViewName;
        private final TextView textViewQuantity;
        private final CheckBox checkBox;
        private final View buttonEdit;

        ShoppingViewHolder(View itemView) {
            super(itemView);
            imageViewThumbnail = itemView.findViewById(R.id.imageViewShoppingItemThumbnail);
            textViewName = itemView.findViewById(R.id.textViewShoppingItemName);
            textViewQuantity = itemView.findViewById(R.id.textViewShoppingItemQuantity);
            checkBox = itemView.findViewById(R.id.checkBoxShoppingItem);
            buttonEdit = itemView.findViewById(R.id.buttonEditShoppingItem);
        }

        void bind(ShoppingItem item, @Nullable String thumbnailUrl, OnShoppingItemInteractionListener listener) {
            bindThumbnail(thumbnailUrl);
            textViewName.setText(item.getName());
            textViewQuantity.setText(itemView.getContext().getString(R.string.shopping_list_quantity, item.getQuantity()));

            // Imposta lo stato della checkbox senza trigger del listener
            checkBox.setOnCheckedChangeListener(null);
            checkBox.setChecked(item.isChecked());

            // Stile visivo iniziale
            updateVisualState(item.isChecked());

            // Listener per la checkbox
            checkBox.setOnCheckedChangeListener((buttonView, isChecked) -> {
                updateVisualState(isChecked);
                if (listener != null) {
                    listener.onItemCheckedChanged(item);
                }
            });

            // Tap sulla riga intera cambia lo stato
            itemView.setOnClickListener(v -> {
                checkBox.setChecked(!checkBox.isChecked());
            });

            if (buttonEdit != null) {
                buttonEdit.setOnClickListener(v -> {
                    if (listener != null) {
                        listener.onItemEditRequested(item);
                    }
                });
            }
        }

        void bindThumbnail(@Nullable String thumbnailUrl) {
            if (imageViewThumbnail == null) {
                return;
            }
            if (thumbnailUrl != null && !thumbnailUrl.trim().isEmpty()) {
                Glide.with(itemView.getContext())
                        .load(thumbnailUrl.trim())
                        .placeholder(R.drawable.ic_placeholder_image)
                        .error(R.drawable.ic_placeholder_image)
                        .into(imageViewThumbnail);
            } else {
                Glide.with(itemView.getContext()).clear(imageViewThumbnail);
                imageViewThumbnail.setImageResource(R.drawable.ic_placeholder_image);
            }
        }

        private void updateVisualState(boolean isChecked) {
            if (isChecked) {
                textViewName.setPaintFlags(textViewName.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                textViewQuantity.setPaintFlags(textViewQuantity.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                itemView.setAlpha(0.5f);
            } else {
                textViewName.setPaintFlags(textViewName.getPaintFlags() & (~Paint.STRIKE_THRU_TEXT_FLAG));
                textViewQuantity.setPaintFlags(textViewQuantity.getPaintFlags() & (~Paint.STRIKE_THRU_TEXT_FLAG));
                itemView.setAlpha(1.0f);
            }
        }
    }

    public static class ShoppingItemDiff extends DiffUtil.ItemCallback<ShoppingItem> {
        @Override
        public boolean areItemsTheSame(@NonNull ShoppingItem oldItem, @NonNull ShoppingItem newItem) {
            return oldItem.getId() == newItem.getId();
        }

        @Override
        public boolean areContentsTheSame(@NonNull ShoppingItem oldItem, @NonNull ShoppingItem newItem) {
            return oldItem.getName().equals(newItem.getName()) &&
                    oldItem.getQuantity() == newItem.getQuantity() &&
                    oldItem.isChecked() == newItem.isChecked();
        }
    }
}
