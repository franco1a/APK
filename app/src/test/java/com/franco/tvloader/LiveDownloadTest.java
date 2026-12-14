package com.franco.tvloader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.net.InetAddress;
import java.util.List;

/** Pruebas reales contra Internet (en GitHub Actions). Se omiten si no hay red. */
public class LiveDownloadTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final FetchEngine.Progress LOG = new FetchEngine.Progress() {
        @Override public void onName(String name) { System.out.println("  nombre: " + name); }
        @Override public void onProgress(long done, long total, long s) { }
        @Override public void onStatus(String status) { if (status != null) System.out.println("  estado: " + status); }
    };

    private static void needNetwork() {
        try {
            InetAddress.getByName("github.com");
        } catch (Exception e) {
            Assume.assumeNoException(e);
        }
    }

    /** Diagnóstico del código propio 04451 (enlace real del usuario). */
    @Test
    public void codigoPropioDiagnostico() throws Exception {
        needNetwork();
        MyCodes.Lookup l = MyCodes.lookup("04451", tmp.newFolder());
        System.out.println("C04451 lista -> url=" + l.url + " error=" + l.error);
        Assume.assumeTrue(l.url != null);
        okhttp3.OkHttpClient c = HttpCore.noRedirects();
        String url = l.url;
        for (int hop = 0; hop < 10 && url != null; hop++) {
            okhttp3.Request rq = new okhttp3.Request.Builder().url(url).header("User-Agent", HttpCore.UA)
                    .header("Accept", "*/*").build();
            try (okhttp3.Response r = c.newCall(rq).execute()) {
                System.out.println("C04451[" + hop + "] " + r.code() + " " + url + "\n   type=" + r.header("Content-Type")
                        + " len=" + r.header("Content-Length") + " loc=" + r.header("Location")
                        + " cd=" + r.header("Content-Disposition") + " ranges=" + r.header("Accept-Ranges"));
                if (r.code() >= 300 && r.code() < 400) {
                    url = r.request().url().resolve(r.header("Location")).toString();
                    continue;
                }
                if (String.valueOf(r.header("Content-Type")).contains("html")) {
                    String html = r.body().string();
                    System.out.println("   html(" + html.length() + "): " + html.substring(0, Math.min(1500, html.length())).replaceAll("\\s+", " "));
                    System.out.println("   redirect -> " + CodeResolver.findRedirect(html) + " | extractor -> " + LinkExtractor.find(html, url));
                }
                break;
            }
        }
        long t0 = System.currentTimeMillis();
        try {
            File f = new FetchEngine(HttpCore.client()).download(l.url, null, null, null, null, tmp.newFolder(), LOG);
            byte[] head = new byte[16];
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { in.read(head); }
            System.out.println("C04451 descargado " + f.getName() + " " + f.length() + " bytes en "
                    + (System.currentTimeMillis() - t0) + " ms; cabecera=" + new String(head, "ISO-8859-1").replaceAll("[^\\x20-\\x7e]", ".")
                    + " validar=" + FetchEngine.validate(f, f.getName()));
        } catch (Exception e) {
            System.out.println("C04451 error tras " + (System.currentTimeMillis() - t0) + " ms: " + e);
        }
    }

    @Test
    public void mediafireDiagnostico() throws Exception {
        needNetwork();
        okhttp3.OkHttpClient c = HttpCore.noRedirects();
        String url = "https://www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file";
        String ref = null;
        for (int hop = 0; hop < 6 && url != null; hop++) {
            okhttp3.Request.Builder rb = new okhttp3.Request.Builder().url(url).header("User-Agent", HttpCore.UA)
                    .header("Accept", "text/html,application/xhtml+xml,*/*");
            if (ref != null) rb.header("Referer", ref);
            try (okhttp3.Response r = c.newCall(rb.build()).execute()) {
                System.out.println("MF[" + hop + "] " + r.code() + " " + url + "\n   type=" + r.header("Content-Type")
                        + " loc=" + r.header("Location") + " cd=" + r.header("Content-Disposition")
                        + " setcookie=" + r.headers("Set-Cookie").size());
                ref = url;
                if (r.code() >= 300 && r.code() < 400) {
                    url = r.request().url().resolve(r.header("Location")).toString();
                    continue;
                }
                String ct = String.valueOf(r.header("Content-Type"));
                if (!ct.contains("html")) { System.out.println("   -> ARCHIVO"); break; }
                String html = r.body().string();
                java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                        "(?i).{0,120}(downloadButton|download\\d+\\.mediafire|download_repair|scrambled|captcha|cf-chl|Just a moment).{0,220}").matcher(html);
                int n = 0;
                while (m.find() && n++ < 8) System.out.println("   > " + m.group().replaceAll("\\s+", " "));
                java.util.regex.Matcher tags = java.util.regex.Pattern.compile(
                        "(?is)<a\\b[^>]*downloadButton[^>]*>").matcher(html);
                while (tags.find()) System.out.println("   TAG " + tags.group().replaceAll("\\s+", " "));
                String next = LinkExtractor.find(html, url);
                System.out.println("   extractor -> " + next);
                if (next == null || next.equals(url)) break;
                url = next;
            }
        }
    }

    @Test
    public void mediafireDesdeElEnlaceDeLaPagina() throws Exception {
        needNetwork();
        FetchEngine e = new FetchEngine(HttpCore.client());
        File f;
        try {
            f = e.download("https://www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file",
                    null, null, null, null, tmp.getRoot(), LOG);
        } catch (FetchEngine.FetchException ex) {
            // Desde servidores de GitHub, MediaFire suele pedir CAPTCHA: lo correcto es mandarlo al navegador.
            System.out.println("MediaFire pidió verificación humana: " + ex.needsHuman + " / " + ex.getMessage());
            assertTrue("si falla, debe ser por la verificación humana y no por otra cosa", ex.needsHuman);
            Assume.assumeTrue("MediaFire pidió CAPTCHA desde este servidor", false);
            return;
        }
        System.out.println("MediaFire -> " + f.getName() + " " + f.length());
        assertEquals("test-10mb.bin", f.getName());
        assertTrue("debe pesar unos 10 MB", f.length() > 9_000_000);
        assertNull(FetchEngine.validate(f, f.getName()));
    }

    @Test
    public void apkRealCompletoYValido() throws Exception {
        needNetwork();
        File f = new FetchEngine(HttpCore.client()).download("https://f-droid.org/F-Droid.apk",
                null, null, null, null, tmp.getRoot(), LOG);
        System.out.println("F-Droid -> " + f.getName() + " " + f.length());
        assertEquals("F-Droid.apk", f.getName());
        assertNull(FetchEngine.validate(f, f.getName()));
    }

    @Test
    public void dnsSeguroResuelve() throws Exception {
        needNetwork();
        HttpCore.alwaysSecureDns = true;
        try {
            List<InetAddress> r = HttpCore.client().dns().lookup("www.mediafire.com");
            System.out.println("DNS seguro mediafire -> " + r);
            assertTrue(!r.isEmpty());
        } finally {
            HttpCore.alwaysSecureDns = false;
        }
    }
}
