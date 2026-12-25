package compilerxyz.main.langhelp.cluster;

import compilerxyz.main.cluster.Envelope;
import compilerxyz.main.cluster.EnvelopeEv;
import compilerxyz.main.cluster.EnvelopeReq;
import compilerxyz.main.cluster.EnvelopeRes;
import compilerxyz.main.cluster.RequestHello;
import compilerxyz.main.cluster.ResponseOk;
import compilerxyz.main.cluster.ResponseRefused;
import compilerxyz.main.cluster.ResponseRefusedData;
import compilerxyz.main.cluster.Role;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import compilerxyz.prelude.util.TMap;
import compilerxyz.prelude.util.TSet;
import java.io.IOException;
import java.net.SocketException;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;

public final class ClusterServer implements AutoCloseable {
    public record Member(Role role, String name) {}

    public record Peer(String fingerprint, Role role, String name) {}

    public interface Acceptor {
        ClusterHandler acceptorConnected(Peer peer, ClusterConn conn);
    }

    private final SSLServerSocket listener;
    private final Thread thread;

    public static TSet<String> fingerprints(TMap<String, Member> members) {
        var out = new TSet<String>();
        for (var fingerprint : members.keySet()) out.add(fingerprint);
        return out;
    }

    public ClusterServer(ClusterTls tls, TMap<String, Member> members, String host, int port, Acceptor acceptor)
            throws IOException {
        this.listener = tls.tlsListen(host, port);
        this.thread = new Thread(
                () -> {
                    while (true) {
                        SSLSocket socket;
                        try {
                            socket = (SSLSocket) listener.accept();
                        } catch (SocketException e) {
                            return;
                        } catch (IOException e) {
                            System.err.println("cluster: accept failed: " + e.getMessage());
                            continue;
                        }
                        Thread.ofVirtual().start(() -> {
                            ClusterConn conn;
                            try {
                                socket.startHandshake();
                                conn = new ClusterConn(socket);
                            } catch (IOException e) {
                                System.err.println("cluster: handshake failed: " + e.getMessage());
                                try {
                                    socket.close();
                                } catch (IOException closing) {
                                }
                                return;
                            }
                            Result<Peer, String> admitted;
                            long helloId;
                            try {
                                Opt<Envelope> first = conn.connReadEnvelope();
                                if (first.optIsNone()) {
                                    conn.close();
                                    return;
                                }
                                switch (first.optUnwrap()) {
                                    case EnvelopeReq envelope -> {
                                        helloId = envelope.value().id();
                                        admitted = switch (envelope.value().body()) {
                                            case RequestHello request -> {
                                                var member = members.getOpt(conn.connPeer());
                                                if (member.optIsNone()) {
                                                    yield Result.err("unregistered peer " + conn.connPeer());
                                                }
                                                if (request.value().protocol() != ClusterProtocol.VERSION) {
                                                    yield Result.err("protocol version "
                                                            + request.value().protocol() + "; the control node speaks "
                                                            + ClusterProtocol.VERSION);
                                                }
                                                if (request.value().format() != ClusterProtocol.FORMAT) {
                                                    yield Result.err("payload format "
                                                            + request.value().format() + "; the control node uses "
                                                            + ClusterProtocol.FORMAT);
                                                }
                                                if (!request.value()
                                                        .role()
                                                        .equals(member.optUnwrap()
                                                                .role())) {
                                                    yield Result.err("the peer is registered with another role");
                                                }
                                                yield Result.ok(new Peer(
                                                        conn.connPeer(),
                                                        member.optUnwrap().role(),
                                                        member.optUnwrap().name()));
                                            }
                                            default -> Result.err("the first message must be hello");
                                        };
                                    }
                                    case EnvelopeRes envelope -> {
                                        conn.close();
                                        return;
                                    }
                                    case EnvelopeEv envelope -> {
                                        conn.close();
                                        return;
                                    }
                                }
                            } catch (IOException e) {
                                System.err.println("cluster: hello failed: " + e.getMessage());
                                conn.close();
                                return;
                            }
                            switch (admitted) {
                                case Result.Err<Peer, String> result -> {
                                    conn.connWriteResponse(
                                            helloId, new ResponseRefused(new ResponseRefusedData(result.error())));
                                    System.err.println("cluster: refused " + conn.connPeer() + ": " + result.error());
                                    conn.close();
                                }
                                case Result.Ok<Peer, String> result -> {
                                    var handler = acceptor.acceptorConnected(result.value(), conn);
                                    conn.connStart(handler);
                                    conn.connWriteResponse(helloId, new ResponseOk());
                                }
                            }
                        });
                    }
                },
                "cluster-accept");
        thread.setDaemon(true);
        thread.start();
    }

    public int serverPort() {
        return listener.getLocalPort();
    }

    @Override
    public void close() {
        try {
            listener.close();
        } catch (IOException e) {
        }
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
