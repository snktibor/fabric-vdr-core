package io.github.snktibor.vdr;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.snktibor.vdr.util.JsonUtil;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

/**
 * Genuine BLS12-381 test vectors shared by unit and end-to-end fixtures.
 *
 * <p>Sources: {@code G1_GENERATOR} and {@code G2_GENERATOR} are the in-source serde test vectors of
 * {@code blstrs_plus} 0.8.18 ({@code src/serde_impl.rs}), the crypto backend pinned by the
 * AnonCreds v2 reference implementation (credx 0.2.1). The G1 multiples were derived from the
 * generator with textbook affine arithmetic over the BLS12-381 base field and self-checked by
 * reproducing the published generator vector; they are genuine on-curve points in canonical ZCash
 * compressed form (48 bytes, lowercase hex), not fabricated strings.
 */
public final class TestVectors {

    /** Compressed G1 generator (1·G) — blstrs_plus serde test vector. */
    public static final String G1_GENERATOR =
            "97f1d3a73197d7942695638c4fa9ac0fc3688c4f9774b905a14e3a3f171bac58"
                    + "6c55e83ff97a1aeffb3af00adb22c6bb";

    /** Compressed 2·G on BLS12-381 G1. */
    public static final String G1_TIMES_2 =
            "a572cbea904d67468808c8eb50a9450c9721db309128012543902d0ac358a62a"
                    + "e28f75bb8f1c7c42c39a8c5529bf0f4e";

    /** Compressed 3·G on BLS12-381 G1. */
    public static final String G1_TIMES_3 =
            "89ece308f9d1f0131765212deca99697b112d61f9be9a5f1f3780a51335b3ff9"
                    + "81747a0b2ca2179b96d2c0c9024e5224";

    /** Compressed 5·G on BLS12-381 G1. */
    public static final String G1_TIMES_5 =
            "b0e7791fb972fe014159aa33a98622da3cdc98ff707965e536d8636b5fcc5ac7"
                    + "a91a8c46e59a00dca575af0f18fb13dc";

    /** Compressed 7·G on BLS12-381 G1. */
    public static final String G1_TIMES_7 =
            "b928f3beb93519eecf0145da903b40a4c97dca00b21f12ac0df3be9116ef2ef2"
                    + "7b2ae6bcd4c5bc2d54ef5a70627efcb7";

    /** Compressed G2 generator — blstrs_plus serde test vector (96 bytes, 192 hex chars). */
    public static final String G2_GENERATOR =
            "93e02b6052719f607dacd3a088274f65596bd0d09920b61ab5da61bbdc7f5049"
                    + "334cf11213945d57e5ac7d055d042b7e"
                    + "024aa2b2f08f0a91260805272dc51051c6e47ad4fa403b02b4510b647ae3d177"
                    + "0bac0326a805bbefd48056c8c121bdb8";

    /** Canonical publicKeys payload for revocation registry definition fixtures. */
    public static final String REVOCATION_PUBLIC_KEYS_JSON =
            "{\"revocationVerifyingKey\":\"" + G2_GENERATOR + "\"}";

    /**
     * Gherkin accumulator aliases: feature files keep readable names while the wire carries genuine
     * compressed G1 points.
     */
    private static final Map<String, String> ACCUM_ALIASES =
            Map.ofEntries(
                    Map.entry("accum-genesis", G1_GENERATOR),
                    Map.entry("accum-after-revocation", G1_TIMES_2),
                    Map.entry("accum-unauthorized", G1_TIMES_3),
                    Map.entry("accum-after-event", G1_TIMES_5),
                    Map.entry("accum-second", G1_TIMES_7),
                    Map.entry("accum-race-first", G1_TIMES_2),
                    Map.entry("accum-race-second", G1_TIMES_3),
                    Map.entry("accum-x-revoked", G1_TIMES_5),
                    Map.entry("accum-y-revoked", G1_TIMES_7),
                    // Guarded-update aliases. A scenario needs the value a registry ends up
                    // holding to name which write won, so the values a single registry passes
                    // through are kept distinct from one another.
                    Map.entry("accum-guarded-write", G1_TIMES_2),
                    Map.entry("accum-guarded-write-again", G1_TIMES_3),
                    Map.entry("accum-bump", G1_TIMES_5),
                    Map.entry("accum-bump-again", G1_TIMES_7),
                    Map.entry("accum-bump-third", G1_TIMES_3));

    /** A base58 SHA-256 digest, the shape of a v1 {@code tailsHash}. */
    public static final String V1_TAILS_HASH = "91zvq2cFmBZmHCcLqFyzv7bfehHH5rMhdAG5wTjqy2PE";

    /** Utility class constructor is private to prevent instantiation. */
    private TestVectors() {}

    /**
     * A string in the shape the AnonCreds v1 libraries print curve points in: space-separated hex
     * groups. Unlike the BLS12-381 vectors above, it is NOT a genuine point. The chain checks only
     * the shape of v1 values, and the label keeps the values of one scenario apart.
     *
     * @param label any text; equal labels give equal strings
     * @return {@code "1 <hex> 1 <hex> 2 <hex>"} with 64-character upper-case hex groups
     */
    public static String v1Point(final String label) {
        return "1 "
                + sha256Hex(label + "/x")
                + " 1 "
                + sha256Hex(label + "/y")
                + " 2 "
                + sha256Hex(label + "/z");
    }

