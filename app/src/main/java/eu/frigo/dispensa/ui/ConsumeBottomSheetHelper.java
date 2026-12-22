package eu.frigo.dispensa.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.divider.MaterialDivider;
import com.google.android.material.slider.Slider;

import java.util.Collections;
import java.util.List;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.adapter.ConsumeLotAdapter;
import eu.frigo.dispensa.data.category.ProductWithCategoryDefinitions;
import eu.frigo.dispensa.data.product.Product;
import eu.frigo.dispensa.util.LocationFormatter;

public class ConsumeBottomSheetHelper {

    public interface OnConsumeActionListener {
        void onConsumeWholeUnit(Product product);
        void onUpdatePercentage(Product product, int newPercentage);
        void onSplitAndConsume(Product originalProduct, int newPercentage);
        default void onEditStockTarget(Product product) {}
    }

    public static void show(Context context, ProductWithCategoryDefinitions productWithDefs, OnConsumeActionListener listener) {
        if (context == null || productWithDefs == null || productWithDefs.product == null) return;
        ConsumeLotCandidate single = new ConsumeLotCandidate(productWithDefs.product, null, true, false);
        showCandidates(context, Collections.singletonList(single), listener);
    }

    @Nullable
    public static BottomSheetDialog showCandidates(
            @Nullable Context context,
            @Nullable List<ConsumeLotCandidate> candidates,
            @Nullable OnConsumeActionListener listener) {
        if (context == null || candidates == null || candidates.isEmpty()) return null;

        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.bottom_sheet_consume_product, null);
        dialog.setContentView(view);

        TextView textViewName = view.findViewById(R.id.textViewConsumeProductName);
        TextView textViewSubtitle = view.findViewById(R.id.textViewConsumeProductSubtitle);
        View layoutLotSelectorSection = view.findViewById(R.id.layoutLotSelectorSection);
        TextView textViewLotSelectorHeader = view.findViewById(R.id.textViewLotSelectorHeader);
        RecyclerView recyclerViewConsumeLots = view.findViewById(R.id.recyclerViewConsumeLots);
        MaterialButton buttonConsumeWhole = view.findViewById(R.id.buttonConsumeWholeUnit);
        MaterialDivider dividerWhole = view.findViewById(R.id.dividerWholeUnit);
        TextView textViewPercentageDisplay = view.findViewById(R.id.textViewPercentageDisplay);
        Slider slider = view.findViewById(R.id.sliderRemainingPercentage);
        ChipGroup chipGroup = view.findViewById(R.id.chipGroupPercentages);
        Chip chip100 = view.findViewById(R.id.chipPercent100);
        Chip chip75 = view.findViewById(R.id.chipPercent75);
        Chip chip50 = view.findViewById(R.id.chipPercent50);
        Chip chip25 = view.findViewById(R.id.chipPercent25);
        Chip chip0 = view.findViewById(R.id.chipPercent0);
        TextView textViewSplitInfo = view.findViewById(R.id.textViewSplitInfo);
        MaterialButton buttonConfirm = view.findViewById(R.id.buttonConfirmConsume);
        MaterialButton buttonSetStockTarget = view.findViewById(R.id.buttonSetStockTarget);

        final ConsumeLotCandidate[] activeCandidate = { candidates.get(0) };
        final int[] currentPercentage = { snapToStep5(activeCandidate[0].product.getRemainingPercentage()) };

        Runnable updateDisplay = () -> {
            Product activeProduct = activeCandidate[0].product;
            int qty = activeProduct.getQuantity();
            int p = currentPercentage[0];
            textViewPercentageDisplay.setText(p + "%");
            int color;
            if (p > 50) {
                color = ContextCompat.getColor(context, R.color.md_theme_primary);
            } else if (p > 25) {
                color = ContextCompat.getColor(context, R.color.product_expiring_soon_stroke);
            } else {
                color = ContextCompat.getColor(context, R.color.product_expired_stroke);
            }
            textViewPercentageDisplay.setTextColor(color);

            // Avviso scorporo
            if (qty > 1 && p < 100 && p > 0) {
                textViewSplitInfo.setVisibility(View.VISIBLE);
                textViewSplitInfo.setText(context.getString(R.string.consume_split_info, p, qty - 1));
            } else {
                textViewSplitInfo.setVisibility(View.GONE);
            }
        };

        java.util.function.IntConsumer syncChips = value -> {
            if (value == 100) chipGroup.check(R.id.chipPercent100);
            else if (value == 75) chipGroup.check(R.id.chipPercent75);
            else if (value == 50) chipGroup.check(R.id.chipPercent50);
            else if (value == 25) chipGroup.check(R.id.chipPercent25);
            else if (value == 0) chipGroup.check(R.id.chipPercent0);
            else chipGroup.clearCheck();
        };

