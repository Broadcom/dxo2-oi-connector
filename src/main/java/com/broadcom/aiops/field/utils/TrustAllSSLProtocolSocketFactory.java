package com.broadcom.aiops.field.utils;

import org.apache.commons.httpclient.params.HttpConnectionParams;
import org.apache.commons.httpclient.protocol.SecureProtocolSocketFactory;

import javax.net.ssl.*;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.security.cert.X509Certificate;

public class TrustAllSSLProtocolSocketFactory implements SecureProtocolSocketFactory {

    private SSLContext sslContext = null;

    private SSLContext getSSLContext() {
        if (sslContext == null) {
            try {
                sslContext = SSLContext.getInstance("SSL");
                TrustManager[] trustAllCerts = new TrustManager[]{
                    new X509TrustManager() {
                        public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                        public void checkClientTrusted(X509Certificate[] certs, String authType) { }
                        public void checkServerTrusted(X509Certificate[] certs, String authType) { }
                    }
                };
                sslContext.init(null, trustAllCerts, new java.security.SecureRandom());
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        return sslContext;
    }

    @Override
    public Socket createSocket(String host, int port) throws IOException, UnknownHostException {
        return getSSLContext().getSocketFactory().createSocket(host, port);
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localAddress, int localPort)
            throws IOException, UnknownHostException {
        return getSSLContext().getSocketFactory().createSocket(host, port, localAddress, localPort);
    }

    @Override
    public Socket createSocket(Socket socket, String host, int port, boolean autoClose) throws IOException {
        return getSSLContext().getSocketFactory().createSocket(socket, host, port, autoClose);
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localAddress, int localPort,
                               HttpConnectionParams params) throws IOException, UnknownHostException {
        if (params == null) {
            throw new IllegalArgumentException("Parameters may not be null");
        }
        int timeout = params.getConnectionTimeout();
        SSLSocketFactory socketFactory = getSSLContext().getSocketFactory();

        if (timeout == 0) {
            // No timeout, create socket and bind directly
            return socketFactory.createSocket(host, port, localAddress, localPort);
        } else {
            // Create unconnected socket
            Socket socket = socketFactory.createSocket();
            // Bind to local address and port correctly with InetSocketAddress
            socket.bind(new java.net.InetSocketAddress(localAddress, localPort));
            // Connect with timeout to remote host
            socket.connect(new java.net.InetSocketAddress(host, port), timeout);
            return socket;
        }
    }

}

// Example usage
/*
public class HttpClientTrustAllExample {
    public static void main(String[] args) throws Exception {
        // Register the custom protocol with the TrustAll socket factory
        Protocol easyhttps = new Protocol("https", new TrustAllSSLProtocolSocketFactory(), 443);
        Protocol.registerProtocol("https", easyhttps);

        HttpClient client = new HttpClient();
        HttpMethod method = new GetMethod("https://self-signed.badssl.com/");

        try {
            int status = client.executeMethod(method);
            System.out.println("Response status: " + status);
            System.out.println("Response body:\n" + method.getResponseBodyAsString());
        } finally {
            method.releaseConnection();
        }
    }
}
*/

 
