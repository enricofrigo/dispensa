package eu.frigo.dispensa.sync.webdav.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.Collections;

import okhttp3.Dns;
import okhttp3.Response;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

public class WebDavUrlPolicyTest {

    @Test
    public void httpsIsAlwaysAllowed() {
        assertEquals(WebDavUrlPolicy.ValidationResult.ALLOWED,
                WebDavUrlPolicy.validate("https://nextcloud.example.com/remote.php/dav/files/user/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.ALLOWED,
                WebDavUrlPolicy.validate("https://8.8.8.8/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.ALLOWED,
                WebDavUrlPolicy.validate("https://[2001:4860:4860::8888]/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.ALLOWED,
                WebDavUrlPolicy.validate("https://10.0.0.5:8443/dav/"));
    }

    @Test
    public void httpAllowedForPrivateIpv4Addresses() {
        // 10.0.0.0/8 (RFC 1918)
        assertTrue(WebDavUrlPolicy.isAllowed("http://10.0.0.1/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://10.123.45.67:8080/webdav"));
        // 172.16.0.0/12 (RFC 1918)
        assertTrue(WebDavUrlPolicy.isAllowed("http://172.16.0.1/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://172.31.255.254:5005/dav/"));
        // 192.168.0.0/16 (RFC 1918)
        assertTrue(WebDavUrlPolicy.isAllowed("http://192.168.1.100:8080/dav/"));
        // Loopback & link-local
        assertTrue(WebDavUrlPolicy.isAllowed("http://127.0.0.1:8080/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://169.254.1.10/dav/"));
    }

    @Test
    public void httpAllowedForLocalIpv6Addresses() {
        assertTrue(WebDavUrlPolicy.isAllowed("http://[::1]:8080/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://[fe80::1]/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://[fc00::1]/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://[fd12:3456:789a::1]:8080/dav/"));
    }

    @Test
    public void httpAllowedForLocalHostnames() {
        assertTrue(WebDavUrlPolicy.isAllowed("http://localhost:8080/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://nas.local/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://nas.local.:8080/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://my-server.lan/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://webdav.home.arpa/dav/"));
        assertTrue(WebDavUrlPolicy.isAllowed("http://raspberrypi:8080/dav/"));
    }

    @Test
    public void httpBlockedForPublicAddressesAndDomains() {
        assertEquals(WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST,
                WebDavUrlPolicy.validate("http://example.com/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST,
                WebDavUrlPolicy.validate("http://nextcloud.my-domain.org/remote.php/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST,
                WebDavUrlPolicy.validate("http://8.8.8.8/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST,
                WebDavUrlPolicy.validate("http://172.15.255.255/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST,
                WebDavUrlPolicy.validate("http://172.32.0.1/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST,
                WebDavUrlPolicy.validate("http://192.169.1.1/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.CLEARTEXT_NOT_ALLOWED_FOR_PUBLIC_HOST,
                WebDavUrlPolicy.validate("http://[2001:4860:4860::8888]/dav/"));
        assertFalse(WebDavUrlPolicy.isAllowed("http://local.example.com/dav/"));
    }

    @Test
    public void invalidUrlsAreRejected() {
        assertEquals(WebDavUrlPolicy.ValidationResult.INVALID_URL, WebDavUrlPolicy.validate((String) null));
        assertEquals(WebDavUrlPolicy.ValidationResult.INVALID_URL, WebDavUrlPolicy.validate(""));
        assertEquals(WebDavUrlPolicy.ValidationResult.INVALID_URL, WebDavUrlPolicy.validate("   "));
        assertEquals(WebDavUrlPolicy.ValidationResult.INVALID_URL, WebDavUrlPolicy.validate("ftp://10.0.0.1/dav/"));
        assertEquals(WebDavUrlPolicy.ValidationResult.INVALID_URL, WebDavUrlPolicy.validate("not-a-url"));
    }

    @Test
    public void webDavClientAllowsLocalHttpRequest() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(207).setBody("<multistatus/>"));
            server.start();

            WebDavClient client = new WebDavClient(server.url("/dav/").toString(), "user", "pass");
            try (Response response = client.propfind("")) {
                assertEquals(207, response.code());
            }
        }
    }

    @Test
    public void webDavClientBlocksPublicHttpRequest() {
        WebDavClient client = new WebDavClient("http://example.com/dav/", "user", "pass");
        try {
            client.propfind("");
            fail("Expected IOException for public cleartext HTTP URL");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("local network"));
        }
    }

    @Test
    public void webDavClientBlocksRedirectFromLocalHttpToPublicHttp() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse()
                    .setResponseCode(302)
                    .addHeader("Location", "http://example.com/stolen"));
            server.start();

            WebDavClient client = new WebDavClient(server.url("/dav/").toString(), "user", "pass");
            try {
                client.get("test.json");
                fail("Expected IOException when local HTTP redirects to public HTTP");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("local network")
                        || expected.getMessage().contains("non-local"));
            }
        }
    }

    @Test
    public void webDavClientPrefersLocalAddressForDualStackLocalHostname() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(200).setBody("ok"));
            server.start();

            InetAddress publicIpv6 = InetAddress.getByName("2001:4860:4860::8888");
            InetAddress localLoopback = InetAddress.getByName("127.0.0.1");
            Dns dualStackDns = hostname -> Arrays.asList(publicIpv6, localLoopback);

            String url = "http://nas.local:" + server.getPort() + "/dav/";
            WebDavClient client = new WebDavClient(url, "user", "pass", dualStackDns);
            try (Response response = client.get("file.json")) {
                assertEquals(200, response.code());
            }
        }
    }

    @Test
    public void webDavClientBlocksLocalHostnameResolvingOnlyToPublicIp() throws Exception {
        InetAddress publicIpv4 = InetAddress.getByName("93.184.216.34");
        Dns maliciousDns = hostname -> Collections.singletonList(publicIpv4);

        WebDavClient client = new WebDavClient("http://nas.local:8080/dav/", "user", "pass", maliciousDns);
        try {
            client.get("file.json");
            fail("Expected IOException when local hostname resolves only to a public IP");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("did not resolve to a local address"));
        }
    }
}
