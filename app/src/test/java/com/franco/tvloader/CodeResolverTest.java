package com.franco.tvloader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class CodeResolverTest {

    @Test
    public void detectaCodigos() {
        assertEquals("12345", CodeResolver.codeOf("12345"));
        assertEquals("250931", CodeResolver.codeOf(" 250931 "));
        assertEquals("98765", CodeResolver.codeOf("aftv.news/98765"));
        assertEquals("4321", CodeResolver.codeOf("https://aftv.news/4321/"));
        assertEquals("28907", CodeResolver.codeOf("https://go.aftvnews.com/28907"));
        assertNull(CodeResolver.codeOf("google.com"));
        assertNull(CodeResolver.codeOf("12"));
        assertNull(CodeResolver.codeOf("http://example.com/123"));
    }

    @Test
    public void ignoraPaginaDeCodigoInvalido() {
        String bad = "<title>AFTVnews URL Shortener</title><script>freestar.debug = "
                + "window.location.search.indexOf('fsdebug') === -1 ? false : true;</script>";
        assertNull(CodeResolver.findRedirect(bad));
    }

    private static String fetch(String url) throws Exception {
        URL u = new URL(url);
        for (int i = 0; i < 10; i++) {
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", Downloader.DEFAULT_UA);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                u = new URL(u, c.getHeaderField("Location"));
                continue;
            }
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
                return out.toString("UTF-8");
            }
        }
        throw new Exception("demasiadas redirecciones");
    }

    /** Prueba real contra el servicio de códigos (se omite si no hay Internet). */
    @Test
    public void resuelveCodigoReal() {
        String html;
        try {
            html = fetch("https://aftv.news/28907");
        } catch (Exception e) {
            Assume.assumeNoException(e);
            return;
        }
        String target = CodeResolver.findRedirect(html);
        System.out.println("28907 -> " + target);
        assertNotNull("No se encontró el destino del código 28907", target);
        assertTrue(target.startsWith("http"));
        assertTrue(!target.contains("aftvnews.com"));
    }

    @Test
    public void codigoInexistenteNoRedirige() {
        String html;
        try {
            html = fetch("https://aftv.news/99999999");
        } catch (Exception e) {
            Assume.assumeNoException(e);
            return;
        }
        assertNull(CodeResolver.findRedirect(html));
    }
}
