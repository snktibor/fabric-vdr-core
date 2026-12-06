package io.github.snktibor.vdr.logic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.snktibor.vdr.TestVectors;
import io.github.snktibor.vdr.exception.VdrException;
import io.github.snktibor.vdr.ledger.ChaincodeEventEmitter;
import io.github.snktibor.vdr.ledger.CredDefV1Registry;
import io.github.snktibor.vdr.ledger.RevRegDefRegistry;
import io.github.snktibor.vdr.ledger.RevRegDefV1Registry;
import io.github.snktibor.vdr.ledger.RevRegEntryRegistry;
import io.github.snktibor.vdr.ledger.RevStatusListRegistry;
import io.github.snktibor.vdr.ledger.SchemaRegistry;
import io.github.snktibor.vdr.ledger.VdrEvents;
import io.github.snktibor.vdr.model.CredDefV1Record;
import io.github.snktibor.vdr.model.RevRegDefV1Record;
import io.github.snktibor.vdr.model.RevRegEntryRecord;
import io.github.snktibor.vdr.model.RevStatusListRecord;
import io.github.snktibor.vdr.model.SchemaRecord;
import io.github.snktibor.vdr.util.JsonUtil;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Unit tests for {@link AnonCredsV1Service}, the v1 profile. */
@SuppressWarnings("java:S1192")
@ExtendWith(MockitoExtension.class)
class AnonCredsV1ServiceTest {

    private static final String ISSUER_DID = "did:vdr:018f6c02-3a5e-7cbb-9d3e-5f2a4b6c8d0e";
    private static final String OTHER_DID = "did:vdr:018f6c09-2c55-7d61-b4a8-6f03e19b7c22";
    private static final String SCHEMA_ID =
            ISSUER_DID + "/anoncreds/v2/SCHEMA/018f6c05-1b22-7aa0-8c31-9e77d0f6a4b1";
    private static final String CRED_DEF_ID =
            ISSUER_DID + "/anoncreds/v1/PUBLIC_CRED_DEF/018f6c06-4d13-7b58-b0e2-3a91c4d7e2f0";
    private static final String REV_REG_DEF_ID =
            ISSUER_DID + "/anoncreds/v1/REV_REG_DEF/018f6c07-9e04-7ff1-a3c6-71b28e05d9a4";
    private static final String V2_GUARD_ID =
            OTHER_DID + "/anoncreds/v2/REV_REG_DEF/018f6c08-1a72-7c40-9e15-2d84f3b0a6c7";
    private static final Instant TX_TIME = Instant.parse("2026-07-12T10:15:30Z");
    private static final int MAX_CRED_NUM = 4;

    @Mock private CredDefV1Registry credDefRegistry;
    @Mock private RevRegDefV1Registry revRegDefRegistry;
    @Mock private RevStatusListRegistry statusListRegistry;
    @Mock private SchemaRegistry schemaRegistry;
    @Mock private DidService didService;
    @Mock private RevRegEntryRegistry revRegEntryRegistry;
    @Mock private RevRegDefRegistry v2RevRegDefRegistry;
    @Mock private ChaincodeEventEmitter eventEmitter;

    private AnonCredsV1Service service;

    @BeforeEach
    void setUp() {
        final ValidationService validationService = new ValidationService();
        final AuthorizationService authorizationService = new AuthorizationService();
        service =
                new AnonCredsV1Service(
                        credDefRegistry,
                        revRegDefRegistry,
                        statusListRegistry,
                        schemaRegistry,
                        didService,
                        authorizationService,
                        validationService,
                        new RevRegEntryService(
                                revRegEntryRegistry,
                                v2RevRegDefRegistry,
                                authorizationService,
                                validationService,
                                eventEmitter,
                                TX_TIME),
                        eventEmitter,
                        TX_TIME);
    }

    /** Verifies a v1 credential definition is stored in the v1 shape under its v1 identifier. */
    @Test
    void createCredDefStoresTheV1Object() {
        when(schemaRegistry.get(SCHEMA_ID)).thenReturn(new SchemaRecord());

        final CredDefV1Record record =
                service.createCredDef(
                        ISSUER_DID, CRED_DEF_ID, TestVectors.v1CredDefJson(ISSUER_DID, SCHEMA_ID));

        assertEquals(CRED_DEF_ID, record.id());
        assertEquals(ISSUER_DID, record.issuerId());
        assertEquals("CL", record.type());
        assertEquals("default", record.tag());
        assertEquals(ISSUER_DID, record.ownerId());
        assertEquals(TX_TIME.toString(), record.createdAt());
        verify(credDefRegistry).put(CRED_DEF_ID, record);
        verify(didService).assertDidActive(ISSUER_DID);
        verify(eventEmitter)
                .emit(
                        VdrEvents.CRED_DEF_CREATED,
                        Map.of("id", CRED_DEF_ID, "issuerId", ISSUER_DID, "schemaId", SCHEMA_ID));
    }

