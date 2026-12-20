package eu.frigo.dispensa.ui;

import android.app.DatePickerDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.storage.PredefinedData;
import eu.frigo.dispensa.data.storage.StorageLocation;
import eu.frigo.dispensa.deeplink.VoiceProductParser;
import eu.frigo.dispensa.util.LocaleHelper;
import eu.frigo.dispensa.util.LocationFormatter;

/**
 * Compact Material 3 BottomSheet showing the voice-parsed product fields
 * (name, quantity, expiry date, storage location) for 1-tap confirmation or quick edit.
 */
public final class VoiceAddBottomSheet {

    public interface Callback {
        void onConfirm(
                @NonNull String productName,
                int quantity,
                @Nullable Long expiryEpochMs,
                @NonNull String locationInternalKey);

        void onRetryVoice();
    }

    private VoiceAddBottomSheet() {
    }

    public static void show(
            @NonNull Context context,
            @NonNull VoiceProductParser.ParsedVoiceProduct parsed,
            @Nullable List<StorageLocation> availableLocations,
            @Nullable String fallbackLocationInternalKey,
            @NonNull Callback callback) {
        BottomSheetDialog dialog = new BottomSheetDialog(context);
        View view = LayoutInflater.from(context).inflate(R.layout.bottom_sheet_voice_add, null);
        dialog.setContentView(view);

        TextView transcriptView = view.findViewById(R.id.textViewVoiceTranscript);
        TextInputLayout nameInputLayout = view.findViewById(R.id.textInputVoiceProductName);
        TextInputEditText nameEditText = view.findViewById(R.id.editTextVoiceProductName);
        TextInputEditText qtyEditText = view.findViewById(R.id.editTextVoiceQuantity);
        TextInputLayout expiryInputLayout = view.findViewById(R.id.textInputVoiceExpiry);
        TextInputEditText expiryEditText = view.findViewById(R.id.editTextVoiceExpiry);
        ChipGroup locationChipGroup = view.findViewById(R.id.chipGroupVoiceLocations);
        MaterialButton retryButton = view.findViewById(R.id.buttonVoiceRetry);
        MaterialButton saveButton = view.findViewById(R.id.buttonVoiceSave);

        if (!parsed.rawTranscript.isEmpty()) {
            transcriptView.setText(context.getString(R.string.voice_add_transcript_preview, parsed.rawTranscript));
            transcriptView.setVisibility(View.VISIBLE);
        } else {
            transcriptView.setVisibility(View.GONE);
        }

        nameEditText.setText(parsed.productName);
        qtyEditText.setText(String.valueOf(parsed.quantity));

        final LocalDate[] selectedDate = { parsed.expiryDate };
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .withLocale(LocaleHelper.getAppLocale(context));

        Runnable refreshExpiryText = () -> {
            if (selectedDate[0] != null) {
                expiryEditText.setText(selectedDate[0].format(dateFormatter));
            } else {
                expiryEditText.setText("");
            }
        };
        refreshExpiryText.run();

        View.OnClickListener openDatePicker = v -> {
            LocalDate initial = selectedDate[0] != null ? selectedDate[0] : LocalDate.now();
            DatePickerDialog picker = new DatePickerDialog(
                    context,
                    (dp, year, month, dayOfMonth) -> {
                        selectedDate[0] = LocalDate.of(year, month + 1, dayOfMonth);
                        refreshExpiryText.run();
                    },
                    initial.getYear(),
                    initial.getMonthValue() - 1,
                    initial.getDayOfMonth()
            );
            picker.setButton(DatePickerDialog.BUTTON_NEUTRAL, context.getString(R.string.voice_add_clear_date),
                    (d, which) -> {
                        selectedDate[0] = null;
                        refreshExpiryText.run();
                    });
            picker.show();
        };
        expiryEditText.setOnClickListener(openDatePicker);
        expiryInputLayout.setEndIconOnClickListener(openDatePicker);

        String targetLocationKey = parsed.locationInternalKey != null
                ? parsed.locationInternalKey
                : fallbackLocationInternalKey;
        final String[] selectedLocationKey = { targetLocationKey != null ? targetLocationKey : PredefinedData.LOCATION_PANTRY };

        if (availableLocations != null && !availableLocations.isEmpty()) {
            boolean anyChecked = false;
            Chip firstChip = null;
            for (StorageLocation loc : availableLocations) {
                if (loc == null || loc.getInternalKey() == null) continue;
                Chip chip = new Chip(context);
                chip.setId(View.generateViewId());
                chip.setCheckable(true);
                chip.setClickable(true);
                String label = loc.isPredefined()
                        ? LocationFormatter.getLocalizedName(context, loc)
                        : loc.getName();
                if (label == null || label.trim().isEmpty()) {
                    label = loc.getInternalKey();
                }
                chip.setText(label);
                chip.setTag(loc.getInternalKey());
                locationChipGroup.addView(chip);
                if (firstChip == null) {
                    firstChip = chip;
                }
                if (loc.getInternalKey().equals(selectedLocationKey[0])) {
                    chip.setChecked(true);
                    anyChecked = true;
                }
            }
            if (!anyChecked && firstChip != null) {
                firstChip.setChecked(true);
                selectedLocationKey[0] = String.valueOf(firstChip.getTag());
            }
            locationChipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
                if (!checkedIds.isEmpty()) {
                    View checked = group.findViewById(checkedIds.get(0));
                    if (checked != null && checked.getTag() instanceof String) {
                        selectedLocationKey[0] = (String) checked.getTag();
                    }
                }
            });
        }

        retryButton.setOnClickListener(v -> {
            dialog.dismiss();
            callback.onRetryVoice();
        });

        saveButton.setOnClickListener(v -> {
            String finalName = nameEditText.getText() != null ? nameEditText.getText().toString().trim() : "";
            if (finalName.isEmpty()) {
                nameInputLayout.setError(context.getString(R.string.error_empty_item_name));
                nameEditText.requestFocus();
                return;
            }
            nameInputLayout.setError(null);

            int finalQty = 1;
            if (qtyEditText.getText() != null) {
                try {
                    int parsedQty = Integer.parseInt(qtyEditText.getText().toString().trim());
                    if (parsedQty > 0) {
                        finalQty = parsedQty;
                    }
                } catch (NumberFormatException ignored) {
                }
            }

            Long expiryEpochMs = selectedDate[0] != null
                    ? selectedDate[0].atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    : null;

            dialog.dismiss();
            callback.onConfirm(finalName, finalQty, expiryEpochMs, selectedLocationKey[0]);
        });

        dialog.show();
    }
}
