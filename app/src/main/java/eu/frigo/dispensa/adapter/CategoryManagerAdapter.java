package eu.frigo.dispensa.adapter;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.category.CategoryDefinition;
import eu.frigo.dispensa.util.CategoryShelfLifeHelper;

public class CategoryManagerAdapter extends RecyclerView.Adapter<CategoryManagerAdapter.ViewHolder> {

    public static class CategoryRow {
        public final CategoryDefinition category;
        public final int productCount;

        public CategoryRow(CategoryDefinition category, int productCount) {
            this.category = category;
            this.productCount = productCount;
        }
    }

    public interface Listener {
        void onEditCategory(@NonNull CategoryDefinition category);
        void onDeleteCategory(@NonNull CategoryDefinition category, int productCount);
    }

    private final List<CategoryRow> items = new ArrayList<>();
    private final Listener listener;

    public CategoryManagerAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    public void setItems(@NonNull List<CategoryRow> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_category_manager, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        CategoryRow row = items.get(position);
        CategoryDefinition cat = row.category;
        Context ctx = holder.itemView.getContext();

        holder.nameView.setText(CategoryShelfLifeHelper.getLocalizedDisplayName(ctx, cat));
        String meta = cat.tagName + " · " + ctx.getString(R.string.category_usage_count, row.productCount);
        holder.tagView.setText(meta);

        String freezer = cat.freezerShelfLifeDays != null && cat.freezerShelfLifeDays > 0
                ? CategoryShelfLifeHelper.formatShelfLifeShort(ctx, cat.freezerShelfLifeDays) : "—";
        String fridge = cat.fridgeShelfLifeDays != null && cat.fridgeShelfLifeDays > 0
                ? CategoryShelfLifeHelper.formatShelfLifeShort(ctx, cat.fridgeShelfLifeDays) : "—";
        String pantry = cat.pantryShelfLifeDays != null && cat.pantryShelfLifeDays > 0
                ? CategoryShelfLifeHelper.formatShelfLifeShort(ctx, cat.pantryShelfLifeDays) : "—";
        holder.shelfLifeView.setText("❄ " + freezer + "  ·  \uD83E\uDDCA " + fridge + "  ·  \uD83C\uDFE0 " + pantry);

        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(parseColorSafe(cat.colorHex));
        holder.colorView.setBackground(dot);

        holder.itemView.setOnClickListener(v -> listener.onEditCategory(cat));
        holder.deleteButton.setVisibility(cat.isPredefined ? View.GONE : View.VISIBLE);
        holder.deleteButton.setOnClickListener(v -> listener.onDeleteCategory(cat, row.productCount));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private int parseColorSafe(String hex) {
        if (hex != null && !hex.trim().isEmpty()) {
            try {
                return Color.parseColor(hex.trim());
            } catch (IllegalArgumentException ignored) {
            }
        }
        return Color.parseColor(CategoryShelfLifeHelper.COLOR_PRESETS[0]);
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final View colorView;
        final TextView nameView;
        final TextView tagView;
        final TextView shelfLifeView;
        final ImageButton deleteButton;

        ViewHolder(@NonNull View itemView) {
            super(itemView);
            colorView = itemView.findViewById(R.id.view_category_color);
            nameView = itemView.findViewById(R.id.tv_category_name);
            tagView = itemView.findViewById(R.id.tv_category_tag);
            shelfLifeView = itemView.findViewById(R.id.tv_category_shelf_life);
            deleteButton = itemView.findViewById(R.id.btn_category_delete);
        }
    }
}
