package eu.frigo.dispensa.sync.webdav.store;

import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import eu.frigo.dispensa.sync.webdav.client.WebDavClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

@RunWith(RobolectricTestRunner.class)
public class WebDavFolderStoreContractTest {

    private MockWebServer server;
    private final Map<String, byte[]> remoteStorage = new ConcurrentHashMap<>();
    private final java.util.Set<String> remoteFolders = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private WebDavFolderStore folderStore;

    @Before
    public void setup() throws IOException {
        server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath();
                if (path == null) path = "";
                if (path.startsWith("/")) path = path.substring(1);
                String method = request.getMethod();

                if ("HEAD".equals(method)) {
                    if (remoteStorage.containsKey(path)) {
                        return new MockResponse().setResponseCode(200);
                    }
                    return new MockResponse().setResponseCode(404);
                }
                if ("MKCOL".equals(method)) {
                    remoteFolders.add(path.endsWith("/") ? path : path + "/");
                    return new MockResponse().setResponseCode(201);
                }
                if ("PROPFIND".equals(method)) {
                    String folderPath = path.endsWith("/") ? path : path + "/";
                    String depth = request.getHeader("Depth");
                    if ("1".equals(depth)) {
                        StringBuilder sb = new StringBuilder();
                        sb.append("<d:multistatus xmlns:d=\"DAV:\">");
                        sb.append("<d:response><d:href>/").append(folderPath).append("</d:href></d:response>");
                        for (String key : remoteStorage.keySet()) {
                            if (key.startsWith(folderPath)) {
                                String relative = key.substring(folderPath.length());
                                if (!relative.contains("/")) {
                                    sb.append("<d:response><d:href>/").append(key).append("</d:href></d:response>");
                                }
                            }
                        }
                        sb.append("</d:multistatus>");
                        return new MockResponse().setResponseCode(207).setBody(sb.toString());
                    }
                    if (remoteStorage.containsKey(path) || remoteFolders.contains(folderPath) || path.isEmpty()) {
                        return new MockResponse().setResponseCode(207).setBody("<d:multistatus><d:response><d:status>HTTP/1.1 200 OK</d:status></d:response></d:multistatus>");
                    }
                    return new MockResponse().setResponseCode(404);
                }
                if ("PUT".equals(method)) {
                    byte[] body = request.getBody().readByteArray();
                    remoteStorage.put(path, body);
                    return new MockResponse().setResponseCode(200).setHeader("ETag", "\"tag_" + System.currentTimeMillis() + "\"");
                }
                if ("GET".equals(method)) {
                    byte[] data = remoteStorage.get(path);
                    if (data != null) {
                        return new MockResponse().setResponseCode(200).setBody(new okio.Buffer().write(data));
                    }
                    return new MockResponse().setResponseCode(404);
                }
                if ("DELETE".equals(method)) {
                    remoteStorage.remove(path);
                    remoteFolders.remove(path.endsWith("/") ? path : path + "/");
                    return new MockResponse().setResponseCode(204);
                }
                return new MockResponse().setResponseCode(400);
            }
        });
        server.start();

        WebDavClient client = new WebDavClient(server.url("/").toString(), "user", "pass");
        folderStore = new WebDavFolderStore(client);
    }

    @After
    public void teardown() throws IOException {
        if (server != null) {
            server.shutdown();
        }
    }

    @Test
    public void testFolderCreationAndExistence() {
        folderStore.ensureFolder("pantry-webdav-test/events/").blockingAwait();
        Assert.assertTrue(folderStore.exists("pantry-webdav-test/events/").blockingGet());
    }

    @Test
    public void testAtomicWriteAndRead() {
        byte[] data = "{\"version\": 2, \"pantryName\": \"Cucina WebDAV\"}".getBytes(StandardCharsets.UTF_8);
        folderStore.writeAtomic("pantry-webdav-test/manifest.json", data, null).blockingAwait();

        Assert.assertTrue(folderStore.exists("pantry-webdav-test/manifest.json").blockingGet());
        byte[] read = folderStore.read("pantry-webdav-test/manifest.json").blockingGet();
        Assert.assertArrayEquals(data, read);
    }

    @Test
    public void testDeleteFileAndFolder() {
        folderStore.writeAtomic("pantry-webdav-test/snapshots/snap_1.json", "s1".getBytes(StandardCharsets.UTF_8), null).blockingAwait();
        Assert.assertTrue(folderStore.exists("pantry-webdav-test/snapshots/snap_1.json").blockingGet());

        folderStore.deleteFile("pantry-webdav-test/snapshots/snap_1.json").blockingAwait();
        Assert.assertFalse(folderStore.exists("pantry-webdav-test/snapshots/snap_1.json").blockingGet());
    }

    @Test
    public void testListFiles() {
        byte[] data = "{}".getBytes(StandardCharsets.UTF_8);
        folderStore.writeAtomic("pantry-webdav-test/devices/dev1.json", data, null).blockingAwait();
        folderStore.writeAtomic("pantry-webdav-test/devices/dev2.json", data, null).blockingAwait();

        List<String> files = folderStore.listFiles("pantry-webdav-test/devices").blockingGet();
        Assert.assertEquals(2, files.size());
        Assert.assertTrue(files.contains("dev1.json"));
        Assert.assertTrue(files.contains("dev2.json"));
    }

    @Test
    public void testEnsureFolderFailsWhenMkcolReturns405AndFolderDoesNotExist() throws IOException {
        MockWebServer strictServer = new MockWebServer();
        strictServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                if ("PROPFIND".equals(request.getMethod())) {
                    return new MockResponse().setResponseCode(404);
                }
                if ("MKCOL".equals(request.getMethod())) {
                    return new MockResponse().setResponseCode(405);
                }
                return new MockResponse().setResponseCode(400);
            }
        });
        strictServer.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(strictServer.url("/").toString(), "user", "pass"));
            try {
                store.ensureFolder("Dispensa/pantry-123/").blockingAwait();
                Assert.fail("Expected ensureFolder to fail when MKCOL returns 405 and folder does not exist");
            } catch (RuntimeException expected) {
                Assert.assertTrue(expected.getCause() instanceof IOException);
                Assert.assertTrue(expected.getCause().getMessage().contains("405"));
            }
        } finally {
            strictServer.shutdown();
        }
    }

    @Test
    public void testEnsureFolderSucceedsWhenMkcolRequiresTrailingSlash() throws IOException {
        java.util.Set<String> created = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
        MockWebServer slashServer = new MockWebServer();
        slashServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                String normalized = path.startsWith("/") ? path.substring(1) : path;
                if ("PROPFIND".equals(request.getMethod())) {
                    String folderPath = normalized.endsWith("/") ? normalized : normalized + "/";
                    if (created.contains(folderPath)) {
                        return new MockResponse().setResponseCode(207)
                                .setBody("<d:multistatus><d:response><d:status>HTTP/1.1 200 OK</d:status></d:response></d:multistatus>");
                    }
                    return new MockResponse().setResponseCode(404);
                }
                if ("MKCOL".equals(request.getMethod())) {
                    if (!normalized.endsWith("/")) {
                        return new MockResponse().setResponseCode(405);
                    }
                    created.add(normalized);
                    return new MockResponse().setResponseCode(201);
                }
                return new MockResponse().setResponseCode(400);
            }
        });
        slashServer.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(slashServer.url("/").toString(), "user", "pass"));
            store.ensureFolder("Dispensa/pantry-123/").blockingAwait();
            Assert.assertTrue(store.exists("Dispensa/pantry-123/").blockingGet());
        } finally {
            slashServer.shutdown();
        }
    }

    @Test
    public void testEnsureFolderSucceedsWhenMkcol405DueToConcurrentCreation() throws IOException {
        java.util.Set<String> created = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
        MockWebServer raceServer = new MockWebServer();
        raceServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                String normalized = path.startsWith("/") ? path.substring(1) : path;
                String folderPath = normalized.endsWith("/") ? normalized : normalized + "/";
                if ("PROPFIND".equals(request.getMethod())) {
                    if (created.contains(folderPath)) {
                        return new MockResponse().setResponseCode(207)
                                .setBody("<d:multistatus><d:response><d:status>HTTP/1.1 200 OK</d:status></d:response></d:multistatus>");
                    }
                    return new MockResponse().setResponseCode(404);
                }
                if ("MKCOL".equals(request.getMethod())) {
                    // Simulate another client creating the folder concurrently
                    created.add(folderPath);
                    return new MockResponse().setResponseCode(405);
                }
                return new MockResponse().setResponseCode(400);
            }
        });
        raceServer.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(raceServer.url("/").toString(), "user", "pass"));
            store.ensureFolder("Dispensa/pantry-123/").blockingAwait();
            Assert.assertTrue(store.exists("Dispensa/pantry-123/").blockingGet());
        } finally {
            raceServer.shutdown();
        }
    }

    @Test
    public void testEnsureFolderRejectsHtml200OnPropfind() throws IOException {
        MockWebServer htmlServer = new MockWebServer();
        htmlServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return new MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/html; charset=utf-8")
                        .setBody("<html><body>Login</body></html>");
            }
        });
        htmlServer.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(htmlServer.url("/").toString(), "user", "pass"));
            try {
                store.ensureFolder("Dispensa/").blockingAwait();
                Assert.fail("Expected ensureFolder to reject HTML 200 response on PROPFIND");
            } catch (RuntimeException expected) {
                Assert.assertTrue(expected.getCause() instanceof IOException);
                Assert.assertTrue(expected.getCause().getMessage().contains("HTML"));
            }
        } finally {
            htmlServer.shutdown();
        }
    }

    @Test
    public void testWriteAtomicRecoversFrom409ByEnsuringParentFolder() throws IOException {
        Map<String, byte[]> files = new ConcurrentHashMap<>();
        java.util.Set<String> folders = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
        MockWebServer conflictServer = new MockWebServer();
        conflictServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                String method = request.getMethod();
                if ("PROPFIND".equals(method)) {
                    String folderPath = path.endsWith("/") ? path : path + "/";
                    if (folders.contains(folderPath) || files.containsKey(path)) {
                        return new MockResponse().setResponseCode(207)
                                .setBody("<d:multistatus><d:response><d:status>HTTP/1.1 200 OK</d:status></d:response></d:multistatus>");
                    }
                    return new MockResponse().setResponseCode(404);
                }
                if ("MKCOL".equals(method)) {
                    String folderPath = path.endsWith("/") ? path : path + "/";
                    folders.add(folderPath);
                    return new MockResponse().setResponseCode(201);
                }
                if ("PUT".equals(method)) {
                    int lastSlash = path.lastIndexOf('/');
                    if (lastSlash > 0) {
                        String parent = path.substring(0, lastSlash + 1);
                        if (!folders.contains(parent)) {
                            return new MockResponse().setResponseCode(409);
                        }
                    }
                    files.put(path, request.getBody().readByteArray());
                    return new MockResponse().setResponseCode(201);
                }
                if ("GET".equals(method)) {
                    byte[] data = files.get(path);
                    if (data != null) {
                        return new MockResponse().setResponseCode(200).setBody(new okio.Buffer().write(data));
                    }
                    return new MockResponse().setResponseCode(404);
                }
                return new MockResponse().setResponseCode(400);
            }
        });
        conflictServer.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(conflictServer.url("/").toString(), "user", "pass"));
            byte[] payload = "{\"version\":3}".getBytes(StandardCharsets.UTF_8);
            store.writeAtomic("Dispensa/pantry-123/manifest.json", payload, null).blockingAwait();

            Assert.assertTrue(folders.contains("Dispensa/"));
            Assert.assertTrue(folders.contains("Dispensa/pantry-123/"));
            Assert.assertArrayEquals(payload, store.read("Dispensa/pantry-123/manifest.json").blockingGet());
        } finally {
            conflictServer.shutdown();
        }
    }

    @Test
    public void testPropfind207WithMismatchedHrefTreatsResourceAsMissingAndCreatesFolder() throws IOException {
        java.util.Set<String> folders = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
        MockWebServer quirkyServer = new MockWebServer();
        quirkyServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                String method = request.getMethod();
                if ("PROPFIND".equals(method)) {
                    String folderPath = path.endsWith("/") ? path : path + "/";
                    if (folders.contains(folderPath)) {
                        return new MockResponse().setResponseCode(207)
                                .setBody("<d:multistatus><d:response><d:href>/" + folderPath
                                        + "</d:href><d:propstat><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>");
                    }
                    // Simulate server returning 207 for the root share instead of 404
                    return new MockResponse().setResponseCode(207)
                            .setBody("<d:multistatus><d:response><d:href>/public.php/webdav/</d:href><d:propstat><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>");
                }
                if ("MKCOL".equals(method)) {
                    String folderPath = path.endsWith("/") ? path : path + "/";
                    folders.add(folderPath);
                    return new MockResponse().setResponseCode(201);
                }
                return new MockResponse().setResponseCode(400);
            }
        });
        quirkyServer.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(quirkyServer.url("/").toString(), "user", "pass"));
            Assert.assertFalse(store.exists("Dispensa/").blockingGet());
            store.ensureFolder("Dispensa/pantry-123/").blockingAwait();
            Assert.assertTrue(folders.contains("Dispensa/"));
            Assert.assertTrue(folders.contains("Dispensa/pantry-123/"));
            Assert.assertTrue(store.exists("Dispensa/pantry-123/").blockingGet());
        } finally {
            quirkyServer.shutdown();
        }
    }

    @Test
    public void testPropfind207WithEmptyOrHttp2_404TreatsResourceAsMissing() throws IOException {
        MockWebServer http2Server = new MockWebServer();
        http2Server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                if ("PROPFIND".equals(request.getMethod())) {
                    return new MockResponse().setResponseCode(207)
                            .setBody("<d:multistatus><d:response><d:href>/Dispensa/</d:href><d:status>HTTP/2 404 Not Found</d:status></d:response></d:multistatus>");
                }
                return new MockResponse().setResponseCode(404);
            }
        });
        http2Server.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(http2Server.url("/").toString(), "user", "pass"));
            Assert.assertFalse(store.exists("Dispensa/").blockingGet());
        } finally {
            http2Server.shutdown();
        }
    }

    @Test
    public void testNextcloudStreaming207NotFoundAndMkcol201WithHtmlContentType() throws IOException {
        java.util.Set<String> folders = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
        MockWebServer nextcloudServer = new MockWebServer();
        nextcloudServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                String path = request.getPath() != null ? request.getPath() : "";
                if (path.startsWith("/")) path = path.substring(1);
                String method = request.getMethod();
                if ("PROPFIND".equals(method)) {
                    String folderPath = path.endsWith("/") ? path : path + "/";
                    if (folders.contains(folderPath)) {
                        return new MockResponse().setResponseCode(207)
                                .setBody("<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\"><d:response><d:href>/public.php/dav/files/token/"
                                        + folderPath + "</d:href><d:propstat><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>");
                    }
                    // Nextcloud streaming PROPFIND returning HTTP 207 with mid-stream Sabre\DAV\Exception\NotFound
                    return new MockResponse().setResponseCode(207)
                            .setBody("<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\" xmlns:s=\"http://sabredav.org/ns\"<?xml version=\"1.0\" encoding=\"utf-8\"?><d:error xmlns:d=\"DAV:\" xmlns:s=\"http://sabredav.org/ns\"><s:exception>Sabre\\DAV\\Exception\\NotFound</s:exception></d:error>");
                }
                if ("MKCOL".equals(method)) {
                    String folderPath = path.endsWith("/") ? path : path + "/";
                    folders.add(folderPath);
                    // PHP/Nextcloud returns HTTP 201 with default Content-Type: text/html; charset=UTF-8 and empty body
                    return new MockResponse()
                            .setResponseCode(201)
                            .setHeader("Content-Type", "text/html; charset=UTF-8")
                            .setBody("");
                }
                return new MockResponse().setResponseCode(400);
            }
        });
        nextcloudServer.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(nextcloudServer.url("/").toString(), "user", "pass"));
            store.ensureFolder("Dispensa/pantry-123/events/").blockingAwait();
            Assert.assertTrue(store.exists("Dispensa/pantry-123/events/").blockingGet());
        } finally {
            nextcloudServer.shutdown();
        }
    }

    @Test
    public void testGetRequestsIdentityEncodingAndPutNormalizesGzipWeakEtag() throws IOException {
        final String[] capturedAcceptEncoding = new String[1];
        final String[] capturedIfMatch = new String[1];
        MockWebServer etagServer = new MockWebServer();
        etagServer.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                if ("GET".equals(request.getMethod())) {
                    capturedAcceptEncoding[0] = request.getHeader("Accept-Encoding");
                    return new MockResponse()
                            .setResponseCode(200)
                            .setHeader("ETag", "W/\"abc123-gzip\"")
                            .setBody("{\"version\":3}");
                }
                if ("PUT".equals(request.getMethod())) {
                    capturedIfMatch[0] = request.getHeader("If-Match");
                    return new MockResponse().setResponseCode(200);
                }
                return new MockResponse().setResponseCode(400);
            }
        });
        etagServer.start();
        try {
            WebDavFolderStore store = new WebDavFolderStore(
                    new WebDavClient(etagServer.url("/").toString(), "user", "pass"));
            WebDavFolderStore.FileContent content = store.readWithMeta("manifest.json").blockingGet();
            Assert.assertEquals("identity", capturedAcceptEncoding[0]);

            store.writeAtomic("manifest.json", content.data, content.etag).blockingAwait();
            Assert.assertEquals("\"abc123\"", capturedIfMatch[0]);
        } finally {
            etagServer.shutdown();
        }
    }
}