    /**
     * A v1 credential definition with a revocation key, in the AnonCreds v1 shape. The numbers and
     * points are shaped like real ones and derived from {@code issuerId}, not generated keys.
     *
     * @param issuerId issuer DID
     * @param schemaId referenced schema identifier
     * @return the credential definition JSON
     */
    public static String v1CredDefJson(final String issuerId, final String schemaId) {
        final ObjectNode r = JsonUtil.objectNode();
        for (final String attribute : new String[] {"master_secret", "attr1", "attr2"}) {
            r.put(attribute, v1Decimal(issuerId + "/r/" + attribute));
        }
        final ObjectNode primary = JsonUtil.objectNode();
        primary.put("n", v1Decimal(issuerId + "/n"));
        primary.set("r", r);
        primary.put("rctxt", v1Decimal(issuerId + "/rctxt"));
        primary.put("s", v1Decimal(issuerId + "/s"));
        primary.put("z", v1Decimal(issuerId + "/z"));
        final ObjectNode revocation = JsonUtil.objectNode();
        for (final String field :
                new String[] {
                    "g", "g_dash", "h", "h0", "h1", "h2", "h_cap", "htilde", "pk", "u", "y"
                }) {
            revocation.put(field, v1Point(issuerId + "/" + field));
        }
        final ObjectNode value = JsonUtil.objectNode();
        value.set("primary", primary);
        value.set("revocation", revocation);
        final ObjectNode credDef = JsonUtil.objectNode();
        credDef.put("issuerId", issuerId);
        credDef.put("schemaId", schemaId);
        credDef.put("type", "CL");
        credDef.put("tag", "default");
        credDef.set("value", value);
        return JsonUtil.toCanonicalJson(credDef);
    }

    /**
     * A v1 CL_ACCUM revocation registry definition in the AnonCreds v1 shape.
     *
     * @param issuerId issuer DID
     * @param credDefId referenced v1 credential definition identifier
     * @param maxCredNum registry capacity
     * @return the revocation registry definition JSON
     */
    public static String v1RevRegDefJson(
            final String issuerId, final String credDefId, final long maxCredNum) {
        final ObjectNode accumKey = JsonUtil.objectNode();
        accumKey.put("z", v1Point(credDefId + "/accumKey"));
        final ObjectNode publicKeys = JsonUtil.objectNode();
        publicKeys.set("accumKey", accumKey);
        final ObjectNode value = JsonUtil.objectNode();
        value.set("publicKeys", publicKeys);
        value.put("maxCredNum", maxCredNum);
        value.put("tailsLocation", "https://tails.example.org/" + sha256Hex(credDefId));
        value.put("tailsHash", V1_TAILS_HASH);
        final ObjectNode revRegDef = JsonUtil.objectNode();
        revRegDef.put("issuerId", issuerId);
        revRegDef.put("revocDefType", "CL_ACCUM");
        revRegDef.put("credDefId", credDefId);
        revRegDef.put("tag", "default");
        revRegDef.set("value", value);
        return JsonUtil.toCanonicalJson(revRegDef);
    }

    /**
     * A v1 revocation status list as an issuer submits it, without {@code timestamp}.
     *
     * @param issuerId issuer DID
     * @param revRegDefId the registry it belongs to
     * @param maxCredNum list length
     * @param accumulatorLabel label of the accumulator string, see {@link #v1Point}
     * @param revokedIndices credential indices set to 1; all others are 0
     * @return the status list JSON
     */
    public static String v1StatusListJson(
            final String issuerId,
            final String revRegDefId,
            final int maxCredNum,
            final String accumulatorLabel,
            final int... revokedIndices) {
        final int[] bits = new int[maxCredNum];
        for (final int index : revokedIndices) {
            bits[index] = 1;
        }
        final ArrayNode list = JsonUtil.arrayNode();
        for (final int bit : bits) {
            list.add(bit);
        }
        final ObjectNode statusList = JsonUtil.objectNode();
        statusList.put("issuerId", issuerId);
        statusList.put("revRegDefId", revRegDefId);
        statusList.set("revocationList", list);
        statusList.put("currentAccumulator", v1Point(accumulatorLabel));
        return JsonUtil.toCanonicalJson(statusList);
    }

    private static String v1Decimal(final String label) {
        return new BigInteger(1, sha256(label)).toString();
    }

    private static String sha256Hex(final String label) {
        return HexFormat.of().withUpperCase().formatHex(sha256(label));
    }

    private static byte[] sha256(final String label) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(label.getBytes(StandardCharsets.UTF_8));
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Resolves a feature-file accumulator alias to its genuine compressed G1 hex value.
     *
     * @param alias readable alias used in Gherkin scenarios
     * @return compressed G1 point as 96 lowercase hex characters
     * @throws IllegalArgumentException for unknown aliases, so typos fail fast
     */
    public static String accumValue(final String alias) {
        final String value = ACCUM_ALIASES.get(alias);
        if (value == null) {
            throw new IllegalArgumentException(
                    "Unknown accumulator alias '" + alias + "'; add it to TestVectors");
        }
        return value;
    }
}
