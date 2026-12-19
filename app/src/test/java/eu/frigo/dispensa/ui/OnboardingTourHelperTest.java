package eu.frigo.dispensa.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;
import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.skydoves.balloon.ArrowOrientation;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class OnboardingTourHelperTest {

    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit();
    }

    @Test
    public void tourPreferenceLifecycle_shouldShowMarkAndReset() {
        assertTrue(OnboardingTourHelper.shouldShowTour(context));

        OnboardingTourHelper.markTourShown(context);
        assertFalse(OnboardingTourHelper.shouldShowTour(context));

        OnboardingTourHelper.resetTour(context);
        assertTrue(OnboardingTourHelper.shouldShowTour(context));
    }

    @Test
    public void filterValidSteps_skipsNullAndNonVisibleAnchors() {
        View visible1 = new View(context);
        visible1.setVisibility(View.VISIBLE);

        View goneView = new View(context);
        goneView.setVisibility(View.GONE);

        View invisibleView = new View(context);
        invisibleView.setVisibility(View.INVISIBLE);

        View visible2 = new View(context);
        visible2.setVisibility(View.VISIBLE);

        List<OnboardingTourHelper.TourStep> steps = Arrays.asList(
                new OnboardingTourHelper.TourStep(null, "Null anchor", ArrowOrientation.BOTTOM, true),
                new OnboardingTourHelper.TourStep(visible1, "Step 1", ArrowOrientation.BOTTOM, true),
                new OnboardingTourHelper.TourStep(goneView, "Gone", ArrowOrientation.TOP, true),
                new OnboardingTourHelper.TourStep(invisibleView, "Invisible", ArrowOrientation.TOP, false),
                new OnboardingTourHelper.TourStep(visible2, "Step 2", ArrowOrientation.TOP, false)
        );

        List<OnboardingTourHelper.TourStep> valid = OnboardingTourHelper.filterValidSteps(steps);
        assertEquals(2, valid.size());
        assertEquals("Step 1", valid.get(0).message);
        assertEquals("Step 2", valid.get(1).message);
    }

    @Test
    public void startIfNeeded_doesNotStartWhenNoValidStepsOrAlreadyShown() {
        Activity activity = Robolectric.buildActivity(Activity.class).create().get();
        SimpleLifecycleOwner owner = new SimpleLifecycleOwner();
        OnboardingTourHelper helper = new OnboardingTourHelper(activity, owner);

        // No valid steps -> should not start and should keep tour pending
        helper.startIfNeeded(Collections.singletonList(
                new OnboardingTourHelper.TourStep(null, "Missing", ArrowOrientation.BOTTOM, true)));
        assertFalse(helper.isRunning());
        assertTrue(OnboardingTourHelper.shouldShowTour(context));

        // Already shown -> should not start
        OnboardingTourHelper.markTourShown(context);
        View visible = new View(context);
        visible.setVisibility(View.VISIBLE);
        helper.startIfNeeded(Collections.singletonList(
                new OnboardingTourHelper.TourStep(visible, "Visible", ArrowOrientation.BOTTOM, true)));
        assertFalse(helper.isRunning());
    }

    private static final class SimpleLifecycleOwner implements LifecycleOwner {
        private final LifecycleRegistry registry = new LifecycleRegistry(this);

        SimpleLifecycleOwner() {
            registry.setCurrentState(Lifecycle.State.RESUMED);
        }

        @Override
        public Lifecycle getLifecycle() {
            return registry;
        }
    }
}
