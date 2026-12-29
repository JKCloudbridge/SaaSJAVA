import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Checks that a call really comes from the platform. Everything here is the JDK: no library.
 *
 * <p>The platform signs the exact bytes of the request body together with the time. Check, in this order, before you read
 * a single field of the body:
 * <ol>
 *   <li>the header {@code Platform-Timestamp} is a whole number of seconds and is not more than five minutes from your
 *       clock (this refuses a recorded call that is sent again later);</li>
 *   <li>one of the parts {@code v1=<hex>} of the header {@code Platform-Signature} is the HMAC-SHA256, in lower case
 *       hexadecimal, of {@code <timestamp>.<the body exactly as it arrived>} made with your signing secret. While a
 *       replaced secret still overlaps, the header holds two parts: accept either, with the secrets you have.</li>
 * </ol>
 * Then read the body. Never re-serialise it before checking: the signature is over the bytes, not over what you parsed.
 */
public final class SignatureCheck {

    private static final long TOLERANCE_SECONDS = 300;

    private SignatureCheck() {
    }

    /**
     * @param timestamp the value of the header {@code Platform-Timestamp}
     * @param signature the value of the header {@code Platform-Signature}
     * @param body the bytes of the request body, exactly as they arrived
     * @param secrets the signing secrets you hold (the current one, and the old one while it overlaps)
     */
    public static boolean isFromThePlatform(String timestamp, String signature, byte[] body, List<String> secrets) {
        if (timestamp == null || signature == null || !timestamp.matches("[0-9]{1,12}")) {
            return false;
        }
        long sent = Long.parseLong(timestamp);
        if (Math.abs(Instant.now().getEpochSecond() - sent) > TOLERANCE_SECONDS) {
            return false;
        }
        boolean matched = false;
        for (String secret : secrets) {
            byte[] expected = hmacHex(secret, timestamp, body).getBytes(StandardCharsets.US_ASCII);
            for (String part : signature.split(" ")) {
                if (part.startsWith("v1=")) {
                    byte[] given = part.substring(3).getBytes(StandardCharsets.US_ASCII);
                    // The comparison takes the same time whether it fails early or late; no early exit.
                    matched |= MessageDigest.isEqual(expected, given);
                }
            }
        }
        return matched;
    }

    private static String hmacHex(String secret, String timestamp, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (NoSuchAlgorithmException | InvalidKeyException unavailable) {
            throw new IllegalStateException("HmacSHA256 is part of every Java runtime", unavailable);
        }
    }
}
