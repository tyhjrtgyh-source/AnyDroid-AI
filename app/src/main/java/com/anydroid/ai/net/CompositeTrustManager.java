package com.anydroid.ai.net;

import android.content.Context;
import com.anydroid.ai.R;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Combines the Android system trust store with a ~20KB curated bundle of modern Root CAs
 * (ISRG Root X1/X2, GTS Root R1-R4, DigiCert G2/G3, GlobalSign, Sectigo, Amazon) so older
 * Android 4.4 - 9 devices can verify modern HTTPS LLM endpoints without disabling TLS checks.
 */
public final class CompositeTrustManager implements X509TrustManager {
    private final X509TrustManager systemTm;
    private final X509TrustManager bundledTm;

    private CompositeTrustManager(X509TrustManager systemTm, X509TrustManager bundledTm) {
        this.systemTm = systemTm;
        this.bundledTm = bundledTm;
    }

    public static X509TrustManager create(Context context) {
        X509TrustManager sys = loadTrustManager(null);
        X509TrustManager bundled = null;
        if (context != null) {
            try (InputStream is = context.getResources().openRawResource(R.raw.modern_roots)) {
                CertificateFactory cf = CertificateFactory.getInstance("X.509");
                Collection<? extends Certificate> certs = cf.generateCertificates(is);
                if (certs != null && !certs.isEmpty()) {
                    KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
                    ks.load(null, null);
                    int idx = 0;
                    for (Certificate cert : certs) {
                        ks.setCertificateEntry("modern_" + (idx++), cert);
                    }
                    bundled = loadTrustManager(ks);
                }
            } catch (Throwable ignored) {
            }
        }
        if (sys == null) return bundled;
        if (bundled == null) return sys;
        return new CompositeTrustManager(sys, bundled);
    }

    private static X509TrustManager loadTrustManager(KeyStore ks) {
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(ks);
            for (TrustManager tm : tmf.getTrustManagers()) {
                if (tm instanceof X509TrustManager) {
                    return (X509TrustManager) tm;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        try {
            systemTm.checkClientTrusted(chain, authType);
        } catch (CertificateException e) {
            bundledTm.checkClientTrusted(chain, authType);
        }
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        try {
            systemTm.checkServerTrusted(chain, authType);
        } catch (CertificateException e) {
            bundledTm.checkServerTrusted(chain, authType);
        }
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        List<X509Certificate> all = new ArrayList<>();
        if (systemTm != null && systemTm.getAcceptedIssuers() != null) {
            all.addAll(Arrays.asList(systemTm.getAcceptedIssuers()));
        }
        if (bundledTm != null && bundledTm.getAcceptedIssuers() != null) {
            all.addAll(Arrays.asList(bundledTm.getAcceptedIssuers()));
        }
        return all.toArray(new X509Certificate[0]);
    }
}
