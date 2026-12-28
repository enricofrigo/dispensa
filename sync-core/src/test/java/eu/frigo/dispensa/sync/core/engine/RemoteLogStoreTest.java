package eu.frigo.dispensa.sync.core.engine;

import org.junit.Assert;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import eu.frigo.dispensa.sync.core.model.PantryEvent;
import eu.frigo.dispensa.sync.core.model.PantryLogEntry;
import eu.frigo.dispensa.sync.core.policy.LogRetentionPolicy;
import eu.frigo.dispensa.sync.core.store.InMemorySharedFolderStore;

public class RemoteLogStoreTest {

    private static long utcMillis(int year, int month, int day, int hour, int minute) {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        cal.clear();
        cal.set(year, month - 1, day, hour, minute, 0);
        return cal.getTimeInMillis();
    }

    @Test
    public void appendAndLoadMergesMultipleDevicesDeduplicatesAndSortsNewestFirst() throws Exception {
        InMemorySharedFolderStore store = new InMemorySharedFolderStore();
        RemoteLogStore logStore = new RemoteLogStore(store, "pantry-1/");

        long t1 = utcMillis(2026, 12, 10, 9, 0);
        long t2 = utcMillis(2026, 12, 11, 10, 0);
        long t3 = utcMillis(2026, 12, 12, 11, 0);
        long now = utcMillis(2026, 12, 28, 12, 0);

        PantryLogEntry e1 = new PantryLogEntry("ev-1", "dev-A", "Pixel", t1, PantryEvent.ACTION_UPSERT_PRODUCT, "Latte", null);
        PantryLogEntry e2 = new PantryLogEntry("ev-2", "dev-B", "Galaxy", t2, PantryEvent.ACTION_DELETE_PRODUCT, "Uova", null);
        PantryLogEntry e1Dup = new PantryLogEntry("ev-1", "dev-B", "Galaxy", t2 + 1000, PantryEvent.ACTION_UPSERT_PRODUCT, "Latte", null);
        PantryLogEntry e3 = new PantryLogEntry("ev-3", "dev-A", "Pixel", t3, PantryEvent.ACTION_UPSERT_SHOPPING_ITEM, "Pane", null);

        LogRetentionPolicy policy = LogRetentionPolicy.defaults();
        logStore.appendEntries("dev-A", Arrays.asList(e1, e3), policy);
        logStore.appendEntries("dev-B", Arrays.asList(e2, e1Dup), policy);

        List<PantryLogEntry> loaded = logStore.loadEntries(now, policy);
        Assert.assertEquals(3, loaded.size());
        Assert.assertEquals("ev-3", loaded.get(0).eventId);
        Assert.assertEquals("ev-2", loaded.get(1).eventId);
        Assert.assertEquals("ev-1", loaded.get(2).eventId);
    }

    @Test
    public void appendTrimsOldestLinesWhenMaxFileBytesExceeded() throws Exception {
        InMemorySharedFolderStore store = new InMemorySharedFolderStore();
        RemoteLogStore logStore = new RemoteLogStore(store, "pantry-trim/");

        long now = utcMillis(2026, 12, 28, 12, 0);
        LogRetentionPolicy policy = new LogRetentionPolicy(90, 320L);

        PantryLogEntry old1 = new PantryLogEntry("ev-old-1", "dev-A", "Pixel", utcMillis(2026, 12, 1, 8, 0), PantryEvent.ACTION_UPSERT_PRODUCT, "Prodotto Molto Vecchio Numero Uno", null);
        PantryLogEntry old2 = new PantryLogEntry("ev-old-2", "dev-A", "Pixel", utcMillis(2026, 12, 2, 8, 0), PantryEvent.ACTION_UPSERT_PRODUCT, "Prodotto Vecchio Numero Due", null);
        PantryLogEntry newest = new PantryLogEntry("ev-new", "dev-A", "Pixel", utcMillis(2026, 12, 20, 8, 0), PantryEvent.ACTION_UPSERT_PRODUCT, "Latte Fresco", null);

        logStore.appendEntries("dev-A", Arrays.asList(old1, old2, newest), policy);

        String path = "pantry-trim/logs/log_2026-12_dev-A.jsonl";
        byte[] raw = store.read(path).blockingGet();
        Assert.assertTrue("File should stay trimmed near maxFileBytes", raw.length <= 320);

        List<PantryLogEntry> loaded = logStore.loadEntries(now, policy);
        Assert.assertFalse(loaded.isEmpty());
        Assert.assertEquals("ev-new", loaded.get(0).eventId);
    }