    /** Verifies the object's issuerId, the identifier's DID and the signer must all agree. */
    @Test
    void createCredDefRejectsAnotherIssuer() {
        final VdrException foreignObject =
                assertThrows(
                        VdrException.class,
                        () ->
                                service.createCredDef(
                                        ISSUER_DID,
                                        CRED_DEF_ID,
                                        TestVectors.v1CredDefJson(OTHER_DID, SCHEMA_ID)));
        assertEquals("INVALID_ARGUMENT", foreignObject.getErrorCode());

        final VdrException foreignSigner =
                assertThrows(
                        VdrException.class,
                        () ->
                                service.createCredDef(
                                        OTHER_DID,
                                        CRED_DEF_ID,
                                        TestVectors.v1CredDefJson(ISSUER_DID, SCHEMA_ID)));
        assertEquals("UNAUTHORIZED", foreignSigner.getErrorCode());
        verify(credDefRegistry, never()).put(anyString(), any());
    }

    /** Verifies a v2 identifier is not accepted for a v1 object. */
    @Test
    void createCredDefRejectsAV2Identifier() {
        assertThrows(
                VdrException.class,
                () ->
                        service.createCredDef(
                                ISSUER_DID,
                                CRED_DEF_ID.replace("/v1/", "/v2/"),
                                TestVectors.v1CredDefJson(ISSUER_DID, SCHEMA_ID)));
    }

    /** Verifies a CL_ACCUM registry needs an existing, revocable v1 credential definition. */
    @Test
    void createRevRegDefRequiresARevocableCredDef() {
        final String json = TestVectors.v1RevRegDefJson(ISSUER_DID, CRED_DEF_ID, MAX_CRED_NUM);

        final VdrException missing =
                assertThrows(
                        VdrException.class,
                        () -> service.createRevRegDef(ISSUER_DID, REV_REG_DEF_ID, json));
        assertEquals("NOT_FOUND", missing.getErrorCode());

        final CredDefV1Record notRevocable =
                new CredDefV1Record(
                        CRED_DEF_ID,
                        ISSUER_DID,
                        SCHEMA_ID,
                        "CL",
                        "default",
                        JsonUtil.readTree("{\"primary\":{}}"),
                        ISSUER_DID,
                        TX_TIME.toString());
        when(credDefRegistry.get(CRED_DEF_ID)).thenReturn(notRevocable);
        final VdrException withoutRevocation =
                assertThrows(
                        VdrException.class,
                        () -> service.createRevRegDef(ISSUER_DID, REV_REG_DEF_ID, json));
        assertEquals("INVALID_ARGUMENT", withoutRevocation.getErrorCode());
        verify(revRegDefRegistry, never()).put(anyString(), any());
    }

    /** Verifies a well-formed CL_ACCUM registry is stored with its tails reference. */
    @Test
    void createRevRegDefStoresTheV1Object() {
        when(credDefRegistry.get(CRED_DEF_ID)).thenReturn(revocableCredDef());

        final RevRegDefV1Record record =
                service.createRevRegDef(
                        ISSUER_DID,
                        REV_REG_DEF_ID,
                        TestVectors.v1RevRegDefJson(ISSUER_DID, CRED_DEF_ID, MAX_CRED_NUM));

        assertEquals("CL_ACCUM", record.revocDefType());
        assertEquals(CRED_DEF_ID, record.credDefId());
        assertEquals(MAX_CRED_NUM, record.value().get("maxCredNum").asInt());
        assertEquals(TestVectors.V1_TAILS_HASH, record.value().get("tailsHash").asText());
        verify(revRegDefRegistry).put(REV_REG_DEF_ID, record);
    }

