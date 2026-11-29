package com.franco.tvloader;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.dnsoverhttps.DnsOverHttps;

/**
 * Conexiones de red de la app (sin dependencias de Android, para poder probarlas):
 * - DNS seguro (DNS-over-HTTPS de Cloudflare y Google) cuando el DNS del proveedor falla o
 *   devuelve una dirección falsa (bloqueo por DNS).
 * - Certificados raíz adicionales (Let's Encrypt) para aparatos con Android antiguo.
 * - Cookies compartidas entre redirecciones.
 */
public final class HttpCore {
    private HttpCore() { }

    public static final String UA =
            "Mozilla/5.0 (Linux; Android 12; TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36";

    /** Modo de DNS: automático (sistema y, si falla, DNS seguro) o siempre DNS seguro. */
    public static volatile boolean alwaysSecureDns = false;

    private static volatile List<X509Certificate> extraRoots = Collections.emptyList();
    private static volatile OkHttpClient client;
    private static final Set<String> blockedHosts = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    /** Llamar una vez al iniciar (en Android antiguo, con los certificados raíz adicionales). */
    public static synchronized void init(List<X509Certificate> roots) {
        extraRoots = roots == null ? Collections.emptyList() : new ArrayList<>(roots);
        client = null;
    }

    public static OkHttpClient client() {
        OkHttpClient c = client;
        if (c == null) {
            synchronized (HttpCore.class) {
                if (client == null) client = build();
                c = client;
            }
        }
        return c;
    }

    /** Cliente que no sigue redirecciones (para el servicio de códigos). */
    public static OkHttpClient noRedirects() {
        return client().newBuilder().followRedirects(false).followSslRedirects(false).build();
    }

    private static final Map<String, Boolean> systemOk = new ConcurrentHashMap<>();

    /**
     * ¿Hay que abrir este dominio con DNS seguro? Comprueba una vez el DNS del sistema y,
     * si falla o está bloqueado y el DNS seguro sí lo resuelve, lo recuerda.
     */
    public static boolean needsSecureDns(String host) {
        if (host == null) return false;
        String h = host.toLowerCase();
        if (alwaysSecureDns || blockedHosts.contains(h)) return true;
        Boolean ok = systemOk.get(h);
        if (ok != null) return !ok;
        boolean good;
        try {
            good = !SmartDns.looksBlocked(Dns.SYSTEM.lookup(h));
        } catch (UnknownHostException e) {
            good = false;
        }
        if (!good) {
            try { client().dns().lookup(h); } catch (Exception ignored) { }
            if (blockedHosts.contains(h)) return true;
        }
        systemOk.put(h, true); // o funciona con el DNS normal, o no existe en ningún DNS
        return false;
    }

    /** true si el DNS del sistema no resuelve este dominio (o lo envía a una dirección falsa). */
    public static boolean isBlockedHost(String host) {
        return host != null && blockedHosts.contains(host.toLowerCase());
    }

