package eu.frigo.dispensa.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.util.Objects;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.stocktarget.ProductStockTarget;

public class StockTargetAdapter extends ListAdapter<ProductStockTarget, StockTargetAdapter.ViewHolder> {

    public interface OnStockTargetInteractionListener {
        void onEditRequested(ProductStockTarget target);
        void onDeleteRequested(ProductStockTarget target);
    }

    private final OnStockTargetInteractionListener listener;

    public StockTargetAdapter(@NonNull OnStockTargetInteractionListener listener) {
        super(DIFF_CALLBACK);
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_stock_target, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ProductStockTarget target = getItem(position);
        holder.nameText.setText(target.displayName);
        holder.valueText.setText(holder.itemView.getContext().getString(
                R.string.stock_target_current_badge, target.targetQuantity));
        holder.itemView.setOnClickListener(v -> listener.onEditRequested(target));
        holder.editButton.setOnClickListener(v -> listener.onEditRequested(target));
        holder.deleteButton.setOnClickListener(v -> listener.onDeleteRequested(target));
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final TextView nameText;
        final TextView valueText;
        final ImageButton editButton;
        final ImageButton deleteButton;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            nameText = itemView.findViewById(R.id.textViewStockTargetName);
            valueText = itemView.findViewById(R.id.textViewStockTargetValue);
            editButton = itemView.findViewById(R.id.buttonEditStockTarget);
            deleteButton = itemView.findViewById(R.id.buttonDeleteStockTarget);
        }
    }

    private static final DiffUtil.ItemCallback<ProductStockTarget> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<ProductStockTarget>() {
                @Override
                public boolean areItemsTheSame(@NonNull ProductStockTarget oldItem, @NonNull ProductStockTarget newItem) {
                    return oldItem.id == newItem.id && Objects.equals(oldItem.productKey, newItem.productKey);
                }

                @Override
                public boolean areContentsTheSame(@NonNull ProductStockTarget oldItem, @NonNull ProductStockTarget newItem) {
                    return oldItem.targetQuantity == newItem.targetQuantity
                            && Objects.equals(oldItem.displayName, newItem.displayName)
                            && oldItem.lastModified == newItem.lastModified;
                }
            };
}
