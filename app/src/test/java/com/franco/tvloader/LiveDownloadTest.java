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
        okhttp3.Request req = new okhttp3.Request.Builder()
                .url("https://www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file")
                .header("User-Agent", HttpCore.UA).build();
        try (okhttp3.Response r = HttpCore.client().newCall(req).execute()) {
            String html = r.body().string();
            System.out.println("MF code=" + r.code() + " url=" + r.request().url() + " len=" + html.length()
                    + " type=" + r.header("Content-Type"));
            java.util.regex.Matcher t = java.util.regex.Pattern.compile("<title>([^<]*)").matcher(html);
            if (t.find()) System.out.println("MF title=" + t.group(1));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "(?i).{0,160}(downloadButton|download\\d*\\.mediafire|scrambled|aria-label=\"Download).{0,260}").matcher(html);
            int n = 0;
            while (m.find() && n++ < 12) System.out.println("MF> " + m.group().replaceAll("\\s+", " "));
        }
    }

    @Test
    public void mediafireDesdeElEnlaceDeLaPagina() throws Exception {
        needNetwork();
        FetchEngine e = new FetchEngine(HttpCore.client());
        File f = e.download(
                "https://www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file",
                null, null, null, null, tmp.getRoot(), LOG);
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
