package eu.frigo.dispensa.sync;

import org.junit.Assert;
import org.junit.Test;

public class SyncOnboardingGDrivePreconditionsTest {

    @Test
    public void notSignedInRequestsInlineSignInWithExpectedEmail() {
        try {
            SyncOnboardingFlavorDelegate.checkGDriveAccountPreconditions(false, null, " mom@gmail.com ");
            Assert.fail("Expected GDriveSignInRequiredException");
        } catch (SyncOnboardingFlavorDelegate.GDriveSignInRequiredException e) {
            Assert.assertEquals("mom@gmail.com", e.expectedEmail);
        }
    }

    @Test
    public void wrongSignedInAccountThrowsWrongAccountException() {
        try {
            SyncOnboardingFlavorDelegate.checkGDriveAccountPreconditions(true, "other@gmail.com", "mom@gmail.com");
            Assert.fail("Expected GDriveWrongAccountException");
        } catch (SyncOnboardingFlavorDelegate.GDriveWrongAccountException e) {
            Assert.assertEquals("mom@gmail.com", e.expectedEmail);
            Assert.assertEquals("other@gmail.com", e.actualEmail);
        }
    }

    @Test
    public void matchingAccountCaseInsensitivePasses() {
        SyncOnboardingFlavorDelegate.checkGDriveAccountPreconditions(true, " Mom@Gmail.com ", "mom@gmail.com");
    }

    @Test
    public void missingRecipientEmailAllowsSignedInAccount() {
        SyncOnboardingFlavorDelegate.checkGDriveAccountPreconditions(true, "mom@gmail.com", null);
        SyncOnboardingFlavorDelegate.checkGDriveAccountPreconditions(true, "mom@gmail.com", "   ");
    }
}
