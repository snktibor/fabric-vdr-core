package io.github.snktibor.vdr.logic;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.snktibor.vdr.TestVectors;
import io.github.snktibor.vdr.exception.VdrException;
import io.github.snktibor.vdr.util.JsonUtil;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Unit tests for the v1-profile identifiers and object shapes in {@link ValidationService}. */
@SuppressWarnings("java:S1192")
class ValidationServiceV1Test {

    private static final String ISSUER_DID = "did:vdr:018f6c02-3a5e-7cbb-9d3e-5f2a4b6c8d0e";
    private static final String UUID = "018f6c06-4d13-7b58-b0e2-3a91c4d7e2f0";
    private static final String SCHEMA_ID = ISSUER_DID + "/anoncreds/v2/SCHEMA/" + UUID;
    private static final String CRED_DEF_ID = ISSUER_DID + "/anoncreds/v1/PUBLIC_CRED_DEF/" + UUID;
    private static final String REV_REG_DEF_ID = ISSUER_DID + "/anoncreds/v1/REV_REG_DEF/" + UUID;

    private final ValidationService validationService = new ValidationService();

    /** Verifies only the version segment right after the issuer DID selects the v1 profile. */
    @Test
    void isV1ObjectIdReadsTheVersionSegment() {
        assertTrue(ValidationService.isV1ObjectId(REV_REG_DEF_ID));
        assertTrue(ValidationService.isV1ObjectId(" " + CRED_DEF_ID + " "));
        assertFalse(ValidationService.isV1ObjectId(SCHEMA_ID));
        assertFalse(ValidationService.isV1ObjectId(REV_REG_DEF_ID.replace("/v1/", "/v2/")));
        assertFalse(ValidationService.isV1ObjectId("/anoncreds/v1/REV_REG_DEF/" + UUID));
        assertFalse(ValidationService.isV1ObjectId(ISSUER_DID));
        assertFalse(ValidationService.isV1ObjectId(null));
    }

    /** Verifies v1 identifiers follow the v2 grammar with their own path, and only that path. */
    @Test
    void requireValidV1ObjectIdAcceptsOnlyTheV1Path() {
        assertEquals(
                REV_REG_DEF_ID,
                validationService.requireValidV1ObjectId(
                        REV_REG_DEF_ID, AnonCredsObjectTypes.REV_REG_DEF, "id"));
        assertThrows(
                VdrException.class,
                () ->
                        validationService.requireValidV1ObjectId(
                                REV_REG_DEF_ID.replace("/v1/", "/v2/"),
                                AnonCredsObjectTypes.REV_REG_DEF,
                                "id"));
        assertThrows(
                VdrException.class,
                () ->
                        validationService.requireValidObjectId(
                                REV_REG_DEF_ID, AnonCredsObjectTypes.REV_REG_DEF, "id"));
        assertThrows(
                VdrException.class,
                () ->
                        validationService.requireValidV1ObjectId(
                                CRED_DEF_ID, AnonCredsObjectTypes.REV_REG_DEF, "id"));
    }

    /** Verifies a well-formed v1 credential definition passes, with and without revocation. */
    @Test
    void requireCredDefV1AcceptsTheV1Shape() {
        final String json = TestVectors.v1CredDefJson(ISSUER_DID, SCHEMA_ID);
        final JsonNode node = validationService.requireCredDefV1(json);
        assertEquals("CL", node.get("type").asText());

        assertDoesNotThrow(
                () ->
                        validationService.requireCredDefV1(
                                mutate(json, n -> value(n).remove("revocation"))));
    }

    /** Verifies every field of a v1 credential definition is checked for presence and form. */
    @Test
    void requireCredDefV1RejectsMalformedObjects() {
        final String json = TestVectors.v1CredDefJson(ISSUER_DID, SCHEMA_ID);
        assertRejected(json, n -> n.put("type", "ANONCREDS_V2/BBS/1.0"));
        assertRejected(json, n -> n.put("extra", 1));
        assertRejected(json, n -> n.remove("tag"));
        assertRejected(json, n -> n.put("tag", " "));
        assertRejected(json, n -> n.put("issuerId", "not-a-did"));
        assertRejected(json, n -> n.put("schemaId", 7));
        assertRejected(json, n -> value(n).put("ref", "x"));
        assertRejected(json, n -> value(n).remove("primary"));
        assertRejected(json, n -> primary(n).put("n", "0x1F"));
        assertRejected(json, n -> primary(n).put("n", "1".repeat(2049)));
        assertRejected(json, n -> primary(n).remove("rctxt"));
        assertRejected(json, n -> primary(n).put("extra", "1"));
        assertRejected(json, n -> ((ObjectNode) primary(n).get("r")).removeAll());
        assertRejected(json, n -> ((ObjectNode) primary(n).get("r")).put("age", 30));
        assertRejected(json, n -> revocation(n).put("g", "not hex!"));
        assertRejected(json, n -> revocation(n).put("g", "1 " + "A".repeat(1100)));
        assertRejected(json, n -> revocation(n).remove("y"));
        assertRejected(json, n -> revocation(n).put("extra", "1 AB"));
        assertThrows(VdrException.class, () -> validationService.requireCredDefV1("[]"));
        // Read strictly: a repeated key would give the signed text two readings.
        assertThrows(
                VdrException.class,
                () ->
                        validationService.requireCredDefV1(
                                json.replaceFirst("\\{", "{\"tag\":\"a\",")));
    }

