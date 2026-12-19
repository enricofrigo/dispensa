package eu.frigo.dispensa.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LifecycleOwner;
import androidx.preference.PreferenceManager;

import com.skydoves.balloon.ArrowOrientation;
import com.skydoves.balloon.ArrowPositionRules;
import com.skydoves.balloon.Balloon;
import com.skydoves.balloon.BalloonAnimation;
import com.skydoves.balloon.BalloonSizeSpec;
import com.skydoves.balloon.overlay.BalloonOverlayOval;
import com.skydoves.balloon.overlay.BalloonOverlayRoundRect;
import com.skydoves.balloon.overlay.BalloonOverlayShape;

import java.util.ArrayList;
import java.util.List;

import eu.frigo.dispensa.R;

/**
 * Coordinates the sequential spotlight onboarding tour on the main screen
 * using {@code com.skydoves.balloon}.
 */
public class OnboardingTourHelper {

    public static final String KEY_MAIN_HINTS_SHOWN = "main_hints_shown";
    private static final int OVERLAY_COLOR = 0x80000000;

    public static final class TourStep {
        @Nullable
        public final View anchor;
        @NonNull
        public final String message;
        @NonNull
        public final ArrowOrientation arrowOrientation;
        public final boolean circularSpotlight;

        public TourStep(@Nullable View anchor,
                        @NonNull String message,
                        @NonNull ArrowOrientation arrowOrientation,
                        boolean circularSpotlight) {
            this.anchor = anchor;
            this.message = message;
            this.arrowOrientation = arrowOrientation;
            this.circularSpotlight = circularSpotlight;
        }
    }

    private final Activity activity;
    private final LifecycleOwner lifecycleOwner;
    private List<TourStep> activeSteps = new ArrayList<>();
    @Nullable
    private Balloon currentBalloon;
    private boolean isRunning = false;

    public OnboardingTourHelper(@NonNull Activity activity, @NonNull LifecycleOwner lifecycleOwner) {
        this.activity = activity;
        this.lifecycleOwner = lifecycleOwner;
    }

    public static boolean shouldShowTour(@NonNull Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        return !prefs.getBoolean(KEY_MAIN_HINTS_SHOWN, false);
    }

    public static void markTourShown(@NonNull Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit().putBoolean(KEY_MAIN_HINTS_SHOWN, true).apply();
    }

    public static void resetTour(@NonNull Context context) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        prefs.edit().putBoolean(KEY_MAIN_HINTS_SHOWN, false).apply();
    }

    @NonNull
    public static List<TourStep> filterValidSteps(@Nullable List<TourStep> steps) {
        List<TourStep> valid = new ArrayList<>();
        if (steps == null) {
            return valid;
        }
        for (TourStep step : steps) {
            if (step != null && step.anchor != null && step.anchor.getVisibility() == View.VISIBLE) {
                valid.add(step);
            }
        }
        return valid;
    }

    public boolean isRunning() {
        return isRunning;
    }

    public void startIfNeeded(@NonNull List<TourStep> steps) {
        if (isRunning || !shouldShowTour(activity)) {
            return;
        }
        List<TourStep> validSteps = filterValidSteps(steps);
        if (validSteps.isEmpty()) {
            return;
        }
        markTourShown(activity);
        this.activeSteps = validSteps;
        this.isRunning = true;
        showStep(0);
    }

    public void dismiss() {
        isRunning = false;
        if (currentBalloon != null) {
            currentBalloon.dismiss();
            currentBalloon = null;
        }
    }

    private void showStep(int index) {
        if (!isRunning || activity.isFinishing() || activity.isDestroyed()) {
            dismiss();
            return;
        }
        if (index < 0 || index >= activeSteps.size()) {
            dismiss();
            return;
        }

        TourStep step = activeSteps.get(index);
        View anchor = step.anchor;
        if (anchor == null || anchor.getVisibility() != View.VISIBLE) {
            showStep(index + 1);
            return;
        }

        anchor.post(() -> {
            if (!isRunning || activity.isFinishing() || activity.isDestroyed()) {
                dismiss();
                return;
            }
            if (!anchor.isAttachedToWindow()) {
                showStep(index + 1);
                return;
            }

            Balloon balloon = buildBalloon(step, index, activeSteps.size());
            currentBalloon = balloon;

            if (step.arrowOrientation == ArrowOrientation.BOTTOM) {
                balloon.showAlignTop(anchor);
            } else if (step.arrowOrientation == ArrowOrientation.END) {
                balloon.showAlignStart(anchor);
            } else if (step.arrowOrientation == ArrowOrientation.START) {
                balloon.showAlignEnd(anchor);
            } else {
                balloon.showAlignBottom(anchor);
            }
        });
    }

    @NonNull
    private Balloon buildBalloon(@NonNull TourStep step, int index, int total) {
        float overlayRadiusPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 12f, activity.getResources().getDisplayMetrics());
        BalloonOverlayShape overlayShape = step.circularSpotlight
                ? BalloonOverlayOval.INSTANCE
                : new BalloonOverlayRoundRect(overlayRadiusPx, overlayRadiusPx);

        Balloon balloon = new Balloon.Builder(activity)
                .setLayout(R.layout.layout_onboarding_balloon)
                .setWidth(BalloonSizeSpec.WRAP)
                .setHeight(BalloonSizeSpec.WRAP)
                .setMaxWidthRatio(0.78f)
                .setArrowSize(10)
                .setArrowOrientation(step.arrowOrientation)
                .setArrowPositionRules(ArrowPositionRules.ALIGN_ANCHOR)
                .setCornerRadius(14f)
                .setMarginHorizontal(12)
                .setBackgroundColorResource(R.color.md_theme_primary)
                .setBalloonAnimation(BalloonAnimation.FADE)
                .setLifecycleOwner(lifecycleOwner)
                .setIsVisibleOverlay(true)
                .setOverlayColor(OVERLAY_COLOR)
                .setOverlayPadding(8f)
                .setOverlayShape(overlayShape)
                .setDismissWhenTouchOutside(false)
                .setDismissWhenOverlayClicked(false)
                .setDismissWhenClicked(false)
                .setFocusable(true)
                .build();

        View contentView = balloon.getContentView();
        TextView badgeView = contentView.findViewById(R.id.onboarding_step_badge);
        TextView messageView = contentView.findViewById(R.id.onboarding_step_message);
        TextView skipButton = contentView.findViewById(R.id.onboarding_btn_skip);
        TextView nextButton = contentView.findViewById(R.id.onboarding_btn_next);

        badgeView.setText(activity.getString(R.string.onboarding_step_counter, index + 1, total));
        messageView.setText(step.message);

        boolean isLastStep = (index == total - 1);
        nextButton.setText(isLastStep ? R.string.onboarding_done : R.string.onboarding_next);
        skipButton.setVisibility(isLastStep ? View.INVISIBLE : View.VISIBLE);

        skipButton.setOnClickListener(v -> dismiss());
        nextButton.setOnClickListener(v -> {
            balloon.dismiss();
            currentBalloon = null;
            if (isLastStep) {
                isRunning = false;
            } else {
                showStep(index + 1);
            }
        });

        return balloon;
    }
}
