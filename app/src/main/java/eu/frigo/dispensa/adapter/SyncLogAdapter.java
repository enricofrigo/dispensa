package eu.frigo.dispensa.adapter;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.sync.core.model.PantryEvent;
import eu.frigo.dispensa.sync.core.model.PantryLogEntry;

public class SyncLogAdapter extends RecyclerView.Adapter<SyncLogAdapter.ViewHolder> {

    private final List<PantryLogEntry> items = new ArrayList<>();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());

    public void submitList(List<PantryLogEntry> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_sync_log, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        PantryLogEntry entry = items.get(position);
        Context context = holder.itemView.getContext();

        String title = (entry.entityName != null && !entry.entityName.trim().isEmpty())
                ? entry.entityName
                : resolveActionLabel(context, entry.action);
        holder.tvTitle.setText(title);

        StringBuilder actionText = new StringBuilder(resolveActionLabel(context, entry.action));
        if (entry.meta != null && !entry.meta.isEmpty()) {
            Integer qty = parseIntMeta(entry.meta, "qty");
            if (qty != null) {
                actionText.append(" • ").append(context.getString(R.string.sync_log_meta_qty, qty));
            }
            Integer remaining = parseIntMeta(entry.meta, "remaining_pct");
            if (remaining != null && remaining < 100) {
                actionText.append(" • ").append(remaining).append("%");
            }
        }
        holder.tvAction.setText(actionText.toString());

        String deviceName = (entry.deviceName != null && !entry.deviceName.trim().isEmpty())
                ? entry.deviceName
                : context.getString(R.string.sync_log_unknown_device);
        String timeStr = entry.timestamp > 0 ? dateFormat.format(new Date(entry.timestamp)) : "";
        holder.tvMeta.setText(timeStr.isEmpty() ? deviceName : deviceName + " • " + timeStr);

        holder.tvPendingBadge.setVisibility(entry.pending ? View.VISIBLE : View.GONE);

        boolean isDelete = entry.action != null && entry.action.startsWith("DELETE_");
        if (isDelete) {
            holder.ivIcon.setImageResource(R.drawable.ic_delete_24);
            holder.ivIcon.setColorFilter(MaterialColors.getColor(holder.ivIcon, androidx.appcompat.R.attr.colorError));
        } else if (entry.pending) {
            holder.ivIcon.setImageResource(R.drawable.ic_hourglass_24);
            holder.ivIcon.setColorFilter(MaterialColors.getColor(holder.ivIcon, com.google.android.material.R.attr.colorTertiary));
        } else {
            holder.ivIcon.setImageResource(R.drawable.ic_history_24);
            holder.ivIcon.setColorFilter(MaterialColors.getColor(holder.ivIcon, androidx.appcompat.R.attr.colorPrimary));
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private String resolveActionLabel(Context context, String action) {
        if (action == null) {
            return context.getString(R.string.sync_log_action_generic);
        }
        switch (action) {
            case PantryEvent.ACTION_UPSERT_PRODUCT:
                return context.getString(R.string.sync_log_action_upsert_product);
            case PantryEvent.ACTION_DELETE_PRODUCT:
                return context.getString(R.string.sync_log_action_delete_product);
            case PantryEvent.ACTION_UPSERT_SHOPPING_ITEM:
                return context.getString(R.string.sync_log_action_upsert_shopping);
            case PantryEvent.ACTION_DELETE_SHOPPING_ITEM:
                return context.getString(R.string.sync_log_action_delete_shopping);
            case PantryEvent.ACTION_UPSERT_LOCATION:
                return context.getString(R.string.sync_log_action_upsert_location);
            case PantryEvent.ACTION_DELETE_LOCATION:
                return context.getString(R.string.sync_log_action_delete_location);
            case PantryEvent.ACTION_UPSERT_STOCK_TARGET:
                return context.getString(R.string.sync_log_action_upsert_stock);
            case PantryEvent.ACTION_DELETE_STOCK_TARGET:
                return context.getString(R.string.sync_log_action_delete_stock);
            default:
                return action;
        }
    }

    private Integer parseIntMeta(Map<String, Object> meta, String key) {
        Object val = meta.get(key);
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        if (val instanceof String) {
            try {
                return (int) Double.parseDouble(((String) val).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView ivIcon;
        final TextView tvTitle;
        final TextView tvAction;
        final TextView tvMeta;
        final TextView tvPendingBadge;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            ivIcon = itemView.findViewById(R.id.iv_log_icon);
            tvTitle = itemView.findViewById(R.id.tv_log_title);
            tvAction = itemView.findViewById(R.id.tv_log_action);
            tvMeta = itemView.findViewById(R.id.tv_log_meta);
            tvPendingBadge = itemView.findViewById(R.id.tv_log_pending_badge);
        }
    }
}
