package com.franco.tvloader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class LinkExtractorTest {
    @Test
    public void mediafireBotonNormal() {
        String html = "<div><a class=\"input popsok\" aria-label=\"Download file\" "
                + "href=\"https://download2391.mediafire.com/abc/ipnyzofjcwri357/test-10mb.bin\" id=\"downloadButton\">Download (10MB)</a></div>";
        assertEquals("https://download2391.mediafire.com/abc/ipnyzofjcwri357/test-10mb.bin",
                LinkExtractor.find(html, "https://www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file"));
    }

    @Test
    public void mediafireBotonSinProtocolo() {
        // Formato real de MediaFire (noviembre 2026)
        String html = " <a class=\"input popsok\" aria-label=\"Download file\" "
                + "href=\"//www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file?dkey=7e31jzog1je&amp;r=1838\"\n"
                + " id=\"downloadButton\" rel=\"nofollow\">";
        assertEquals("https://www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file?dkey=7e31jzog1je&r=1838",
                LinkExtractor.find(html, "https://www.mediafire.com/file/ipnyzofjcwri357/test-10mb.bin/file"));
    }

    @Test
    public void mediafireEnlaceCodificado() {
        String url = "https://download1500.mediafire.com/xyz/app.apk";
        String b64 = okio.ByteString.encodeUtf8(url).base64();
        String html = "<a id=\"downloadButton\" class=\"input popsok\" href=\"javascript:void(0)\" data-scrambled-url=\"" + b64 + "\">Download</a>";
        assertEquals(url, LinkExtractor.find(html, "https://www.mediafire.com/file/x/app.apk/file"));
    }

    @Test
    public void googleDriveAvisoDeVirus() {
        String html = "<form id=\"download-form\" action=\"https://drive.usercontent.google.com/download\" method=\"get\">"
                + "<input type=\"submit\" value=\"Download anyway\"/>"
                + "<input type=\"hidden\" name=\"id\" value=\"ABC\"><input type=\"hidden\" name=\"export\" value=\"download\">"
                + "<input type=\"hidden\" name=\"confirm\" value=\"t\"><input type=\"hidden\" name=\"uuid\" value=\"u-1\"></form>";
        assertEquals("https://drive.usercontent.google.com/download?id=ABC&export=download&confirm=t&uuid=u-1",
                LinkExtractor.find(html, "https://drive.usercontent.google.com/download?id=ABC&export=download"));
    }

    @Test
    public void metaRefresh() {
        assertEquals("https://ejemplo.com/files/app.apk", LinkExtractor.find(
                "<meta http-equiv=\"refresh\" content=\"3;url=/files/app.apk\">", "https://ejemplo.com/descargar"));
    }

    @Test
    public void paginaGenericaConUnArchivo() {
        String html = "<p>Tu descarga empezará pronto.</p><a href=\"/blog\">Blog</a>"
                + "<a href=\"https://cdn.ejemplo.com/v2/MiApp-2.1.apk\">aquí</a>";
        assertEquals("https://cdn.ejemplo.com/v2/MiApp-2.1.apk", LinkExtractor.find(html, "https://ejemplo.com/app"));
    }

    @Test
    public void botonConMayorQueDentroDeAtributo() {
        String html = "<a data-tip=\"a > b\" class=\"input popsok\" href=\"//www.mediafire.com/file/k/x.apk/file?dkey=z\" id=\"downloadButton\">";
        assertEquals("https://www.mediafire.com/file/k/x.apk/file?dkey=z",
                LinkExtractor.find(html, "https://www.mediafire.com/file/k/x.apk/file"));
    }

    @Test
    public void detectaCaptcha() {
        org.junit.Assert.assertTrue(LinkExtractor.isChallenge("<script>const mfRecaptchaBus = new EventTarget();</script>"));
        org.junit.Assert.assertTrue(LinkExtractor.isChallenge("<html><head><title>Just a moment...</title>"));
        org.junit.Assert.assertFalse(LinkExtractor.isChallenge("<html><a id=\"downloadButton\" href=\"https://x/y.apk\">"));
    }

    @Test
    public void paginaSinArchivo() {
        assertNull(LinkExtractor.find("<html><a href=\"/a\">a</a><a href=\"/b.html\">b</a></html>", "https://ejemplo.com/"));
    }
}
