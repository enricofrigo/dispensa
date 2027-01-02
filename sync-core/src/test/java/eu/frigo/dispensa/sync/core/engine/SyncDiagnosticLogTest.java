package eu.frigo.dispensa.sync.core.engine;

import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 34)
public class SyncDiagnosticLogTest {

    @Before
    public void setUp() {
        SyncDiagnosticLog.resetForTesting();
        SyncDiagnosticLog.init(ApplicationProvider.getApplicationContext());
        SyncDiagnosticLog.clear();
    }

    @After
    public void tearDown() {
        SyncDiagnosticLog.clear();
        SyncDiagnosticLog.resetForTesting();
    }

    @Test
    public void testRedactMasksSecretsHeadersAndUrlUserInfo() {
        String raw = "Authorization: Basic dXNlcjpwYXNz url=https://alice:secret123@cloud.example.com/dav?token=abc123&password=xyz";
        String redacted = SyncDiagnosticLog.redact(raw);

        Assert.assertFalse(redacted.contains("dXNlcjpwYXNz"));
        Assert.assertFalse(redacted.contains("alice:secret123"));
        Assert.assertFalse(redacted.contains("abc123"));
        Assert.assertFalse(redacted.contains("xyz"));
        Assert.assertTrue(redacted.contains("[REDACTED]"));
    }

    @Test
    public void testRingBufferCapsAtMaxEntriesAndPersists() {
        for (int i = 0; i < SyncDiagnosticLog.MAX_ENTRIES + 25; i++) {
            SyncDiagnosticLog.info("Test", "Entry " + i);
        }

        List<SyncDiagnosticLog.Entry> entries = SyncDiagnosticLog.getEntries();
        Assert.assertEquals(SyncDiagnosticLog.MAX_ENTRIES, entries.size());
        Assert.assertEquals("Entry " + (SyncDiagnosticLog.MAX_ENTRIES + 24), entries.get(0).message);

        // Simulate app restart and confirm entries reload from SharedPreferences
        SyncDiagnosticLog.resetForTesting();
        SyncDiagnosticLog.init(ApplicationProvider.getApplicationContext());
        Assert.assertEquals(SyncDiagnosticLog.MAX_ENTRIES, SyncDiagnosticLog.getEntries().size());
    }

    @Test
    public void testFormatForExportFiltersErrorsAndIncludesHttpCode() {
        SyncDiagnosticLog.info("WebDavSync", "Sync started");
        SyncDiagnosticLog.error("WebDavSync", "Failed", new SyncHttpException(429, "Too Many Requests"));

        List<SyncDiagnosticLog.Entry> entries = SyncDiagnosticLog.getEntries();
        String errorsOnly = SyncDiagnosticLog.formatForExport(entries, true, "Dispensa Test Header");
        Assert.assertTrue(errorsOnly.contains("Dispensa Test Header"));
        Assert.assertTrue(errorsOnly.contains("HTTP 429"));
        Assert.assertFalse(errorsOnly.contains("Sync started"));

        String all = SyncDiagnosticLog.formatForExport(entries, false, null);
        Assert.assertTrue(all.contains("Sync started"));
        Assert.assertTrue(all.contains("HTTP 429"));
    }
}