        java.util.function.Consumer<ConsumeLotCandidate> bindSelectedCandidate = candidate -> {
            activeCandidate[0] = candidate;
            Product product = candidate.product;

            // Nome
            String name = product.getProductName();
            if (name == null || name.trim().isEmpty()) {
                name = product.getBarcode();
            }
            textViewName.setText(name);

            // Sottotitolo sotto il nome prodotto (sempre visibile: nel caso multiplo mostra Dispensa • Posizione completa del lotto selezionato)
            if (candidates.size() == 1) {
                textViewSubtitle.setVisibility(View.VISIBLE);
                textViewSubtitle.setText(buildSingleSubtitle(context, candidate));
            } else {
                String locationLine = buildDispensaLocationLine(context, candidate);
                if (!locationLine.isEmpty()) {
                    textViewSubtitle.setVisibility(View.VISIBLE);
                    textViewSubtitle.setText(locationLine);
                } else {
                    textViewSubtitle.setVisibility(View.GONE);
                }
            }

            // Sezione consuma unità intera
            int qty = product.getQuantity();
            if (qty > 1) {
                buttonConsumeWhole.setVisibility(View.VISIBLE);
                dividerWhole.setVisibility(View.VISIBLE);
                buttonConsumeWhole.setText(context.getString(R.string.consume_whole_unit, qty - 1));
            } else {
                buttonConsumeWhole.setVisibility(View.GONE);
                dividerWhole.setVisibility(View.GONE);
            }

            int initialPercentage = snapToStep5(product.getRemainingPercentage());
            currentPercentage[0] = initialPercentage;
            slider.setValue((float) initialPercentage);
            syncChips.accept(initialPercentage);
            updateDisplay.run();
        };

        // Slider listener
        slider.addOnChangeListener((s, value, fromUser) -> {
            int rounded = Math.round(value);
            currentPercentage[0] = rounded;
            updateDisplay.run();
            syncChips.accept(rounded);
        });

        // Chips listener
        chip100.setOnClickListener(v -> slider.setValue(100f));
        chip75.setOnClickListener(v -> slider.setValue(75f));
        chip50.setOnClickListener(v -> slider.setValue(50f));
        chip25.setOnClickListener(v -> slider.setValue(25f));
        chip0.setOnClickListener(v -> slider.setValue(0f));

        // Pulsante consuma 1 unità intera
        buttonConsumeWhole.setOnClickListener(v -> {
            dialog.dismiss();
            if (listener != null) {
                listener.onConsumeWholeUnit(activeCandidate[0].product);
            }
        });

        // Pulsante conferma
        buttonConfirm.setOnClickListener(v -> {
            dialog.dismiss();
            int selectedP = currentPercentage[0];
            if (listener == null) return;

            Product product = activeCandidate[0].product;
            int qty = product.getQuantity();
            if (selectedP == 0) {
                listener.onConsumeWholeUnit(product);
            } else if (qty > 1 && selectedP < 100) {
                listener.onSplitAndConsume(product, selectedP);
            } else {
                listener.onUpdatePercentage(product, selectedP);
            }
        });

        if (buttonSetStockTarget != null) {
            buttonSetStockTarget.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onEditStockTarget(activeCandidate[0].product);
                }
            });
        }

        // Carosello lotti (solo quando ci sono 2+ occorrenze)
        if (candidates.size() > 1) {
            layoutLotSelectorSection.setVisibility(View.VISIBLE);
            textViewLotSelectorHeader.setText(context.getString(R.string.consume_lot_selector_header, candidates.size()));
            recyclerViewConsumeLots.setLayoutManager(
                    new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false));
            ConsumeLotAdapter lotAdapter = new ConsumeLotAdapter(candidates, (selected, pos) -> {
                bindSelectedCandidate.accept(selected);
            });
            recyclerViewConsumeLots.setAdapter(lotAdapter);
        } else {
            layoutLotSelectorSection.setVisibility(View.GONE);
        }

        // Bind iniziale sul primo candidato (già ordinato per priorità)
        bindSelectedCandidate.accept(candidates.get(0));

        dialog.show();
        return dialog;
    }

    @NonNull
    private static String buildDispensaLocationLine(@NonNull Context context, @NonNull ConsumeLotCandidate candidate) {
        Product product = candidate.product;
        String dispensaName = candidate.dispensaName != null ? candidate.dispensaName.trim() : "";
        String displayLocation = resolveDisplayLocation(context, candidate);
        if (!dispensaName.isEmpty() && !displayLocation.isEmpty()) {
            return dispensaName + " • " + displayLocation;
        } else if (!dispensaName.isEmpty()) {
            return dispensaName;
        }
        return displayLocation;
    }

    @NonNull
    private static String buildSingleSubtitle(@NonNull Context context, @NonNull ConsumeLotCandidate candidate) {
        Product product = candidate.product;
        StringBuilder sb = new StringBuilder();
        String locationLine = buildDispensaLocationLine(context, candidate);
        if (!locationLine.isEmpty()) {
            sb.append(locationLine).append(" • ");
        }
        sb.append(context.getString(R.string.expiry_date_label, product.getExpiryDateString()))
                .append(" • ")
                .append(context.getString(R.string.quantity_label, product.getQuantity()));
        return sb.toString();
    }

    @NonNull
    private static String resolveDisplayLocation(@NonNull Context context, @NonNull ConsumeLotCandidate candidate) {
        String rawLocation = candidate.product.getStorageLocation();
        if (rawLocation != null && !rawLocation.trim().isEmpty()) {
            String localized = LocationFormatter.getDisplayLocationName(context, rawLocation);
            if (localized != null) {
                return localized;
            }
            if (candidate.locationDisplayName != null && !candidate.locationDisplayName.trim().isEmpty()) {
                return candidate.locationDisplayName.trim();
            }
            return rawLocation;
        }
        if (candidate.locationDisplayName != null && !candidate.locationDisplayName.trim().isEmpty()) {
            return candidate.locationDisplayName.trim();
        }
        return "";
    }

    private static int snapToStep5(int percentage) {
        int clamped = Math.max(0, Math.min(100, percentage));
        return Math.round(clamped / 5f) * 5;
    }
}
