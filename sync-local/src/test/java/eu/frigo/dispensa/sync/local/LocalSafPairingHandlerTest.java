package eu.frigo.dispensa.sync.local;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.HashMap;
import java.util.Map;

import eu.frigo.dispensa.sync.core.pairing.OnboardingCoordinator;
import eu.frigo.dispensa.sync.core.pairing.PairingPayload;
import eu.frigo.dispensa.sync.core.pairing.PairingPayloadCodecImpl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LocalSafPairingHandlerTest {

    @Test
    public void createAndParsePayload_roundTripPreservesFieldsAndExcludesLocalUri() throws Exception {
        PairingPayload payload = LocalSafPairingHandler.createPayload(
                "Pixel 9",
                "remote-uuid-123",
                "Cucina",
                "owner-dev-1"
        );

        assertEquals("local_saf", payload.providerId);
        assertEquals("Pixel 9", payload.deviceName);
        assertFalse("Device-local URI must never be included in pairing payload", payload.data.containsKey("url"));
        assertNull(payload.data.get("pass"));

        // Encrypt & decrypt with 6-char pairing PIN like QR flow
        String pin = OnboardingCoordinator.generatePairingCode();
        PairingPayloadCodecImpl codec = new PairingPayloadCodecImpl(pin);
        String encoded = codec.encode(payload);
        PairingPayload decoded = codec.decode(encoded);

        LocalSafPairingHandler.LocalSafShareInfo info = LocalSafPairingHandler.parsePayload(decoded);
        assertNotNull(info);
        assertEquals("remote-uuid-123", info.remoteId);
        assertEquals("Cucina", info.pantryName);
        assertEquals("owner-dev-1", info.ownerDeviceId);
        assertEquals("Pixel 9", info.ownerDeviceName);
    }

    @Test(expected = IllegalArgumentException.class)
    public void createPayload_emptyRemoteIdThrows() {
        LocalSafPairingHandler.createPayload("Pixel", "   ", "Cucina", "owner-1");
    }

    @Test(expected = IllegalArgumentException.class)
    public void parsePayload_wrongProviderThrows() {
        Map<String, String> data = new HashMap<>();
        data.put("providerId", "webdav");
        data.put("remoteId", "abc");
        PairingPayload payload = new PairingPayload("webdav", "Device A", data);
        LocalSafPairingHandler.parsePayload(payload);
    }

    @Test(expected = IllegalArgumentException.class)
    public void parsePayload_missingRemoteIdThrows() {
        Map<String, String> data = new HashMap<>();
        data.put("providerId", "local_saf");
        PairingPayload payload = new PairingPayload("local_saf", "Device A", data);
        LocalSafPairingHandler.parsePayload(payload);
    }
}
