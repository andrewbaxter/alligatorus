package compilerxyz.main.langhelp.cluster;

import com.fasterxml.jackson.core.JsonProcessingException;
import compilerxyz.main.cluster.Envelope;
import compilerxyz.main.cluster.EnvelopeCodec;
import compilerxyz.main.cluster.EnvelopeEv;
import compilerxyz.main.cluster.EnvelopeReq;
import compilerxyz.main.cluster.EnvelopeReqData;
import compilerxyz.main.cluster.EnvelopeRes;
import compilerxyz.main.cluster.EnvelopeResData;
import compilerxyz.main.cluster.Event;
import compilerxyz.main.cluster.Request;
import compilerxyz.main.cluster.RequestHello;
import compilerxyz.main.cluster.RequestHelloData;
import compilerxyz.main.cluster.Response;
import compilerxyz.main.cluster.ResponseFailed;
import compilerxyz.main.cluster.ResponseFailedData;
import compilerxyz.main.cluster.ResponseOk;
import compilerxyz.main.cluster.ResponseRefused;
import compilerxyz.main.cluster.Role;
import compilerxyz.prelude.util.Opt;
import compilerxyz.prelude.util.Result;
import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSocket;

public final class ClusterConn implements AutoCloseable {
    private final Closeable socket;
    private final String peer;
    private final BufferedReader in;
    private final PrintWriter out;
    private final AtomicLong nextId = new AtomicLong(1);
    private final ConcurrentHashMap<Long, CompletableFuture<Response>> pending = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private volatile boolean closed;

    ClusterConn(SSLSocket socket) throws IOException {
        this.socket = socket;
        try {
            this.peer = ClusterKeys.fingerprint(
                    socket.getSession().getPeerCertificates()[0].getPublicKey());
        } catch (SSLPeerUnverifiedException e) {
            throw new IOException("peer sent no certificate", e);
        }
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new PrintWriter(socket.getOutputStream(), false, StandardCharsets.UTF_8);
    }

    private ClusterConn(String peer, InputStream in, OutputStream out, Closeable closing) {
        this.socket = closing;
        this.peer = peer;
        this.in = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        this.out = new PrintWriter(out, false, StandardCharsets.UTF_8);
    }

    public static ClusterConn overStreams(String peer, InputStream in, OutputStream out, Closeable closing) {
        return new ClusterConn(peer, in, out, closing);
    }

    public static Result<ClusterConn, String> dial(
            ClusterTls tls, String host, int port, Role role, String name, ClusterHandler handler) {
        return dialVersions(tls, host, port, role, name, ClusterProtocol.VERSION, ClusterProtocol.FORMAT, handler);
    }

    public static Result<ClusterConn, String> dialVersions(
            ClusterTls tls,
            String host,
            int port,
            Role role,
            String name,
            long protocol,
            long format,
            ClusterHandler handler) {
        ClusterConn conn;
        try {
            conn = new ClusterConn(tls.tlsDial(host, port));
        } catch (IOException e) {
            return Result.err("cannot connect to " + host + ":" + port + ": " + e.getMessage());
        }
        conn.connStart(handler);
        Response answer;
        try {
            answer = conn.connRequest(new RequestHello(new RequestHelloData(format, name, protocol, role)));
        } catch (ClusterDisconnected e) {
            conn.close();
            return Result.err("the control node closed the connection during hello: " + e.getMessage());
        }
        return switch (answer) {
            case ResponseOk response -> Result.ok(conn);
            case ResponseRefused response -> {
                conn.close();
                yield Result.err("the control node refused the connection: "
                        + response.value().reason());
            }
            default -> {
                conn.close();
                yield Result.err("the control node answered hello with " + answer);
            }
        };
    }

    public String connPeer() {
        return peer;
    }

    public boolean connIsClosed() {
        return closed;
    }

    Opt<Envelope> connReadEnvelope() throws IOException {
        while (true) {
            var line = in.readLine();
            if (line == null) return Opt.none();
            if (line.isBlank()) continue;
            try {
                return Opt.some(EnvelopeCodec.deserialize(line));
            } catch (JsonProcessingException | IllegalArgumentException e) {
                throw new IOException("unreadable cluster message: " + e.getMessage(), e);
            }
        }
    }

    private void write(Envelope envelope) {
        String line;
        try {
            line = EnvelopeCodec.serialize(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("encoding a cluster message", e);
        }
        synchronized (out) {
            out.println(line);
            out.flush();
        }
    }

    void connWriteResponse(long id, Response response) {
        write(new EnvelopeRes(new EnvelopeResData(response, id)));
    }

    public void connStart(ClusterHandler handler) {
        var reader = new Thread(
                () -> {
                    String reason;
                    try {
                        while (true) {
                            var envelope = connReadEnvelope();
                            if (envelope.optIsNone()) {
                                reason = "the peer closed the connection";
                                break;
                            }
                            switch (envelope.optUnwrap()) {
                                case EnvelopeReq envelopeVariant -> {
                                    var request = envelopeVariant.value();
                                    executor.submit(() -> {
                                        Response response;
                                        try {
                                            response = handler.clusterHandlerRequest(request.body());
                                        } catch (RuntimeException e) {
                                            response = new ResponseFailed(
                                                    new ResponseFailedData("the handler failed: " + e.getMessage()));
                                        }
                                        if (!closed) connWriteResponse(request.id(), response);
                                    });
                                }
                                case EnvelopeRes envelopeVariant -> {
                                    var future = pending.remove(
                                            envelopeVariant.value().id());
                                    if (future == null) {
                                        throw new IOException("response to an unknown request "
                                                + envelopeVariant.value().id());
                                    }
                                    future.complete(envelopeVariant.value().body());
                                }
                                case EnvelopeEv envelopeVariant ->
                                    executor.submit(() -> handler.clusterHandlerEvent(envelopeVariant.value()));
                            }
                        }
                    } catch (IOException e) {
                        reason = closed
                                ? "the connection was closed"
                                : "reading from the peer failed: " + e.getMessage();
                    }
                    closed = true;
                    for (var entry : pending.entrySet()) {
                        entry.getValue().completeExceptionally(new ClusterDisconnected(reason));
                    }
                    pending.clear();
                    executor.submit(handler::clusterHandlerClosed);
                    executor.shutdown();
                    try {
                        socket.close();
                    } catch (IOException e) {
                    }
                },
                "cluster-conn-" + peer.substring(0, Math.min(8, peer.length())));
        reader.setDaemon(true);
        reader.start();
    }

    public Response connRequest(Request request) {
        if (closed) throw new ClusterDisconnected("the connection is closed");
        var id = nextId.getAndIncrement();
        var future = new CompletableFuture<Response>();
        pending.put(id, future);
        if (closed) {
            pending.remove(id);
            throw new ClusterDisconnected("the connection is closed");
        }
        write(new EnvelopeReq(new EnvelopeReqData(request, id)));
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ClusterDisconnected("interrupted while waiting for an answer");
        } catch (ExecutionException e) {
            throw new ClusterDisconnected("the connection ended before the answer: " + e.getCause());
        }
    }

    public void connEvent(Event event) {
        if (closed) throw new ClusterDisconnected("the connection is closed");
        write(new EnvelopeEv(event));
    }

    @Override
    public void close() {
        closed = true;
        try {
            socket.close();
        } catch (IOException e) {
        }
    }
}
