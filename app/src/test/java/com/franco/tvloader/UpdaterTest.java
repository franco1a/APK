package com.franco.tvloader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdaterTest {
    private static final String RELEASE = "{\"tag_name\":\"v1.1\",\"name\":\"TVLoader 1.1\",\"prerelease\":false,"
            + "\"body\":\"## Novedades\\n- Actualizaciones desde la app\\n- **Más rápida**\\n\\n<!-- versionCode: 29500123 -->\","
            + "\"assets\":[{\"name\":\"TVLoader.apk\",\"size\":170000,"
            + "\"browser_download_url\":\"https://github.com/franco1a/APK/releases/download/v1.1/TVLoader.apk\"}]}";

    @Test
    public void leeLaVersionPublicada() throws Exception {
        Updater.Info i = Updater.parse(RELEASE);
        assertEquals(29500123L, i.code);
        assertEquals("1.1", i.name);
        assertTrue(i.apkUrl.endsWith("/v1.1/TVLoader.apk"));
        assertEquals(170000L, i.size);
        assertEquals("Novedades\n• Actualizaciones desde la app\n• Más rápida", i.notes);
    }

    @Test
    public void ignoraVersionesDePrueba() throws Exception {
        assertNull(Updater.parse(RELEASE.replace("\"prerelease\":false", "\"prerelease\":true")));
    }

    @Test
    public void ignoraSinApk() throws Exception {
        assertNull(Updater.parse(RELEASE.replace("TVLoader.apk\",", "notas.txt\",")));
    }
}
