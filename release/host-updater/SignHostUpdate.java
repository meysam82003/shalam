import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.util.Arrays;
import java.util.HexFormat;

/** Signs only the host-update manifest prepared by the release build. */
class SignHostUpdate {
    private static final String OFFICIAL = "bdf49332de48f6e06e3d55c380a11479243ab404291151df8de1f9f4bf25d0aa";

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isEmpty()) throw new IllegalStateException("Missing release setting: " + name);
        return value;
    }

    public static void main(String[] args) throws Exception {
        Path input = Path.of(args[0]);
        Path output = Path.of(args[1]);
        char[] storePassword = required("DIVAN_KEYSTORE_PASSWORD").toCharArray();
        char[] keyPassword = required("DIVAN_KEY_PASSWORD").toCharArray();
        try {
            KeyStore store = KeyStore.getInstance(Path.of(required("DIVAN_KEYSTORE_FILE")).toFile(), storePassword);
            String alias = required("DIVAN_KEY_ALIAS");
            byte[] certificate = store.getCertificate(alias).getEncoded();
            String fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate));
            if (!OFFICIAL.equals(fingerprint)) throw new IllegalStateException("The selected signing certificate is not the official Divan release certificate.");
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign((PrivateKey) store.getKey(alias, keyPassword));
            signature.update(Files.readAllBytes(input));
            Files.write(output.resolve("signature.bin"), signature.sign());
            Files.write(output.resolve("signer.der"), certificate);
        } finally {
            Arrays.fill(storePassword, '\0');
            Arrays.fill(keyPassword, '\0');
        }
    }
}