    @Test
    public void cleanupExpiredLogsRemovesOnlyOldMonths() throws Exception {
        InMemorySharedFolderStore store = new InMemorySharedFolderStore();
        RemoteLogStore logStore = new RemoteLogStore(store, "pantry-clean/");
        LogRetentionPolicy policy = new LogRetentionPolicy(60, 512L * 1024L);

        long oldTs = utcMillis(2026, 8, 15, 10, 0);
        long recentTs = utcMillis(2026, 12, 15, 10, 0);
        long now = utcMillis(2026, 12, 28, 12, 0);

        logStore.appendEntries("dev-A", Collections.singletonList(
                new PantryLogEntry("ev-old", "dev-A", "Pixel", oldTs, PantryEvent.ACTION_UPSERT_PRODUCT, "Pasta", null)
        ), policy);
        logStore.appendEntries("dev-A", Collections.singletonList(
                new PantryLogEntry("ev-recent", "dev-A", "Pixel", recentTs, PantryEvent.ACTION_UPSERT_PRODUCT, "Riso", null)
        ), policy);

        int deleted = logStore.cleanupExpiredLogs(now, policy);
        Assert.assertEquals(1, deleted);
        Assert.assertFalse(store.exists("pantry-clean/logs/log_2026-08_dev-A.jsonl").blockingGet());
        Assert.assertTrue(store.exists("pantry-clean/logs/log_2026-12_dev-A.jsonl").blockingGet());
    }

    @Test
    public void loadEntriesSkipsCorruptedLinesGracefully() throws Exception {
        InMemorySharedFolderStore store = new InMemorySharedFolderStore();
        RemoteLogStore logStore = new RemoteLogStore(store, "pantry-corrupt/");
        long now = utcMillis(2026, 12, 28, 12, 0);

        String content = "{not valid json}\n"
                + "{\"event_id\":\"ev-ok\",\"device_id\":\"dev-A\",\"device_name\":\"Pixel\",\"timestamp\":" + now + ",\"action\":\"UPSERT_PRODUCT\",\"entity_name\":\"Sale\"}\n";
        store.ensureFolder("pantry-corrupt/logs/").blockingAwait();
        store.writeAtomic("pantry-corrupt/logs/log_2026-12_dev-A.jsonl", content.getBytes(StandardCharsets.UTF_8), null).blockingAwait();

        List<PantryLogEntry> loaded = logStore.loadEntries(now, LogRetentionPolicy.defaults());
        Assert.assertEquals(1, loaded.size());
        Assert.assertEquals("ev-ok", loaded.get(0).eventId);
        Assert.assertEquals("Sale", loaded.get(0).entityName);
    }

    @Test
    public void fromEventExtractsStructuredMetaAndEntityName() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("productName", "Yogurt Greco");
        payload.put("quantity", 3);
        payload.put("remainingPercentage", 50);
        payload.put("storageLocation", "fridge");

        PantryEvent event = new PantryEvent("ev-10", "dev-1", 1000L, PantryEvent.ACTION_UPSERT_PRODUCT, payload);
        PantryLogEntry entry = RemoteLogStore.fromEvent(event, "Tablet");

        Assert.assertNotNull(entry);
        Assert.assertEquals("ev-10", entry.eventId);
        Assert.assertEquals("Tablet", entry.deviceName);
        Assert.assertEquals("Yogurt Greco", entry.entityName);
        Assert.assertEquals(3, entry.meta.get("qty"));
        Assert.assertEquals(50, entry.meta.get("remaining_pct"));
        Assert.assertEquals("fridge", entry.meta.get("location"));
    }

    @Test
    public void retentionPolicyFromStringsFallsBackOnInvalidValues() {
        LogRetentionPolicy policy = LogRetentionPolicy.fromStrings("abc", "-10");
        Assert.assertEquals(LogRetentionPolicy.DEFAULT_MAX_AGE_DAYS, policy.maxAgeDays);
        Assert.assertEquals(LogRetentionPolicy.DEFAULT_MAX_FILE_BYTES, policy.maxFileBytes);

        LogRetentionPolicy custom = LogRetentionPolicy.fromStrings("30", "262144");
        Assert.assertEquals(30, custom.maxAgeDays);
        Assert.assertEquals(262144L, custom.maxFileBytes);
    }
}
