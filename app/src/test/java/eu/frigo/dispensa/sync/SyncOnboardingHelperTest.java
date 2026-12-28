package eu.frigo.dispensa.sync;

import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import eu.frigo.dispensa.data.sync.JoinedPantryConfig;
import eu.frigo.dispensa.sync.core.engine.SyncManager;
import eu.frigo.dispensa.sync.webdav.client.WebDavUrlPolicy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = android.app.Application.class)
public class SyncOnboardingHelperTest {

    private SharedPreferences prefs;

    @Before
    public void setUp() {
        prefs = PreferenceManager.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext());
        prefs.edit().clear().commit();
    }

    @Test
    public void resolveEffectiveShareProvider_prefersLocalSafConfigOverWebDavFallback() {
        JoinedPantryConfig safConfig = new JoinedPantryConfig(1, "local_saf", null, "remote-1");
        safConfig.url = "content://com.android.externalstorage.documents/tree/primary%3ADispensa";

        String provider = SyncOnboardingHelper.resolveEffectiveShareProvider(
                safConfig,
                false,
                true,
                false
        );

        assertEquals("local_saf", provider);
    }

    @Test
    public void resolveEffectiveShareProvider_fallsBackToLocalSafWhenOnlySafConfigured() {
        String provider = SyncOnboardingHelper.resolveEffectiveShareProvider(
                null,
                false,
                true,
                false
        );

        assertEquals("local_saf", provider);
    }

    @Test
    public void resolveEffectiveShareProvider_respectsGDriveFlag() {
        JoinedPantryConfig gdriveConfig = new JoinedPantryConfig(1, "gdrive", null, "remote-1");
        String provider = SyncOnboardingHelper.resolveEffectiveShareProvider(
                gdriveConfig,
                true,
                true,
                true
        );

        assertEquals("gdrive", provider);
    }

    @Test
    public void resolveLocalSafUri_prefersPantryConfigThenPref() {
        JoinedPantryConfig safConfig = new JoinedPantryConfig(1, "local_saf", null, "remote-1");
        safConfig.url = "content://custom/tree/1";

        assertEquals("content://custom/tree/1",
                SyncOnboardingHelper.resolveLocalSafUri(safConfig, "content://default/tree/0"));
        assertEquals("content://default/tree/0",
                SyncOnboardingHelper.resolveLocalSafUri(null, "content://default/tree/0"));
        assertNull(SyncOnboardingHelper.resolveLocalSafUri(null, "   "));
    }

    @Test
    public void resolveWebDavShareParams_usesJoinedConfigWhenGuestHasNoPrefs() {
        JoinedPantryConfig guestConfig = new JoinedPantryConfig(
                2,
                "https://cloud.example.com/remote.php/dav/files/alice/",
                "alice",
                "secret-pass",
                "/Dispensa",
                false,
                "pantry-key-1"
        );
        guestConfig.providerId = "webdav";

        SyncOnboardingHelper.WebDavShareParams params = SyncOnboardingHelper.resolveWebDavShareParams(guestConfig, prefs);

        assertEquals("https://cloud.example.com/remote.php/dav/files/alice/", params.url);
        assertEquals("alice", params.username);
        assertEquals("secret-pass", params.password);
        assertEquals("/Dispensa", params.path);
        assertEquals("pantry-key-1", params.pantryKey);
    }

    @Test
    public void resolveWebDavShareParams_fallsBackToSharedPreferences() {
        prefs.edit()
                .putString(SyncManager.KEY_WEBDAV_URL, "https://dav.example.org/files/")
                .putString(SyncManager.KEY_WEBDAV_USER, "bob")
                .putString(SyncManager.KEY_WEBDAV_PASS, "pw")
                .putString(SyncManager.KEY_WEBDAV_PATH, "/home")
                .putBoolean(SyncManager.KEY_WEBDAV_MODE_SHARED, true)
                .commit();

        SyncOnboardingHelper.WebDavShareParams params = SyncOnboardingHelper.resolveWebDavShareParams(null, prefs);

        assertEquals("https://dav.example.org/files/", params.url);
        assertEquals("bob", params.username);
        assertEquals("pw", params.password);
        assertEquals("/home", params.path);
        assertTrue(params.isShared);
    }

    @Test
    public void validateWebDavUrl_rejectsEmptyAndSchemelessUrls() {
        assertEquals(WebDavUrlPolicy.ValidationResult.INVALID_URL, SyncOnboardingHelper.validateWebDavUrl(""));
        assertEquals(WebDavUrlPolicy.ValidationResult.INVALID_URL, SyncOnboardingHelper.validateWebDavUrl(null));
        assertEquals(WebDavUrlPolicy.ValidationResult.INVALID_URL, SyncOnboardingHelper.validateWebDavUrl("cloud.example.com/dav"));
        assertEquals(WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST,
                SyncOnboardingHelper.validateWebDavUrl("http://cloud.example.com/dav"));
        assertEquals(WebDavUrlPolicy.ValidationResult.ALLOWED,
                SyncOnboardingHelper.validateWebDavUrl("https://cloud.example.com/dav"));
        assertEquals(WebDavUrlPolicy.ValidationResult.ALLOWED,
                SyncOnboardingHelper.validateWebDavUrl("http://192.168.1.50:8080/dav"));
    }

    @Test
    public void getDocsUrlForProvider_returnsProviderSpecificAnchor() {
        assertEquals(SyncOnboardingHelper.SYNC_DOCS_WEBDAV_URL,
                SyncOnboardingHelper.getDocsUrlForProvider(SyncOnboardingHelper.PROVIDER_WEBDAV));
        assertEquals(SyncOnboardingHelper.SYNC_DOCS_LOCAL_URL,
                SyncOnboardingHelper.getDocsUrlForProvider(SyncOnboardingHelper.PROVIDER_LOCAL_SAF));
        assertEquals(SyncOnboardingHelper.SYNC_DOCS_GDRIVE_URL,
                SyncOnboardingHelper.getDocsUrlForProvider(SyncOnboardingHelper.PROVIDER_GDRIVE));
        assertEquals(SyncOnboardingHelper.SYNC_DOCS_BASE_URL,
                SyncOnboardingHelper.getDocsUrlForProvider("unknown"));
        assertEquals(SyncOnboardingHelper.SYNC_DOCS_BASE_URL,
                SyncOnboardingHelper.getDocsUrlForProvider(null));
    }
}
