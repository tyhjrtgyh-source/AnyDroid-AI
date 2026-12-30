package com.anydroid.ai.net;

import android.content.Context;
import java.security.Security;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.conscrypt.Conscrypt;

public final class TlsProvider {
    private static volatile SSLSocketFactory cachedFactory;

    private TlsProvider() {}

    public static void install(Context context) {
        try {
            Security.insertProviderAt(Conscrypt.newProvider(), 1);
        } catch (Throwable ignored) {
        }
        try {
            X509TrustManager tm = CompositeTrustManager.create(context);
            SSLContext sc;
            try {
                sc = SSLContext.getInstance("TLSv1.3", "Conscrypt");
            } catch (Throwable fallback) {
                sc = SSLContext.getInstance("TLS");
            }
            sc.init(null, tm != null ? new TrustManager[]{tm} : null, null);
            cachedFactory = sc.getSocketFactory();
        } catch (Throwable ignored) {
        }
    }

    public static void configureConnection(HttpsURLConnection conn) {
        SSLSocketFactory f = cachedFactory;
        if (f != null) {
            conn.setSSLSocketFactory(f);
        }
    }
}
