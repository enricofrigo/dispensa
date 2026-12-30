package eu.frigo.dispensa.sync.webdav.client;

import android.content.Context;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.math.BigInteger;
import java.security.Principal;
import java.security.PublicKey;
import java.security.cert.Certificate;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSessionContext;
import javax.net.ssl.X509TrustManager;
import javax.security.auth.x500.X500Principal;

import eu.frigo.dispensa.sync.core.pairing.PairingPayload;
import eu.frigo.dispensa.sync.webdav.WebDavConfig;
import eu.frigo.dispensa.sync.webdav.WebDavPairingHandler;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@RunWith(RobolectricTestRunner.class)
public class WebDavTlsPinningTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(WebDavCertificatePinStore.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit();
    }

    @Test
    public void fingerprintNormalization_roundTrip() {
        String rawLower = "aa:bb:cc:dd:ee:ff:00:11:22:33:44:55:66:77:88:99:aa:bb:cc:dd:ee:ff:00:11:22:33:44:55:66:77:88:99";
        String rawCompact = rawLower.replace(":", "");
        String normalized = WebDavCertInfo.normalizeFingerprint(rawCompact);
        assertEquals(rawLower.toUpperCase(), normalized);

        byte[] decoded = WebDavCertInfo.decodeFingerprint(normalized);
        assertNotNull(decoded);
        assertEquals(32, decoded.length);
        assertEquals(normalized, WebDavCertInfo.formatSha256(decoded));

        assertNull(WebDavCertInfo.normalizeFingerprint("not-a-fingerprint"));
        assertNull(WebDavCertInfo.normalizeFingerprint("AABB"));
        assertNull(WebDavCertInfo.normalizeFingerprint(null));
    }

    @Test
    public void pinStore_originNormalizationAndCrud() throws Exception {
        X509Certificate cert = fakeCert(new byte[]{1, 2, 3, 4}, "CN=nextcloud.local", false);
        String fp = WebDavCertInfo.formatSha256(WebDavCertInfo.computeSha256(cert));

        assertEquals("nextcloud.local:443", WebDavCertificatePinStore.originFromUrl("https://NextCloud.LOCAL/remote.php/dav/"));
        assertEquals("192.168.1.10:8443", WebDavCertificatePinStore.originFromUrl("https://192.168.1.10:8443/dav/"));
        assertNull(WebDavCertificatePinStore.originFromUrl("http://192.168.1.10/dav/"));

        assertNull(WebDavCertificatePinStore.getPin(context, "https://nextcloud.local/dav/"));
        WebDavCertificatePinStore.setPin(context, "https://NEXTCLOUD.local/remote.php/dav/", fp.replace(":", ""));
        assertEquals(fp, WebDavCertificatePinStore.getPin(context, "https://nextcloud.local:443/"));
        // Different port must NOT share the pin
        assertNull(WebDavCertificatePinStore.getPin(context, "https://nextcloud.local:8443/"));

        WebDavCertificatePinStore.removePin(context, "https://nextcloud.local/");
        assertNull(WebDavCertificatePinStore.getPin(context, "https://nextcloud.local/"));
    }

    @Test
    public void trustManager_systemTrustedCertPassesWithoutPin() throws Exception {
        X509Certificate cert = fakeCert(new byte[]{10, 20, 30}, "CN=cloud.example.com", false);
        WebDavTrustManager tm = new WebDavTrustManager(acceptAllTrustManager(), "cloud.example.com", 443, null);
        tm.checkServerTrusted(new X509Certificate[]{cert}, "RSA");
    }

    @Test
    public void trustManager_untrustedCertWithoutPinThrowsUntrustedException() throws Exception {
        X509Certificate cert = fakeCert(new byte[]{42, 43, 44}, "CN=nextcloud.lan", true);
        String expectedFp = WebDavCertInfo.formatSha256(WebDavCertInfo.computeSha256(cert));
        WebDavTrustManager tm = new WebDavTrustManager(rejectAllTrustManager(), "192.168.1.25", 443, null);

        try {
            tm.checkServerTrusted(new X509Certificate[]{cert}, "RSA");
            fail("Expected CertificateException");
        } catch (CertificateException e) {
            UntrustedCertificateException untrusted = UntrustedCertificateException.findInCauseChain(e);
            assertNotNull(untrusted);
            assertFalse(untrusted.isPinMismatch());
            assertNotNull(untrusted.getCertInfo());
            assertEquals("192.168.1.25:443", untrusted.getCertInfo().origin);
            assertEquals(expectedFp, untrusted.getCertInfo().sha256Fingerprint);
            assertTrue(untrusted.getCertInfo().expired);
        }
    }

    @Test
    public void trustManager_matchingPinAcceptsSelfSignedAndHostnameMismatch() throws Exception {
        X509Certificate cert = fakeCert(new byte[]{7, 8, 9}, "CN=localhost", false);
        String fp = WebDavCertInfo.formatSha256(WebDavCertInfo.computeSha256(cert));
        WebDavTrustManager tm = new WebDavTrustManager(rejectAllTrustManager(), "192.168.1.50", 443, fp);

        // Should not throw
        tm.checkServerTrusted(new X509Certificate[]{cert}, "RSA");

        // HostnameVerifier accepts mismatched CN when peer cert SHA-256 matches pin
        HostnameVerifier verifier = tm.createHostnameVerifier();
        assertTrue(verifier.verify("192.168.1.50", fakeSession(new Certificate[]{cert})));

        // Different peer cert with same HostnameVerifier must be rejected
        X509Certificate otherCert = fakeCert(new byte[]{99, 98, 97}, "CN=localhost", false);
        assertFalse(verifier.verify("192.168.1.50", fakeSession(new Certificate[]{otherCert})));
    }

    @Test
    public void trustManager_wrongPinReportsPinMismatch() throws Exception {
        X509Certificate oldCert = fakeCert(new byte[]{1, 1, 1}, "CN=nextcloud.lan", false);
        X509Certificate newCert = fakeCert(new byte[]{2, 2, 2}, "CN=nextcloud.lan", false);
        String oldFp = WebDavCertInfo.formatSha256(WebDavCertInfo.computeSha256(oldCert));
        String newFp = WebDavCertInfo.formatSha256(WebDavCertInfo.computeSha256(newCert));

        WebDavTrustManager tm = new WebDavTrustManager(rejectAllTrustManager(), "192.168.1.10", 443, oldFp);
        try {
            tm.checkServerTrusted(new X509Certificate[]{newCert}, "RSA");
            fail("Expected CertificateException for pin mismatch");
        } catch (CertificateException e) {
            UntrustedCertificateException untrusted = UntrustedCertificateException.findInCauseChain(e);
            assertNotNull(untrusted);
            assertTrue(untrusted.isPinMismatch());
            assertEquals(newFp, untrusted.getCertInfo().sha256Fingerprint);
        }
    }

    @Test
    public void pairingHandler_roundTripsOptionalCertFingerprint() {
        String fp = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99";
        WebDavConfig withPin = new WebDavConfig("https://192.168.1.5/dav/", "u", "p", "/", "k", "Home", "owner", "rid", false, fp);
        PairingPayload payload = WebDavPairingHandler.createPayload("Pixel", withPin);
        assertEquals(fp, payload.data.get("certFingerprint"));
        assertEquals(fp, WebDavPairingHandler.parsePayload(payload).certFingerprint);

        WebDavConfig withoutPin = new WebDavConfig("https://cloud.example.com/dav/", "u", "p", "/", "k", "Home", "owner", "rid", false);
        PairingPayload payloadNoPin = WebDavPairingHandler.createPayload("Pixel", withoutPin);
        assertFalse(payloadNoPin.data.containsKey("certFingerprint"));
        assertNull(WebDavPairingHandler.parsePayload(payloadNoPin).certFingerprint);
    }

    private static X509TrustManager acceptAllTrustManager() {
        return new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) {}
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {}
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
    }

    private static X509TrustManager rejectAllTrustManager() {
        return new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                throw new CertificateException("Untrusted");
            }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                throw new CertificateException("Untrusted self-signed certificate");
            }
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
    }

    private static X509Certificate fakeCert(byte[] encoded, String dn, boolean expired) {
        long now = System.currentTimeMillis();
        Date notBefore = new Date(now - (expired ? 86_400_000L * 10 : 86_400_000L));
        Date notAfter = new Date(now + (expired ? -86_400_000L : 86_400_000L * 365));
        X500Principal principal = new X500Principal(dn);

        return new X509Certificate() {
            @Override public void checkValidity() {}
            @Override public void checkValidity(Date date) {}
            @Override public int getVersion() { return 3; }
            @Override public BigInteger getSerialNumber() { return BigInteger.ONE; }
            @Override public Principal getIssuerDN() { return principal; }
            @Override public X500Principal getIssuerX500Principal() { return principal; }
            @Override public Principal getSubjectDN() { return principal; }
            @Override public X500Principal getSubjectX500Principal() { return principal; }
            @Override public Date getNotBefore() { return notBefore; }
            @Override public Date getNotAfter() { return notAfter; }
            @Override public byte[] getTBSCertificate() { return encoded; }
            @Override public byte[] getSignature() { return new byte[0]; }
            @Override public String getSigAlgName() { return "SHA256withRSA"; }
            @Override public String getSigAlgOID() { return "1.2.840.113549.1.1.11"; }
            @Override public byte[] getSigAlgParams() { return null; }
            @Override public boolean[] getIssuerUniqueID() { return null; }
            @Override public boolean[] getSubjectUniqueID() { return null; }
            @Override public boolean[] getKeyUsage() { return null; }
            @Override public int getBasicConstraints() { return -1; }
            @Override public byte[] getEncoded() throws CertificateEncodingException { return encoded; }
            @Override public void verify(PublicKey key) {}
            @Override public void verify(PublicKey key, String sigProvider) {}
            @Override public String toString() { return dn; }
            @Override public PublicKey getPublicKey() { return null; }
            @Override public boolean hasUnsupportedCriticalExtension() { return false; }
            @Override public Set<String> getCriticalExtensionOIDs() { return null; }
            @Override public Set<String> getNonCriticalExtensionOIDs() { return null; }
            @Override public byte[] getExtensionValue(String oid) { return null; }
        };
    }

    private static SSLSession fakeSession(Certificate[] certs) {
        return new SSLSession() {
            private final Map<String, Object> values = new HashMap<>();
            @Override public byte[] getId() { return new byte[0]; }
            @Override public SSLSessionContext getSessionContext() { return null; }
            @Override public long getCreationTime() { return 0; }
            @Override public long getLastAccessedTime() { return 0; }
            @Override public void invalidate() {}
            @Override public boolean isValid() { return true; }
            @Override public void putValue(String name, Object value) { values.put(name, value); }
            @Override public Object getValue(String name) { return values.get(name); }
            @Override public void removeValue(String name) { values.remove(name); }
            @Override public String[] getValueNames() { return values.keySet().toArray(new String[0]); }
            @Override public Certificate[] getPeerCertificates() { return certs; }
            @Override public Certificate[] getLocalCertificates() { return new Certificate[0]; }
            @Override public javax.security.cert.X509Certificate[] getPeerCertificateChain() { return null; }
            @Override public Principal getPeerPrincipal() { return null; }
            @Override public Principal getLocalPrincipal() { return null; }
            @Override public String getCipherSuite() { return "TLS_AES_128_GCM_SHA256"; }
            @Override public String getProtocol() { return "TLSv1.3"; }
            @Override public String getPeerHost() { return "192.168.1.50"; }
            @Override public int getPeerPort() { return 443; }
            @Override public int getPacketBufferSize() { return 0; }
            @Override public int getApplicationBufferSize() { return 0; }
        };
    }
}