    /** Verifies the first list starts at version 0 and takes its timestamp from the transaction. */
    @Test
    void createStatusListStampsTheTransactionTime() {
        when(revRegDefRegistry.get(REV_REG_DEF_ID)).thenReturn(definition());

        final RevStatusListRecord record =
                service.createStatusList(ISSUER_DID, REV_REG_DEF_ID, statusList("genesis"));

        assertEquals(0L, record.version());
        assertEquals(TX_TIME.getEpochSecond(), record.timestamp());
        assertEquals("[0,0,0,0]", record.revocationList().toString());
        assertEquals(TestVectors.v1Point("genesis"), record.currentAccumulator());
        assertEquals(ISSUER_DID, record.issuerId());
        verify(statusListRegistry).put(REV_REG_DEF_ID, record);
        verify(eventEmitter).emit(any(), any());
    }

    /** Verifies the list must fit its registry: length, registry id and issuer. */
    @Test
    void statusListMustFitItsRegistry() {
        when(revRegDefRegistry.get(REV_REG_DEF_ID)).thenReturn(definition());

        assertInvalid(
                () ->
                        service.createStatusList(
                                ISSUER_DID,
                                REV_REG_DEF_ID,
                                TestVectors.v1StatusListJson(
                                        ISSUER_DID, REV_REG_DEF_ID, MAX_CRED_NUM + 1, "g")));
        assertInvalid(
                () ->
                        service.createStatusList(
                                ISSUER_DID,
                                REV_REG_DEF_ID,
                                TestVectors.v1StatusListJson(
                                        OTHER_DID, REV_REG_DEF_ID, MAX_CRED_NUM, "g")));
        assertInvalid(
                () ->
                        service.createStatusList(
                                ISSUER_DID,
                                REV_REG_DEF_ID,
                                TestVectors.v1StatusListJson(
                                        ISSUER_DID, V2_GUARD_ID, MAX_CRED_NUM, "g")));
        verify(statusListRegistry, never()).put(anyString(), any());
    }

    /** Verifies an update replaces the list, keeps createdAt and increments the version. */
    @Test
    void updateStatusListIncrementsTheVersion() {
        when(statusListRegistry.get(REV_REG_DEF_ID)).thenReturn(storedList(3L));
        when(revRegDefRegistry.get(REV_REG_DEF_ID)).thenReturn(definition());

        final RevStatusListRecord record =
                service.updateStatusList(ISSUER_DID, REV_REG_DEF_ID, statusList("revoked", 2));

        assertEquals(4L, record.version());
        assertEquals("[0,0,1,0]", record.revocationList().toString());
        assertEquals("2026-07-01T00:00:00Z", record.createdAt());
        assertEquals(TX_TIME.toString(), record.updatedAt());
        verify(statusListRegistry).put(REV_REG_DEF_ID, record);
    }

    /** Verifies only the owner of the registry may replace its list. */
    @Test
    void updateStatusListRequiresTheOwner() {
        when(statusListRegistry.get(REV_REG_DEF_ID)).thenReturn(storedList(0L));
        when(revRegDefRegistry.get(REV_REG_DEF_ID)).thenReturn(definition());

        final VdrException exception =
                assertThrows(
                        VdrException.class,
                        () ->
                                service.updateStatusList(
                                        OTHER_DID, REV_REG_DEF_ID, statusList("revoked", 0)));
        assertEquals("UNAUTHORIZED", exception.getErrorCode());
        verify(statusListRegistry, never()).put(anyString(), any());
    }

    /** Verifies a v1 list commits while its v2 guard stands at the observed version. */
    @Test
    void guardedUpdateChecksAV2Guard() {
        when(statusListRegistry.get(REV_REG_DEF_ID)).thenReturn(storedList(0L));
        when(revRegDefRegistry.get(REV_REG_DEF_ID)).thenReturn(definition());
        when(revRegEntryRegistry.get(V2_GUARD_ID))
                .thenReturn(new RevRegEntryRecord(V2_GUARD_ID, TestVectors.G1_GENERATOR, 2L));

        final AnonCredsV1Service.GuardedStatusListUpdate update =
                service.updateStatusListIfGuardsUnchanged(
                        ISSUER_DID,
                        REV_REG_DEF_ID,
                        statusList("revoked", 0),
                        guard(V2_GUARD_ID, 2));

        assertEquals(1L, update.entry().version());
        assertEquals(1, update.checkedGuards().size());
        assertEquals(V2_GUARD_ID, update.checkedGuards().get(0).getRevRegDefId());
        assertEquals(2L, update.checkedGuards().get(0).getCheckedVersion());
        verify(statusListRegistry).put(REV_REG_DEF_ID, update.entry());
    }

