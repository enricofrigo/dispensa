package eu.frigo.dispensa.ui;

import android.content.Context;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.product.Product;

public final class StockTargetDialogHelper {

    public interface OnTargetSavedListener {
        void onTargetSaved(int targetQuantity);
    }

    private StockTargetDialogHelper() {
    }

    public static void show(
            @NonNull Context context,
            @NonNull Product product,
            @Nullable Integer currentTarget,
            @NonNull OnTargetSavedListener listener) {
        String displayName = (product.getProductName() != null && !product.getProductName().trim().isEmpty())
                ? product.getProductName().trim()
                : (product.getBarcode() != null ? product.getBarcode() : "");

        TextInputLayout inputLayout = new TextInputLayout(context);
        inputLayout.setHint(context.getString(R.string.stock_target_dialog_hint));

        TextInputEditText editText = new TextInputEditText(context);
        editText.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (currentTarget != null && currentTarget > 0) {
            editText.setText(String.valueOf(currentTarget));
            if (editText.getText() != null) {
                editText.setSelection(editText.getText().length());
            }
        }
        inputLayout.addView(editText);

        FrameLayout container = new FrameLayout(context);
        int paddingPx = Math.round(24 * context.getResources().getDisplayMetrics().density);
        container.setPadding(paddingPx, paddingPx / 2, paddingPx, 0);
        container.addView(inputLayout, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(displayName.isEmpty()
                        ? context.getString(R.string.stock_target_label)
                        : context.getString(R.string.stock_target_label) + " • " + displayName)
                .setMessage(R.string.stock_target_dialog_message)
                .setView(container)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String raw = editText.getText() != null ? editText.getText().toString().trim() : "";
                    int value = 0;
                    if (!raw.isEmpty()) {
                        try {
                            value = Math.max(0, Integer.parseInt(raw));
                        } catch (NumberFormatException ignored) {
                            value = 0;
                        }
                    }
                    listener.onTargetSaved(value);
                })
                .setNegativeButton(R.string.cancel, null);

        if (currentTarget != null && currentTarget > 0) {
            builder.setNeutralButton(R.string.stock_target_clear, (dialog, which) -> listener.onTargetSaved(0));
        }

        builder.show();
    }
}