    private static OkHttpClient build() {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(40, TimeUnit.SECONDS)
                .writeTimeout(40, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .cookieJar(new MemoryCookieJar());
        applyTrust(b);
        OkHttpClient bootstrap = b.build();
        b.dns(new SmartDns(bootstrap));
        return b.build();
    }

    private static void applyTrust(OkHttpClient.Builder b) {
        if (extraRoots.isEmpty()) return;
        try {
            TrustManagerFactory sys = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            sys.init((KeyStore) null);
            X509TrustManager system = firstX509(sys.getTrustManagers());

            KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
            ks.load(null, null);
            int i = 0;
            for (X509Certificate c : extraRoots) ks.setCertificateEntry("extra" + (i++), c);
            TrustManagerFactory extra = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            extra.init(ks);
            X509TrustManager added = firstX509(extra.getTrustManagers());

            X509TrustManager both = new X509TrustManager() {
                @Override public void checkClientTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                    system.checkClientTrusted(chain, auth);
                }

                @Override public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                    try {
                        system.checkServerTrusted(chain, auth);
                    } catch (CertificateException e) {
                        added.checkServerTrusted(chain, auth); // cadena válida hasta un raíz incluido en la app
                    }
                }

                @Override public X509Certificate[] getAcceptedIssuers() {
                    X509Certificate[] s = system.getAcceptedIssuers(), x = added.getAcceptedIssuers();
                    X509Certificate[] all = Arrays.copyOf(s, s.length + x.length);
                    System.arraycopy(x, 0, all, s.length, x.length);
                    return all;
                }
            };
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{both}, null);
            b.sslSocketFactory(ctx.getSocketFactory(), both);
        } catch (Exception ignored) {
            // si algo falla, se usa la configuración del sistema
        }
    }

    private static X509TrustManager firstX509(TrustManager[] tms) {
        for (TrustManager t : tms) if (t instanceof X509TrustManager) return (X509TrustManager) t;
        throw new IllegalStateException("sin X509TrustManager");
    }

    /** DNS del sistema y, si falla o está bloqueado, DNS-over-HTTPS (Cloudflare y luego Google). */
    static final class SmartDns implements Dns {
        private final List<DnsOverHttps> secure = new ArrayList<>();

        SmartDns(OkHttpClient bootstrap) {
            try {
                secure.add(new DnsOverHttps.Builder().client(bootstrap)
                        .url(HttpUrl.get("https://cloudflare-dns.com/dns-query"))
                        .bootstrapDnsHosts(Arrays.asList(InetAddress.getByName("1.1.1.1"), InetAddress.getByName("1.0.0.1")))
                        .includeIPv6(false).build());
                secure.add(new DnsOverHttps.Builder().client(bootstrap)
                        .url(HttpUrl.get("https://dns.google/dns-query"))
                        .bootstrapDnsHosts(Arrays.asList(InetAddress.getByName("8.8.8.8"), InetAddress.getByName("8.8.4.4")))
                        .includeIPv6(false).build());
            } catch (UnknownHostException ignored) { }
        }

        @Override
        public List<InetAddress> lookup(String host) throws UnknownHostException {
            String h = host.toLowerCase();
            if (isLiteral(h) || h.equals("localhost")) return Dns.SYSTEM.lookup(host);
            UnknownHostException failure = null;
            if (!alwaysSecureDns && !blockedHosts.contains(h)) {
                try {
                    List<InetAddress> r = Dns.SYSTEM.lookup(host);
                    if (!looksBlocked(r)) return r;
                } catch (UnknownHostException e) {
                    failure = e;
                }
            }
            for (DnsOverHttps d : secure) {
                try {
                    List<InetAddress> r = d.lookup(host);
                    if (!r.isEmpty() && !looksBlocked(r)) {
                        if (!alwaysSecureDns) blockedHosts.add(h);
                        return r;
                    }
                } catch (Exception ignored) { }
            }
            if (alwaysSecureDns || blockedHosts.contains(h)) return Dns.SYSTEM.lookup(host); // último intento
            throw failure != null ? failure : new UnknownHostException(host);
        }

        /** Respuestas típicas de un bloqueo por DNS: 0.0.0.0 o una dirección local. */
        static boolean looksBlocked(List<InetAddress> addrs) {
            if (addrs.isEmpty()) return true;
            for (InetAddress a : addrs) {
                if (!(a.isAnyLocalAddress() || a.isLoopbackAddress())) return false;
            }
            return true;
        }

        private static boolean isLiteral(String h) {
            return h.matches("^[0-9.]+$") || h.contains(":");
        }
    }

    /** Cookies en memoria compartidas por todas las descargas (necesarias en MediaFire, Drive, etc.). */
    static final class MemoryCookieJar implements CookieJar {
        private final Map<String, List<Cookie>> byHost = new HashMap<>();

        @Override
        public synchronized void saveFromResponse(HttpUrl url, List<Cookie> cookies) {
            for (Cookie c : cookies) {
                List<Cookie> list = byHost.get(c.domain());
                if (list == null) {
                    list = new ArrayList<>();
                    byHost.put(c.domain(), list);
                }
                for (int i = list.size() - 1; i >= 0; i--) {
                    Cookie o = list.get(i);
                    if (o.name().equals(c.name()) && o.path().equals(c.path())) list.remove(i);
                }
                list.add(c);
            }
        }

        @Override
        public synchronized List<Cookie> loadForRequest(HttpUrl url) {
            List<Cookie> out = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (List<Cookie> list : byHost.values()) {
                for (Cookie c : list) if (c.expiresAt() > now && c.matches(url)) out.add(c);
            }
            return out;
        }
    }
}