    /** Verifies a moved guard refuses the update before anything is written. */
    @Test
    void guardedUpdateRefusesAMovedGuard() {
        when(statusListRegistry.get(REV_REG_DEF_ID)).thenReturn(storedList(0L));
        when(revRegDefRegistry.get(REV_REG_DEF_ID)).thenReturn(definition());
        when(revRegEntryRegistry.get(V2_GUARD_ID))
                .thenReturn(new RevRegEntryRecord(V2_GUARD_ID, TestVectors.G1_GENERATOR, 3L));

        final VdrException exception =
                assertThrows(
                        VdrException.class,
                        () ->
                                service.updateStatusListIfGuardsUnchanged(
                                        ISSUER_DID,
                                        REV_REG_DEF_ID,
                                        statusList("revoked", 0),
                                        guard(V2_GUARD_ID, 2)));
        assertEquals("FAILED_PRECONDITION", exception.getErrorCode());
        verify(statusListRegistry, never()).put(anyString(), any());
        verify(eventEmitter, never()).emit(any(), any());
    }

    /** Verifies a self-guard is answered from the loaded list, without a second read. */
    @Test
    void guardedUpdateAnswersASelfGuardFromTheTarget() {
        when(statusListRegistry.get(REV_REG_DEF_ID)).thenReturn(storedList(5L));
        when(revRegDefRegistry.get(REV_REG_DEF_ID)).thenReturn(definition());

        final AnonCredsV1Service.GuardedStatusListUpdate update =
                service.updateStatusListIfGuardsUnchanged(
                        ISSUER_DID,
                        REV_REG_DEF_ID,
                        statusList("revoked", 0),
                        guard(REV_REG_DEF_ID, 5));

        assertEquals(6L, update.entry().version());
        assertEquals(5L, update.checkedGuards().get(0).getCheckedVersion());
        verify(revRegEntryRegistry, never()).get(anyString());
    }

    /**
     * Verifies the property the mixed guard rests on: a stored v1 list read through the v2 entry
     * type keeps its identifier and version, so a v2 update can guard a v1 registry.
     */
    @Test
    void aV1ListReadAsAV2EntryKeepsItsVersion() {
        final String stored = JsonUtil.toCanonicalJson(storedList(7L));

        final RevRegEntryRecord asEntry = JsonUtil.fromJson(stored, RevRegEntryRecord.class);

        assertEquals(REV_REG_DEF_ID, asEntry.getRevRegDefId());
        assertEquals(7L, asEntry.getVersion());
    }

    private void assertInvalid(final Runnable action) {
        final VdrException exception = assertThrows(VdrException.class, action::run);
        assertEquals("INVALID_ARGUMENT", exception.getErrorCode());
    }

    private static String statusList(final String accumulator, final int... revoked) {
        return TestVectors.v1StatusListJson(
                ISSUER_DID, REV_REG_DEF_ID, MAX_CRED_NUM, accumulator, revoked);
    }

    private static String guard(final String revRegDefId, final long version) {
        return "[{\"revRegDefId\":\"" + revRegDefId + "\",\"expectedVersion\":" + version + "}]";
    }

    private static CredDefV1Record revocableCredDef() {
        return new CredDefV1Record(
                CRED_DEF_ID,
                ISSUER_DID,
                SCHEMA_ID,
                "CL",
                "default",
                JsonUtil.readTree(TestVectors.v1CredDefJson(ISSUER_DID, SCHEMA_ID)).get("value"),
                ISSUER_DID,
                TX_TIME.toString());
    }

    private static RevRegDefV1Record definition() {
        return new RevRegDefV1Record(
                REV_REG_DEF_ID,
                ISSUER_DID,
                "CL_ACCUM",
                CRED_DEF_ID,
                "default",
                JsonUtil.readTree(
                                TestVectors.v1RevRegDefJson(ISSUER_DID, CRED_DEF_ID, MAX_CRED_NUM))
                        .get("value"),
                ISSUER_DID,
                TX_TIME.toString());
    }

    private static RevStatusListRecord storedList(final long version) {
        return new RevStatusListRecord(
                REV_REG_DEF_ID,
                ISSUER_DID,
                JsonUtil.readTree("[0,0,0,0]"),
                TestVectors.v1Point("stored"),
                1_700_000_000L,
                version,
                "2026-07-01T00:00:00Z",
                "2026-07-02T00:00:00Z");
    }
}
