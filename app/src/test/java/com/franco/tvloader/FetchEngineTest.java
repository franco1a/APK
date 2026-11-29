package com.franco.tvloader;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import okio.Buffer;

/** Casos difíciles simulados con un servidor local. */
public class FetchEngineTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private MockWebServer server;
    private FetchEngine engine;

    private static final FetchEngine.Progress QUIET = new FetchEngine.Progress() {
        @Override public void onName(String name) { }
        @Override public void onProgress(long done, long total, long s) { }
        @Override public void onStatus(String status) { }
    };

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        engine = new FetchEngine(new OkHttpClient());
        engine.baseDelayMs = 5;
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    private static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        new Random(7).nextBytes(b);
        return b;
    }

    private static byte[] zip() throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bo)) {
            z.putNextEntry(new ZipEntry("AndroidManifest.xml"));
            z.write(randomBytes(200_000));
            z.closeEntry();
        }
        return bo.toByteArray();
    }

    @Test
    public void continuaDondeSeCortoLaConexion() throws Exception {
        byte[] data = randomBytes(600_000);
        File out;
        // Respondemos al segundo intento según el Range pedido
        server.setDispatcher(new okhttp3.mockwebserver.Dispatcher() {
            boolean first = true;
            @Override public MockResponse dispatch(RecordedRequest req) {
                if (first) {
                    first = false;
                    return new MockResponse().setBody(new Buffer().write(data)).setHeader("Content-Type", "application/octet-stream")
                            .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY);
                }
                String range = req.getHeader("Range");
                int from = range == null ? 0 : Integer.parseInt(range.replaceAll("\\D+(\\d+)-.*", "$1"));
                byte[] rest = java.util.Arrays.copyOfRange(data, from, data.length);
                return new MockResponse().setResponseCode(range == null ? 200 : 206)
                        .setHeader("Content-Type", "application/octet-stream")
                        .setHeader("Content-Range", "bytes " + from + "-" + (data.length - 1) + "/" + data.length)
                        .setBody(new Buffer().write(rest));
            }
        });
        out = engine.download(server.url("/f/datos.bin").toString(), null, null, null, null, tmp.getRoot(), QUIET);
        assertArrayEquals(data, Files.readAllBytes(out.toPath()));
        server.takeRequest();
        RecordedRequest second = server.takeRequest();
        assertTrue("debe pedir continuar", second.getHeader("Range") != null && !second.getHeader("Range").equals("bytes=0-"));
    }

    @Test
    public void reintentaSiElServidorFallaTemporalmente() throws Exception {
        byte[] data = zip();
        server.enqueue(new MockResponse().setResponseCode(503));
        server.enqueue(new MockResponse().setResponseCode(502));
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/vnd.android.package-archive")
                .setBody(new Buffer().write(data)));
        File out = engine.download(server.url("/app").toString(), null, null, null, null, tmp.getRoot(), QUIET);
        assertEquals("app.apk", out.getName());
        assertArrayEquals(data, Files.readAllBytes(out.toPath()));
    }

    @Test
    public void siguePaginaDeDescargaHastaElArchivo() throws Exception {
        byte[] data = zip();
        String direct = server.url("/cdn/MiApp.apk").toString();
        server.enqueue(new MockResponse().setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody("<html><a id=\"downloadButton\" href=\"" + direct + "\">Download</a></html>"));
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/octet-stream")
                .setBody(new Buffer().write(data)));
        File out = engine.download(server.url("/file/x/MiApp.apk/file").toString(), null, null, null, null, tmp.getRoot(), QUIET);
        assertEquals("MiApp.apk", out.getName());
        assertArrayEquals(data, Files.readAllBytes(out.toPath()));
    }

    @Test
    public void paginaSinEnlaceDaErrorClaroYNoGuardaBasura() throws Exception {
        server.enqueue(new MockResponse().setHeader("Content-Type", "text/html").setBody("<html><p>Hola</p></html>"));
        try {
            engine.download(server.url("/app.apk").toString(), null, null, null, null, tmp.getRoot(), QUIET);
            fail();
        } catch (FetchEngine.FetchException e) {
            assertTrue(e.isWebPage);
        }
        assertEquals(0, tmp.getRoot().listFiles().length);
    }

    @Test
    public void apkDanadoSeDetectaYSeReintenta() throws Exception {
        byte[] good = zip();
        byte[] broken = java.util.Arrays.copyOf(good, good.length / 2); // cortado: sin final de ZIP
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/octet-stream").setBody(new Buffer().write(broken)));
        server.enqueue(new MockResponse().setHeader("Content-Type", "application/octet-stream").setBody(new Buffer().write(good)));
        File out = engine.download(server.url("/x/app.apk").toString(), null, null, null, null, tmp.getRoot(), QUIET);
        assertArrayEquals(good, Files.readAllBytes(out.toPath()));
    }

    @Test
    public void captchaPideNavegador() throws Exception {
        server.enqueue(new MockResponse().setHeader("Content-Type", "text/html")
                .setBody("<html><div class=\"g-recaptcha\" data-sitekey=\"x\"></div></html>"));
        try {
            engine.download(server.url("/file/k/app.apk/file").toString(), null, null, null, null, tmp.getRoot(), QUIET);
            fail();
        } catch (FetchEngine.FetchException e) {
            assertTrue(e.needsHuman);
        }
    }

    @Test
    public void nombreDesdeContentDisposition() throws Exception {
        server.enqueue(new MockResponse().setHeader("Content-Disposition", "attachment; filename*=UTF-8''Mi%20Archivo%20%C3%B1.zip")
                .setHeader("Content-Type", "application/zip").setBody(new Buffer().write(zip())));
        File out = engine.download(server.url("/download?id=9").toString(), null, null, null, null, tmp.getRoot(), QUIET);
        assertEquals("Mi Archivo ñ.zip", out.getName());
    }
}
