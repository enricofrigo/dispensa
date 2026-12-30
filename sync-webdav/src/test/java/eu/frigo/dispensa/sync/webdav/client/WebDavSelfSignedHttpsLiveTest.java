package eu.frigo.dispensa.sync.webdav.client;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

import okhttp3.Response;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * End-to-end TLS live test using a real local HTTPS MockWebServer and real X.509 self-signed
 * certificates generated via the JDK's keytool. Verifies actual socket handshakes, hostname
 * mismatch fallback when pinned, and MITM/rotation rejection.
 */
public class WebDavSelfSignedHttpsLiveTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    private static class SelfSignedCertFixture {
        final SSLContext sslContext;
        final String sha256Fingerprint;

        SelfSignedCertFixture(SSLContext sslContext, String sha256Fingerprint) {
            this.sslContext = sslContext;
            this.sha256Fingerprint = sha256Fingerprint;
        }
    }

    private SelfSignedCertFixture generateSelfSignedCert(String dname, String alias) throws Exception {
        File keystoreFile = tempFolder.newFile(alias + ".p12");
        if (keystoreFile.exists()) {
            keystoreFile.delete();
        }
        String password = "changeit";
        String keytoolPath = new File(System.getProperty("java.home"), "bin/keytool").getAbsolutePath();

        Process process = new ProcessBuilder(
                keytoolPath,
                "-genkeypair",
                "-alias", alias,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-sigalg", "SHA256withRSA",
                "-validity", "365",
                "-dname", dname,
                "-storetype", "PKCS12",
                "-keystore", keystoreFile.getAbsolutePath(),
                "-storepass", password,
                "-keypass", password
        )
                .redirectErrorStream(true)
                .start();

        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        assertTrue("keytool timed out", finished);
        assertEquals("keytool failed with exit code " + process.exitValue(), 0, process.exitValue());

        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(keystoreFile)) {
            keyStore.load(in, password.toCharArray());
        }

        X509Certificate cert = (X509Certificate) keyStore.getCertificate(alias);
        assertNotNull(cert);
        String fingerprint = WebDavCertInfo.formatSha256(WebDavCertInfo.computeSha256(cert));

        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, password.toCharArray());

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(kmf.getKeyManagers(), null, null);

        return new SelfSignedCertFixture(sslContext, fingerprint);
    }

    @Test
    public void realTlsHandshake_rejectsUnpinned_acceptsPinnedWithHostnameMismatch_rejectsRotatedCert() throws Exception {
        SelfSignedCertFixture serverCert = generateSelfSignedCert("CN=nextcloud.local, O=HomeLab", "nc1");
        SelfSignedCertFixture otherCert = generateSelfSignedCert("CN=nextcloud.local, O=Attacker", "nc2");

        // 1. Real HTTPS server with self-signed CN=nextcloud.local, accessed via 127.0.0.1 (hostname mismatch!)
        try (MockWebServer server = new MockWebServer()) {
            server.useHttps(serverCert.sslContext.getSocketFactory(), false);
            server.start();
            String baseUrl = "https://127.0.0.1:" + server.getPort() + "/";

            // Without pin -> real TLS handshake fails with UntrustedCertificateException carrying exact SHA-256
            WebDavClient unpinnedClient = new WebDavClient(baseUrl, "user", "pass", (String) null);
            try (Response ignored = unpinnedClient.propfind("")) {
                fail("Expected UntrustedCertificateException for unpinned self-signed server");
            } catch (Exception e) {
                UntrustedCertificateException certErr = UntrustedCertificateException.findInCauseChain(e);
                assertNotNull("Expected UntrustedCertificateException in cause chain, got: " + e, certErr);
                assertFalse(certErr.isPinMismatch());
                assertNotNull(certErr.getCertInfo());
                assertEquals(serverCert.sha256Fingerprint, certErr.getCertInfo().sha256Fingerprint);
                assertEquals("127.0.0.1:" + server.getPort(), certErr.getCertInfo().origin);
                assertTrue(certErr.getCertInfo().subject.contains("nextcloud.local"));
            }

            // With exact SHA-256 pin -> real TLS handshake succeeds despite CN=nextcloud.local vs 127.0.0.1
            server.enqueue(new MockResponse().setResponseCode(207).setBody("<multistatus/>"));
            WebDavClient pinnedClient = new WebDavClient(baseUrl, "user", "pass", serverCert.sha256Fingerprint);
            try (Response response = pinnedClient.propfind("")) {
                assertEquals(207, response.code());
            }

            // With a wrong pin (simulating cert rotation or MITM) -> rejected with pinMismatch=true
            WebDavClient wrongPinClient = new WebDavClient(baseUrl, "user", "pass", otherCert.sha256Fingerprint);
            try (Response ignored = wrongPinClient.propfind("")) {
                fail("Expected UntrustedCertificateException for mismatched pin");
            } catch (Exception e) {
                UntrustedCertificateException certErr = UntrustedCertificateException.findInCauseChain(e);
                assertNotNull("Expected UntrustedCertificateException in cause chain, got: " + e, certErr);
                assertTrue(certErr.isPinMismatch());
                assertEquals(serverCert.sha256Fingerprint, certErr.getCertInfo().sha256Fingerprint);
            }
        }
    }
}
