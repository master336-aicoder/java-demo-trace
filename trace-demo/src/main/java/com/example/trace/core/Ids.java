package com.example.trace.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Trace/span id generation. This class deliberately implements two very
 * different designs so that the blog can compare them:
 *
 *  - W3C / OpenTelemetry: 128-bit random trace id + 64-bit random span id.
 *    Identity is opaque and globally unique without any coordination.
 *  - SkyWalking GlobalIdGenerator: "processId.threadId.(timestamp,seq)".
 *    Identity is structured and locally generated, but it is NOT a hex id.
 */
public final class Ids {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicLong SEQ = new AtomicLong();
    private static final String PROCESS_ID = UUID.randomUUID().toString().replace("-", "");

    private Ids() {
    }

    public static String nextTraceId() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        return hex(b);
    }

    public static String nextSpanId() {
        byte[] b = new byte[8];
        RANDOM.nextBytes(b);
        return hex(b);
    }

    /** SkyWalking-style three-part id, e.g. "a1b2....3.(1730000000000,42)". */
    public static String skyWalkingStyleId() {
        return PROCESS_ID + "." + Thread.currentThread().threadId()
                + ".(" + System.currentTimeMillis() + "," + SEQ.incrementAndGet() + ")";
    }

    public static String hex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xff;
            out[i * 2] = Character.forDigit(v >>> 4, 16);
            out[i * 2 + 1] = Character.forDigit(v & 0xf, 16);
        }
        return new String(out);
    }

    public static boolean isHex(String s, int length) {
        if (s == null || s.length() != length) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            char c = s.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                return false;
            }
        }
        return true;
    }

    public static boolean isAllZero(String s) {
        if (s == null) {
            return true;
        }
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != '0') {
                return false;
            }
        }
        return true;
    }

    /**
     * Lossy bridge used when a vendor-specific id has to be represented in a
     * W3C-shaped context. Real SkyWalking does NOT do this; it is only here to
     * make the model difference explicit in the demo.
     */
    public static String sha256Hex16(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            byte[] first16 = new byte[16];
            System.arraycopy(digest, 0, first16, 0, 16);
            return hex(first16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
