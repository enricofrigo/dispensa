package eu.frigo.dispensa.ui;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import eu.frigo.dispensa.R;
import eu.frigo.dispensa.data.product.Product;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class ConsumeBottomSheetHelperTest {

    private Activity createThemedActivity() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().start().resume().get();
        activity.setTheme(R.style.Theme_Dispensa);
        return activity;
    }

    private Product createProduct(int id, int dispensaId, int quantity, int remainingPercentage, long openedDate) {
        Product p = new Product("8001234567890", quantity, 1800000000000L, "Latte", null, "fridge", openedDate, -1);
        p.setId(id);
        p.dispensaId = dispensaId;
        p.setRemainingPercentage(remainingPercentage);
        return p;
    }

    @Test
    public void testSingleCandidate_hidesCarouselAndShowsDispensaInSubtitle() {
        Activity activity = createThemedActivity();
        Product p = createProduct(1, 1, 1, 50, 1000L);
        ConsumeLotCandidate candidate = new ConsumeLotCandidate(p, "Casa", true, false);

        BottomSheetDialog dialog = ConsumeBottomSheetHelper.showCandidates(
                activity,
                Collections.singletonList(candidate),
                null
        );
        assertNotNull(dialog);

        View lotSection = dialog.findViewById(R.id.layoutLotSelectorSection);
        TextView subtitle = dialog.findViewById(R.id.textViewConsumeProductSubtitle);
        Slider slider = dialog.findViewById(R.id.sliderRemainingPercentage);

        assertEquals(View.GONE, lotSection.getVisibility());
        assertEquals(View.VISIBLE, subtitle.getVisibility());
        assertTrue(subtitle.getText().toString().contains("Casa"));
        assertEquals(50f, slider.getValue(), 0.01f);

        dialog.dismiss();
    }

    @Test
    public void testMultipleCandidates_showsCarouselAndSwitchesActiveLot() {
        Activity activity = createThemedActivity();
        Product openedLot = createProduct(1, 1, 1, 50, 1000L);
        Product sealedMultiLot = createProduct(2, 2, 3, 100, 0L);

        ConsumeLotCandidate c1 = new ConsumeLotCandidate(openedLot, "Casa", true, false);
        ConsumeLotCandidate c2 = new ConsumeLotCandidate(sealedMultiLot, "Ufficio", false, false);

        AtomicReference<Product> splitProduct = new AtomicReference<>();
        AtomicInteger splitPct = new AtomicInteger(-1);
        AtomicReference<Product> updatedProduct = new AtomicReference<>();
        AtomicInteger updatedPct = new AtomicInteger(-1);

        ConsumeBottomSheetHelper.OnConsumeActionListener listener = new ConsumeBottomSheetHelper.OnConsumeActionListener() {
            @Override
            public void onConsumeWholeUnit(Product product) {
            }

            @Override
            public void onUpdatePercentage(Product product, int newPercentage) {
                updatedProduct.set(product);
                updatedPct.set(newPercentage);
            }

            @Override
            public void onSplitAndConsume(Product originalProduct, int newPercentage) {
                splitProduct.set(originalProduct);
                splitPct.set(newPercentage);
            }
        };

        BottomSheetDialog dialog = ConsumeBottomSheetHelper.showCandidates(
                activity,
                Arrays.asList(c1, c2),
                listener
        );
        assertNotNull(dialog);

        View lotSection = dialog.findViewById(R.id.layoutLotSelectorSection);
        RecyclerView recyclerView = dialog.findViewById(R.id.recyclerViewConsumeLots);
        MaterialButton buttonWhole = dialog.findViewById(R.id.buttonConsumeWholeUnit);
        Slider slider = dialog.findViewById(R.id.sliderRemainingPercentage);
        MaterialButton buttonConfirm = dialog.findViewById(R.id.buttonConfirmConsume);

        // Initial state: c1 selected (qty=1, 50%)
        assertEquals(View.VISIBLE, lotSection.getVisibility());
        assertEquals(View.GONE, buttonWhole.getVisibility());
        assertEquals(50f, slider.getValue(), 0.01f);

        // Force layout of RecyclerView and click second card (c2: qty=3, 100%)
        recyclerView.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST));
        recyclerView.layout(0, 0, 1080, 400);
        RecyclerView.ViewHolder secondVh = recyclerView.findViewHolderForAdapterPosition(1);
        assertNotNull(secondVh);
        secondVh.itemView.performClick();

        // After selecting c2: buttonWhole visible, slider updated to 100%
        assertEquals(View.VISIBLE, buttonWhole.getVisibility());
        assertEquals(100f, slider.getValue(), 0.01f);

        // Adjust slider to 75% and confirm -> should invoke onSplitAndConsume on sealedMultiLot
        slider.setValue(75f);
        buttonConfirm.performClick();

        assertEquals(sealedMultiLot, splitProduct.get());
        assertEquals(75, splitPct.get());
        assertEquals(null, updatedProduct.get());
    }

    @Test
    public void testCustomLocationKey_displaysResolvedNameInsteadOfRawCustomKey() {
        Activity activity = createThemedActivity();
        Product p1 = createProduct(1, 1, 1, 50, 1000L);
        p1.setStorageLocation("custom_a1b2c3d4");
        Product p2 = createProduct(2, 1, 2, 100, 0L);
        p2.setStorageLocation("custom_deadbeef");

        ConsumeLotCandidate c1 = new ConsumeLotCandidate(p1, "Casa", "Cantina", true, false);
        ConsumeLotCandidate c2 = new ConsumeLotCandidate(p2, "Casa", "Taverna", true, false);

        // Single candidate subtitle
        BottomSheetDialog singleDialog = ConsumeBottomSheetHelper.showCandidates(
                activity, Collections.singletonList(c1), null);
        assertNotNull(singleDialog);
        TextView subtitle = singleDialog.findViewById(R.id.textViewConsumeProductSubtitle);
        assertTrue(subtitle.getText().toString().contains("Cantina"));
        assertTrue(!subtitle.getText().toString().contains("custom_"));
        singleDialog.dismiss();

        // Multi candidate carousel card + full subtitle line above carousel
        BottomSheetDialog multiDialog = ConsumeBottomSheetHelper.showCandidates(
                activity, Arrays.asList(c1, c2), null);
        assertNotNull(multiDialog);
        TextView multiSubtitle = multiDialog.findViewById(R.id.textViewConsumeProductSubtitle);
        assertEquals(View.VISIBLE, multiSubtitle.getVisibility());
        assertEquals("Casa • Cantina", multiSubtitle.getText().toString());

        RecyclerView recyclerView = multiDialog.findViewById(R.id.recyclerViewConsumeLots);
        recyclerView.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST));
        recyclerView.layout(0, 0, 1080, 400);
        RecyclerView.ViewHolder firstVh = recyclerView.findViewHolderForAdapterPosition(0);
        assertNotNull(firstVh);
        TextView cardTitle = firstVh.itemView.findViewById(R.id.textViewLotPantryLocation);
        assertEquals("Casa • Cantina", cardTitle.getText().toString());

        // Switching to second card updates the full subtitle line above carousel
        RecyclerView.ViewHolder secondVh = recyclerView.findViewHolderForAdapterPosition(1);
        assertNotNull(secondVh);
        secondVh.itemView.performClick();
        assertEquals("Casa • Taverna", multiSubtitle.getText().toString());
        multiDialog.dismiss();
    }
}
