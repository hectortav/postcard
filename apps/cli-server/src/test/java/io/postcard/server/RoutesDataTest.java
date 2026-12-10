package io.postcard.server;

import io.javalin.Javalin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The data routes, over real HTTP: the file list, uploads and downloads.
 *
 * <p>These handlers were exercised only by the Playwright suite, which runs in a different
 * JVM, so the coverage gate never saw them -- and the guards in them are the ones a
 * receiver on the LAN can reach: the upload cap, the filename check, the download id check
 * and the range handling. Each of those has a refusal path that nothing else reached.
 */
class RoutesDataTest {

    private Server server;
    private Javalin app;
    private String base;
    private Path shared;
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(2))
        .cookieHandler(new java.net.CookieManager())
        .build();

    private void start(java.util.function.Consumer<PostcardOptions> configure) throws Exception {
        shared = Files.createTempDirectory("postcard-data-");
        var opts = new PostcardOptions();
        opts.path = shared;
        configure.accept(opts);
        server = new Server(opts);
        server.init();
        app = server.build();
        app.start("127.0.0.1", 0);
        server.setBindHost("127.0.0.1");
        server.setBindPort(app.port());
        base = "http://127.0.0.1:" + app.port();
    }

    @AfterEach void tearDown() throws Exception {
        if (app != null) app.stop();
        if (shared != null && Files.exists(shared)) {
            try (var walk = Files.walk(shared)) {
                walk.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                    .forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception _) {} });
            }
        }
    }

    private HttpResponse<byte[]> get(String path, String... headers) throws Exception {
        var b = HttpRequest.newBuilder(URI.create(base + path)).GET();
        for (int i = 0; i < headers.length; i += 2) b.header(headers[i], headers[i + 1]);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private String text(HttpResponse<byte[]> r) {
        return new String(r.body(), StandardCharsets.UTF_8);
    }

    /** The id of the only file in the share. */
    private String onlyFileId() throws Exception {
        var m = java.util.regex.Pattern.compile("\"id\":\"([^\"]+)\"").matcher(text(get("/api/files")));
        assertTrue(m.find(), "no file in the list");
        return m.group(1);
    }

    /** A multipart upload, built by hand because the guard under test is in the filename. */
    private HttpResponse<String> upload(String filename, byte[] content) throws Exception {
        String boundary = "----postcard-test-boundary";
        var body = new java.io.ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
            + filename + "\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(content);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        var req = HttpRequest.newBuilder(URI.create(base + "/api/upload"))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        return http.send(req.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test void theSessionEndpointSaysWhatTheDashboardNeeds() throws Exception {
        start(o -> {});
        var r = get("/api/session");
        assertEquals(200, r.statusCode());
        var body = text(r);
        assertTrue(body.contains("\"pinRequired\":false"), body);
        assertTrue(body.contains("\"mode\":\"lan\""), body);
        assertTrue(body.contains("\"pinLength\":4"), body);
        assertTrue(body.contains("\"encrypted\":false"), body);
    }

    @Test void theFileListIsServed() throws Exception {
        start(o -> {});
        Files.writeString(shared.resolve("note.txt"), "hello");
        var r = get("/api/files");
        assertEquals(200, r.statusCode());
        assertTrue(text(r).contains("note.txt"), text(r));
    }

    @Test void anUploadWithoutAFileIsRefused() throws Exception {
        start(o -> {});
        var boundary = "----postcard-test-boundary";
        var req = HttpRequest.newBuilder(URI.create(base + "/api/upload"))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofString("--" + boundary + "--\r\n"));
        var r = http.send(req.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(400, r.statusCode());
        assertTrue(r.body().contains("missing_file"), r.body());
    }

    @Test void aFilenameWithAControlCharacterIsRefused() throws Exception {
        // Jetty refuses a control character in a part header before postcard sees the
        // name, so the request has to be answered as the client's mistake rather than as
        // a server error -- and nothing may be written.
        start(o -> {});
        var r = upload("bad\u0001name.txt", "x".getBytes(StandardCharsets.UTF_8));
        assertEquals(400, r.statusCode());
        assertTrue(r.body().contains("invalid_upload"), r.body());
        assertFalse(text(get("/api/files")).contains("name.txt"), "nothing may be written");
    }

    @Test void anUploadOverTheCapIsRefused() throws Exception {
        // The cap is checked before anything reaches disk, not after.
        start(o -> o.maxUploadMiB = 1L);
        var r = upload("big.bin", new byte[2 * 1024 * 1024]);
        assertEquals(413, r.statusCode());
        assertTrue(r.body().contains("upload_too_large"), r.body());
    }

    @Test void anUploadIsAcceptedAndCanBeDownloaded() throws Exception {
        start(o -> {});
        var r = upload("greeting.txt", "the bytes".getBytes(StandardCharsets.UTF_8));
        assertEquals(200, r.statusCode(), r.body());
        assertTrue(r.body().contains("\"id\""), r.body());
        assertTrue(text(get("/api/files")).contains("greeting.txt"), "the file should be in the list");

        var d = get("/api/download/" + onlyFileId());
        assertEquals(200, d.statusCode());
        assertEquals("the bytes", text(d));
    }

    @Test void aMalformedDownloadIdIsRefused() throws Exception {
        start(o -> {});
        Files.writeString(shared.resolve("note.txt"), "hello");
        var r = get("/api/download/short");
        assertEquals(400, r.statusCode());
    }

    @Test void anUnknownDownloadIdIsNotFound() throws Exception {
        start(o -> {});
        var r = get("/api/download/abcdefghijklmnop");
        assertEquals(404, r.statusCode());
    }

    @Test void anUnsatisfiableRangeIsRefused() throws Exception {
        start(o -> {});
        Files.writeString(shared.resolve("note.txt"), "hello");
        var r = get("/api/download/" + onlyFileId(), "Range", "bytes=9999-10000");
        assertEquals(416, r.statusCode());
        assertEquals("bytes */5", r.headers().firstValue("Content-Range").orElse(""));
    }

    @Test void aStaleIfRangeGetsTheWholeFile() throws Exception {
        // The ETag does not match, so the range is ignored and the whole file is sent
        // again: a stale If-Range must not produce a partial answer to a changed file.
        start(o -> {});
        Files.writeString(shared.resolve("note.txt"), "hello");
        var r = get("/api/download/" + onlyFileId(), "Range", "bytes=0-1", "If-Range", "\"stale\"");
        assertEquals(200, r.statusCode());
        assertEquals("hello", text(r));
    }

    @Test void theClipboardIsServed() throws Exception {
        start(o -> {});
        server.setClipboard("copied text");
        var r = get("/api/clipboard");
        assertEquals(200, r.statusCode());
        assertTrue(text(r).contains("copied text"), text(r));
    }
}
