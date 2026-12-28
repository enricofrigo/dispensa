package eu.frigo.dispensa.ui;

import org.junit.Test;

import java.util.Calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class OpenedExpiryHelperTest {

    private long dateAt(int year, int month1Based, int day, int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(year, month1Based - 1, day, hour, minute, 0);
        return cal.getTimeInMillis();
    }

    @Test
    public void detectsWhenOpenedExpiryExceedsOriginalExpiry() {
        long openedAt = dateAt(2026, 12, 28, 18, 30);
        long originalEarlier = dateAt(2026, 12, 30, 0, 0);

        // Dec 28 + 5 days = Jan 2, 2027 > Dec 30, 2026
        assertTrue(OpenedExpiryHelper.exceedsOriginalExpiry(originalEarlier, openedAt, 5));
    }

    @Test
    public void doesNotFlagSameCalendarDayOrEarlierOpenedExpiry() {
        long openedAt = dateAt(2026, 12, 28, 22, 45);
        long sameDayOriginal = dateAt(2027, 1, 2, 0, 0);
        long laterOriginal = dateAt(2027, 1, 10, 12, 0);

        // Dec 28 + 5 days = Jan 2, 2027 == same calendar day
        assertFalse(OpenedExpiryHelper.exceedsOriginalExpiry(sameDayOriginal, openedAt, 5));
        assertFalse(OpenedExpiryHelper.exceedsOriginalExpiry(laterOriginal, openedAt, 5));
    }

    @Test
    public void returnsFalseWhenExpiryOrShelfLifeMissing() {
        long openedAt = dateAt(2026, 12, 28, 12, 0);
        assertFalse(OpenedExpiryHelper.exceedsOriginalExpiry(null, openedAt, 5));
        assertFalse(OpenedExpiryHelper.exceedsOriginalExpiry(0L, openedAt, 5));
        assertFalse(OpenedExpiryHelper.exceedsOriginalExpiry(openedAt, openedAt, 0));
        assertFalse(OpenedExpiryHelper.exceedsOriginalExpiry(openedAt, openedAt, -1));
    }

    @Test
    public void computesOpenedExpiryNormalizedToNoon() {
        long openedAt = dateAt(2026, 12, 28, 23, 55);
        long computed = OpenedExpiryHelper.computeOpenedExpiryTimestamp(openedAt, 4);

        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(computed);
        assertEquals(2027, cal.get(Calendar.YEAR));
        assertEquals(Calendar.JANUARY, cal.get(Calendar.MONTH));
        assertEquals(1, cal.get(Calendar.DAY_OF_MONTH));
        assertEquals(12, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals(0, cal.get(Calendar.MINUTE));
    }
}
