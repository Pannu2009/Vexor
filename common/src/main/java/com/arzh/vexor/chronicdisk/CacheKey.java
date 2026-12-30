package com.arzh.vexor.chronicdisk;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Identity of one derived-data entry. The fingerprint is a SHA-256 over the
 * namespace, logical key, schema version and every caller-supplied input
 * part (length-prefixed, so part boundaries cannot collide). Change any
 * input — a source hash, a mod version, a settings value, the schema
 * version — and the fingerprint changes, so stale derived data is simply
 * never found again and ages out through the disk limit.
 *
 * The logical key is never used as a file path; only the fingerprint is.
 */
public record CacheKey(String namespace, String logicalKey, int schemaVersion, String fingerprint) {

    public CacheKey {
        DerivedDataGuard.checkKey(namespace, logicalKey);
        if (schemaVersion < 1) {
            throw new IllegalArgumentException("schemaVersion must be >= 1");
        }
        Objects.requireNonNull(fingerprint, "fingerprint");
        if (fingerprint.length() != 64) {
            throw new IllegalArgumentException("fingerprint must be a SHA-256 hex string");
        }
    }

    public static CacheKey of(String namespace, String logicalKey, String... inputParts) {
        return versioned(namespace, logicalKey, 1, inputParts);
    }

    public static CacheKey versioned(String namespace, String logicalKey, int schemaVersion,
                                     String... inputParts) {
        DerivedDataGuard.checkKey(namespace, logicalKey);
        MessageDigest digest = sha256();
        update(digest, "chronicdisk-key-v1");
        update(digest, namespace);
        update(digest, logicalKey);
        update(digest, Integer.toString(schemaVersion));
        if (inputParts != null) {
            for (String part : inputParts) {
                update(digest, part == null ? "" : part);
            }
        }
        String fingerprint = HexFormat.of().formatHex(digest.digest());
        return new CacheKey(namespace, logicalKey, schemaVersion, fingerprint);
    }

    private static void update(MessageDigest digest, String part) {
        byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
        // Length prefix: ("ab","c") and ("a","bc") must not collide.
        digest.update((byte) (bytes.length >>> 24));
        digest.update((byte) (bytes.length >>> 16));
        digest.update((byte) (bytes.length >>> 8));
        digest.update((byte) bytes.length);
        digest.update(bytes);
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static byte[] sha256(byte[] data) {
        return sha256().digest(data);
    }
}
