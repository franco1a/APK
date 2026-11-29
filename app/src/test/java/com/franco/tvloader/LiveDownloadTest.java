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
