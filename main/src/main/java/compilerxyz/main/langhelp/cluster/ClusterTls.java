package compilerxyz.main.langhelp.cluster;

import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

public final class ClusterTls {
    private static final String PROTOCOL = "TLSv1.3";
    private final SSLContext context;

    private static final class TrustPinned implements X509TrustManager {
        private final TSet<String> accepted;

        TrustPinned(TSet<String> accepted) {
            this.accepted = accepted;
        }

        private void check(X509Certificate[] chain) throws CertificateException {
            if (chain.length == 0) throw new CertificateException("no peer certificate");
            var fingerprint = ClusterKeys.fingerprint(chain[0].getPublicKey());
            if (!accepted.contains(fingerprint)) throw new CertificateException("unregistered peer " + fingerprint);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            check(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            check(chain);
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    public ClusterTls(ClusterKeys keys, TSet<String> acceptedPeers) {
        try {
            var store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            var password = new char[0];
            store.setKeyEntry("self", keys.key(), password, new X509Certificate[] {keys.certificate()});
            var keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keyManagers.init(store, password);
            context = SSLContext.getInstance(PROTOCOL);
            context.init(keyManagers.getKeyManagers(), new TrustManager[] {new TrustPinned(acceptedPeers)}, null);
        } catch (GeneralSecurityException | IOException e) {
            throw new IllegalStateException("building the cluster TLS context", e);
        }
    }

    public SSLServerSocket tlsListen(String host, int port) throws IOException {
        var socket = (SSLServerSocket) context.getServerSocketFactory().createServerSocket();
        socket.setEnabledProtocols(new String[] {PROTOCOL});
        socket.setNeedClientAuth(true);
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(host, port));
        return socket;
    }

    public SSLSocket tlsDial(String host, int port) throws IOException {
        var socket = (SSLSocket) context.getSocketFactory().createSocket(host, port);
        socket.setEnabledProtocols(new String[] {PROTOCOL});
        socket.startHandshake();
        return socket;
    }
}
