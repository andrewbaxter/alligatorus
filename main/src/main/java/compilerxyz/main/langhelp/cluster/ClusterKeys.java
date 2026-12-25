package compilerxyz.main.langhelp.cluster;

import compilerxyz.prelude.util.Result;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;

public record ClusterKeys(PrivateKey key, X509Certificate certificate) {
    public static final String KEY_FILE = "key.pem";
    public static final String CERTIFICATE_FILE = "cert.pem";
    private static final String OID_ECDSA_SHA256 = "1.2.840.10045.4.3.2";
    private static final String OID_COMMON_NAME = "2.5.4.3";

    public static String fingerprint(PublicKey key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getEncoded()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public String clusterKeysFingerprint() {
        return fingerprint(certificate.getPublicKey());
    }

    public static ClusterKeys generate(String commonName) {
        try {
            var generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"), new SecureRandom());
            var pair = generator.generateKeyPair();
            var serial = new BigInteger(63, new SecureRandom()).add(BigInteger.ONE);
            var now = Instant.now();
            var utcTime = DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'").withZone(ZoneOffset.UTC);
            var generalizedTime =
                    DateTimeFormatter.ofPattern("yyyyMMddHHmmss'Z'").withZone(ZoneOffset.UTC);
            var name = derSequence(der(
                    0x31,
                    derSequence(derOid(OID_COMMON_NAME), der(0x0C, commonName.getBytes(StandardCharsets.UTF_8)))));
            var signatureAlgorithm = derSequence(derOid(OID_ECDSA_SHA256));
            var tbs = derSequence(
                    der(0xA0, derInteger(BigInteger.TWO)),
                    derInteger(serial),
                    signatureAlgorithm,
                    name,
                    derSequence(
                            der(0x17, utcTime.format(now.minusSeconds(86400)).getBytes(StandardCharsets.US_ASCII)),
                            der(
                                    0x18,
                                    generalizedTime
                                            .format(now.plusSeconds(100L * 365 * 86400))
                                            .getBytes(StandardCharsets.US_ASCII))),
                    name,
                    pair.getPublic().getEncoded());
            var signer = Signature.getInstance("SHA256withECDSA");
            signer.initSign(pair.getPrivate());
            signer.update(tbs);
            var certificate = derSequence(tbs, signatureAlgorithm, der(0x03, concat(new byte[] {0}, signer.sign())));
            var parsed = (X509Certificate)
                    CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(certificate));
            return new ClusterKeys(pair.getPrivate(), parsed);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("generating a cluster key", e);
        }
    }

    public void clusterKeysWrite(Path dir) throws IOException {
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(KEY_FILE), pem("PRIVATE KEY", key.getEncoded()));
        try {
            Files.writeString(dir.resolve(CERTIFICATE_FILE), pem("CERTIFICATE", certificate.getEncoded()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("encoding the certificate", e);
        }
    }

    public static Result<ClusterKeys, String> read(Path dir) {
        try {
            var keyBytes = unpem(Files.readString(dir.resolve(KEY_FILE)), "PRIVATE KEY");
            var certificateBytes = unpem(Files.readString(dir.resolve(CERTIFICATE_FILE)), "CERTIFICATE");
            var key = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(keyBytes));
            var certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(certificateBytes));
            return Result.ok(new ClusterKeys(key, certificate));
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            return Result.err("cannot read the cluster keys in " + dir + ": " + e.getMessage());
        }
    }

    private static String pem(String label, byte[] der) {
        var body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(der);
        return "-----BEGIN " + label + "-----\n" + body + "\n-----END " + label + "-----\n";
    }

    private static byte[] unpem(String text, String label) {
        var begin = "-----BEGIN " + label + "-----";
        var end = "-----END " + label + "-----";
        var start = text.indexOf(begin);
        var stop = text.indexOf(end);
        if (start < 0 || stop < 0) throw new IllegalArgumentException("not a PEM " + label);
        return Base64.getMimeDecoder().decode(text.substring(start + begin.length(), stop));
    }

    private static byte[] der(int tag, byte[] content) {
        var out = new ByteArrayOutputStream();
        out.write(tag);
        var length = content.length;
        if (length < 0x80) {
            out.write(length);
        } else {
            var lengthBytes = BigInteger.valueOf(length).toByteArray();
            var offset = lengthBytes[0] == 0 ? 1 : 0;
            out.write(0x80 | (lengthBytes.length - offset));
            out.write(lengthBytes, offset, lengthBytes.length - offset);
        }
        out.write(content, 0, content.length);
        return out.toByteArray();
    }

    private static byte[] concat(byte[]... parts) {
        var out = new ByteArrayOutputStream();
        for (var part : parts) out.write(part, 0, part.length);
        return out.toByteArray();
    }

    private static byte[] derSequence(byte[]... parts) {
        return der(0x30, concat(parts));
    }

    private static byte[] derInteger(BigInteger value) {
        return der(0x02, value.toByteArray());
    }

    private static byte[] derOid(String dotted) {
        var arcs = dotted.split("\\.");
        var out = new ByteArrayOutputStream();
        out.write(40 * Integer.parseInt(arcs[0]) + Integer.parseInt(arcs[1]));
        for (int i = 2; i < arcs.length; i++) {
            var arc = Long.parseLong(arcs[i]);
            var encoded = new byte[10];
            var n = 0;
            do {
                encoded[n++] = (byte) (arc & 0x7F);
                arc >>= 7;
            } while (arc > 0);
            for (int j = n - 1; j >= 0; j--) out.write(encoded[j] | (j > 0 ? 0x80 : 0));
        }
        return der(0x06, out.toByteArray());
    }
}