    /** Verifies a well-formed CL_ACCUM definition passes and its fields are checked. */
    @Test
    void requireRevRegDefV1ChecksEveryField() {
        final String json = TestVectors.v1RevRegDefJson(ISSUER_DID, CRED_DEF_ID, 100);
        assertEquals(
                100L,
                validationService.requireRevRegDefV1(json).get("value").get("maxCredNum").asLong());

        assertRevRegDefRejected(json, n -> n.put("revocDefType", "ANONCREDS_V2/VB20/1.0"));
        assertRevRegDefRejected(json, n -> n.remove("credDefId"));
        assertRevRegDefRejected(json, n -> n.put("timestamp", 1));
        assertRevRegDefRejected(json, n -> value(n).put("maxCredNum", 0));
        assertRevRegDefRejected(
                json, n -> value(n).put("maxCredNum", ValidationService.V1_MAX_CRED_NUM + 1));
        assertRevRegDefRejected(json, n -> value(n).put("maxCredNum", 1.5));
        assertRevRegDefRejected(json, n -> value(n).put("maxCredNum", "100"));
        assertRevRegDefRejected(json, n -> value(n).put("tailsHash", "0OIl"));
        assertRevRegDefRejected(json, n -> value(n).put("tailsLocation", ""));
        assertRevRegDefRejected(json, n -> value(n).remove("publicKeys"));
        assertRevRegDefRejected(
                json,
                n -> ((ObjectNode) value(n).get("publicKeys")).put("revocationVerifyingKey", "x"));
        assertRevRegDefRejected(
                json,
                n ->
                        ((ObjectNode) value(n).get("publicKeys").get("accumKey"))
                                .put("z", "not a point"));
        assertDoesNotThrow(
                () ->
                        validationService.requireRevRegDefV1(
                                mutate(
                                        json,
                                        n ->
                                                value(n).put(
                                                                "maxCredNum",
                                                                ValidationService
                                                                        .V1_MAX_CRED_NUM))));
    }

    /** Verifies a status list holds only 0 and 1 and no field the registry sets itself. */
    @Test
    void requireStatusListV1ChecksTheList() {
        final String json =
                TestVectors.v1StatusListJson(ISSUER_DID, REV_REG_DEF_ID, 4, "accum", 1, 3);
        final JsonNode node = validationService.requireStatusListV1(json);
        assertEquals("[0,1,0,1]", node.get("revocationList").toString());

        assertStatusListRejected(json, n -> n.put("timestamp", 1700000000));
        assertStatusListRejected(json, n -> n.remove("currentAccumulator"));
        assertStatusListRejected(json, n -> n.put("currentAccumulator", ""));
        assertStatusListRejected(json, n -> list(n).set(0, 2));
        assertStatusListRejected(json, n -> list(n).set(0, -1));
        assertStatusListRejected(json, n -> list(n).set(0, true));
        assertStatusListRejected(json, n -> list(n).set(0, "0"));
        assertStatusListRejected(json, n -> list(n).set(0, 0.5));
        assertStatusListRejected(json, n -> list(n).removeAll());
        assertStatusListRejected(json, n -> n.put("revocationList", "0101"));
        assertStatusListRejected(
                json,
                n -> {
                    final ArrayNode tooLong = n.putArray("revocationList");
                    for (long i = 0; i <= ValidationService.V1_MAX_CRED_NUM; i++) {
                        tooLong.add(0);
                    }
                });
    }

    private void assertRejected(final String json, final Consumer<ObjectNode> change) {
        assertThrows(
                VdrException.class, () -> validationService.requireCredDefV1(mutate(json, change)));
    }

    private void assertRevRegDefRejected(final String json, final Consumer<ObjectNode> change) {
        assertThrows(
                VdrException.class,
                () -> validationService.requireRevRegDefV1(mutate(json, change)));
    }

    private void assertStatusListRejected(final String json, final Consumer<ObjectNode> change) {
        assertThrows(
                VdrException.class,
                () -> validationService.requireStatusListV1(mutate(json, change)));
    }

    private static String mutate(final String json, final Consumer<ObjectNode> change) {
        final ObjectNode node = (ObjectNode) JsonUtil.readTree(json);
        change.accept(node);
        return JsonUtil.toCanonicalJson(node);
    }

    private static ObjectNode value(final ObjectNode node) {
        return (ObjectNode) node.get("value");
    }

    private static ObjectNode primary(final ObjectNode node) {
        return (ObjectNode) value(node).get("primary");
    }

    private static ObjectNode revocation(final ObjectNode node) {
        return (ObjectNode) value(node).get("revocation");
    }

    private static ArrayNode list(final ObjectNode node) {
        return (ArrayNode) node.get("revocationList");
    }
}
