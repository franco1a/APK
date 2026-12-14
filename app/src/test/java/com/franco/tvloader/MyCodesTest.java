package com.franco.tvloader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.nio.file.Files;

public class MyCodesTest {

    private static final String JSON = "{\n  \"codes\": {\n"
            + "    \"04827\": {\"url\": \"https://www.mediafire.com/file/abc/app.apk/file\", \"name\": \"Mi app\"},\n"
            + "    \"0777\": \"https://example.com/página\",\n"
            + "    \"0999\": {\"url\": \"  \"}\n  }\n}\n";

    @Test
    public void reconoceCodigosPropios() {
        assertTrue(MyCodes.isOwn("04827"));
        assertTrue(MyCodes.isOwn("0777"));
        assertFalse(MyCodes.isOwn("28907"));
        assertFalse(MyCodes.isOwn("012"));
        assertFalse(MyCodes.isOwn(null));
    }

    @Test
    public void buscaEnLaLista() {
        assertEquals("https://www.mediafire.com/file/abc/app.apk/file", MyCodes.find(JSON, "04827"));
        assertEquals("https://example.com/página", MyCodes.find(JSON, "0777"));
        assertNull(MyCodes.find(JSON, "0999"));
        assertNull(MyCodes.find(JSON, "01111"));
        assertNull(MyCodes.find("<html>no es json</html>", "04827"));
        assertNull(MyCodes.find("{}", "04827"));
    }

    @Test
    public void enlaceCortoDelAcortador() {
        assertEquals("04827", CodeResolver.codeOf("https://franco1a.github.io/APK/?c=04827"));
        assertEquals("04827", CodeResolver.codeOf("franco1a.github.io/APK?c=04827"));
        assertEquals("04827", CodeResolver.codeOf("04827"));
        assertNull(CodeResolver.codeOf("https://franco1a.github.io/APK/"));
    }

    /** Lee la lista real publicada en GitHub (necesita Internet). */
    @Test
    public void leeLaListaPublicada() throws Exception {
        File dir = Files.createTempDirectory("mycodes").toFile();
        MyCodes.Lookup r = MyCodes.lookup("0000000001", dir);
        System.out.println("Lista de códigos: url=" + r.url + " error=" + r.error);
        Assume.assumeTrue("sin red", r.error == null || r.error.contains("no existe"));
        assertNull(r.url);
        assertNotNull(r.error);
    }
}
