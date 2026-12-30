package com.anydroid.ai.net;

import android.content.Context;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

public final class TlsProvider {
    private static volatile SSLSocketFactory cachedFactory;

    private TlsProvider() {}

    public static void install(Context context) {
        try {
            X509TrustManager tm = CompositeTrustManager.create(context);
            SSLContext sc = SSLContext.getInstance("TLS");
            sc.init(null, tm != null ? new TrustManager[]{tm} : null, null);
            cachedFactory = new Tls12SocketFactory(sc.getSocketFactory());
        } catch (Throwable ignored) {
        }
    }

    public static void configureConnection(HttpsURLConnection conn) {
        SSLSocketFactory f = cachedFactory;
        if (f != null) {
            conn.setSSLSocketFactory(f);
        }
    }

    private static final class Tls12SocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory delegate;

        Tls12SocketFactory(SSLSocketFactory delegate) {
            this.delegate = delegate;
        }

        private Socket enableModernTls(Socket s) {
            if (s instanceof SSLSocket) {
                SSLSocket ssl = (SSLSocket) s;
                try {
                    String[] supported = ssl.getSupportedProtocols();
                    java.util.List<String> enabled = new java.util.ArrayList<>();
                    for (String p : supported) {
                        if ("TLSv1.3".equals(p) || "TLSv1.2".equals(p)) {
                            enabled.add(p);
                        }
                    }
                    if (!enabled.isEmpty()) {
                        ssl.setEnabledProtocols(enabled.toArray(new String[0]));
                    }
                } catch (Throwable ignored) {
                }
            }
            return s;
        }

        @Override public String[] getDefaultCipherSuites() { return delegate.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return delegate.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
            return enableModernTls(delegate.createSocket(s, host, port, autoClose));
        }
        @Override public Socket createSocket(String host, int port) throws IOException {
            return enableModernTls(delegate.createSocket(host, port));
        }
        @Override public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            return enableModernTls(delegate.createSocket(host, port, localHost, localPort));
        }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException {
            return enableModernTls(delegate.createSocket(host, port));
        }
        @Override public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
            return enableModernTls(delegate.createSocket(address, port, localAddress, localPort));
        }
    }
}
