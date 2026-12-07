package io.github.snktibor.vdr.logic;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.snktibor.vdr.exception.VdrException;
import io.github.snktibor.vdr.ledger.ChaincodeEventEmitter;
import io.github.snktibor.vdr.ledger.CredDefV1Registry;
import io.github.snktibor.vdr.ledger.KeyRevision;
import io.github.snktibor.vdr.ledger.RegistryEntry;
import io.github.snktibor.vdr.ledger.RevRegDefV1Registry;
import io.github.snktibor.vdr.ledger.RevStatusListRegistry;
import io.github.snktibor.vdr.ledger.SchemaRegistry;
import io.github.snktibor.vdr.ledger.VdrEvents;
import io.github.snktibor.vdr.model.CredDefV1Record;
import io.github.snktibor.vdr.model.RevRegDefV1Record;
import io.github.snktibor.vdr.model.RevRegEntryRecord;
import io.github.snktibor.vdr.model.RevStatusListRecord;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Layer-3 service for the v1 profile: CL credential definitions, CL_ACCUM revocation registry
 * definitions and revocation status lists, in the shapes of the AnonCreds v1 specification.
 *
 * <p>The profile exists because the agent frameworks available today speak AnonCreds v1 only. It
 * follows the v2 rules wherever the two can share them: the identifier names the issuer, the signer
 * must be that issuer, definitions are immutable, a status list is the one mutable record and
 * carries an audit {@code version}. The chain checks shapes and references; it computes no
 * cryptography, so the accumulator and the revocation list are stored as the issuer computed them.
 *
 * <p>A status list is stored where a v2 entry is, under its definition's identifier, and a guard
 * reads only the version. So the guarded update is one mechanism for both profiles, and a guard may
 * name a registry of either kind.
 */
public class AnonCredsV1Service {

    /**
     * Outcome of a guarded status list update.
     *
     * @param entry the status list as persisted after the update
     * @param checkedGuards the guards that passed, with the versions read for them
     */
    public record GuardedStatusListUpdate(
            RevStatusListRecord entry, List<CheckedRevRegEntryGuard> checkedGuards) {}

    private final CredDefV1Registry credDefRegistry;
    private final RevRegDefV1Registry revRegDefRegistry;
    private final RevStatusListRegistry statusListRegistry;
    private final SchemaRegistry schemaRegistry;
    private final DidService didService;
    private final AuthorizationService authorizationService;
    private final ValidationService validationService;
    private final RevRegEntryService revRegEntryService;
    private final ChaincodeEventEmitter eventEmitter;
    private final Instant txTimestamp;

    /**
     * Creates the v1-profile service with its dependencies.
     *
     * @param credDefRegistry registry of v1 credential definitions
     * @param revRegDefRegistry registry of v1 revocation registry definitions
     * @param statusListRegistry registry of v1 status lists (the entry namespace)
     * @param schemaRegistry registry used to resolve referenced schemas
     * @param didService DID service enforcing issuer DID existence and active status
     * @param authorizationService owner authorization utility
     * @param validationService input and shape validation utility
     * @param revRegEntryService the v2 entry service, whose guard check both profiles share
     * @param eventEmitter chaincode event emitter
     * @param txTimestamp client-declared transaction time
     */
    public AnonCredsV1Service(
            final CredDefV1Registry credDefRegistry,
            final RevRegDefV1Registry revRegDefRegistry,
            final RevStatusListRegistry statusListRegistry,
            final SchemaRegistry schemaRegistry,
            final DidService didService,
            final AuthorizationService authorizationService,
            final ValidationService validationService,
            final RevRegEntryService revRegEntryService,
            final ChaincodeEventEmitter eventEmitter,
            final Instant txTimestamp) {
        this.credDefRegistry = credDefRegistry;
        this.revRegDefRegistry = revRegDefRegistry;
        this.statusListRegistry = statusListRegistry;
        this.schemaRegistry = schemaRegistry;
        this.didService = didService;
        this.authorizationService = authorizationService;
        this.validationService = validationService;
        this.revRegEntryService = revRegEntryService;
        this.eventEmitter = eventEmitter;
        this.txTimestamp = txTimestamp;
    }

    /**
     * Creates a v1 credential definition owned by the issuer its identifier names.
     *
     * @param signerDid DID resolved from the verified token
     * @param id identifier under {@code <issuer DID>/anoncreds/v1/PUBLIC_CRED_DEF/}
     * @param credDefJson the v1 credential definition object
     * @return the stored record
     * @throws VdrException if the identifier or the object is malformed, {@code issuerId} differs
     *     from the identifier's DID, the signer is not that issuer, the identifier is taken, the
     *     schema is missing, or the issuer DID is not active
     */
    public CredDefV1Record createCredDef(
            final String signerDid, final String id, final String credDefJson) {
        final String normalizedId =
                validationService.requireValidV1ObjectId(
                        id, AnonCredsObjectTypes.PUBLIC_CRED_DEF, "id");
        final String issuerDid = validationService.requireIssuerDidOf(normalizedId, "id");
        final JsonNode credDef = validationService.requireCredDefV1(credDefJson);
        requireIssuer(credDef, issuerDid, "credDef");

        authorizationService.assertSignerOwnsEntity(signerDid, issuerDid, "creddef", normalizedId);

        if (credDefRegistry.exists(normalizedId)) {
            throw VdrException.duplicate("creddef", normalizedId);
        }
        final String schemaId = credDef.get("schemaId").asText();
        if (schemaRegistry.get(schemaId) == null) {
            throw VdrException.notFound("schema", schemaId);
        }
        didService.assertDidActive(issuerDid);

        final CredDefV1Record record =
                new CredDefV1Record(
                        normalizedId,
                        issuerDid,
                        schemaId,
                        VdrTypes.CRED_DEF_CL,
                        credDef.get("tag").asText(),
                        credDef.get("value"),
                        signerDid,
                        txTimestamp.toString());
        credDefRegistry.put(normalizedId, record);
        eventEmitter.emit(
                VdrEvents.CRED_DEF_CREATED,
                Map.of("id", normalizedId, "issuerId", issuerDid, "schemaId", schemaId));
        return record;
    }

    /**
     * Resolves a v1 credential definition.
     *
     * @param id credential definition identifier
     * @return the stored record
     * @throws VdrException if the identifier is blank or nothing is stored under it
     */
    public CredDefV1Record getCredDef(final String id) {
        final String normalizedId = validationService.requireNotBlank(id, "id");
        final CredDefV1Record record = credDefRegistry.get(normalizedId);
        if (record == null) {
            throw VdrException.notFound("creddef", normalizedId);
        }
        return record;
    }

    /**
     * Lists the v1 credential definitions.
     *
     * @return every stored v1 credential definition with its identifier
     */
    public List<RegistryEntry<CredDefV1Record>> listCredDefs() {
        return credDefRegistry.listAll();
    }

    /**
     * Creates a v1 revocation registry definition owned by the issuer its identifier names.
     *
     * <p>The referenced credential definition must be a v1 one, from the same issuer, and must
     * carry a revocation key: a CL_ACCUM registry for a definition without one could never be used.
     *
     * @param signerDid DID resolved from the verified token
     * @param id identifier under {@code <issuer DID>/anoncreds/v1/REV_REG_DEF/}
     * @param revRegDefJson the v1 revocation registry definition object
     * @return the stored record
     * @throws VdrException if the identifier or the object is malformed, {@code issuerId} differs
     *     from the identifier's DID, the signer is not that issuer, the identifier is taken, the
     *     credential definition is missing, belongs to another issuer or is not revocable, or the
     *     issuer DID is not active
     */
    public RevRegDefV1Record createRevRegDef(
            final String signerDid, final String id, final String revRegDefJson) {
        final String normalizedId =
                validationService.requireValidV1ObjectId(
                        id, AnonCredsObjectTypes.REV_REG_DEF, "id");
        final String issuerDid = validationService.requireIssuerDidOf(normalizedId, "id");
        final JsonNode revRegDef = validationService.requireRevRegDefV1(revRegDefJson);
        requireIssuer(revRegDef, issuerDid, "revRegDef");

        authorizationService.assertSignerOwnsEntity(
                signerDid, issuerDid, "revregdef", normalizedId);

        if (revRegDefRegistry.exists(normalizedId)) {
            throw VdrException.duplicate("revregdef", normalizedId);
        }
        final String credDefId = revRegDef.get("credDefId").asText();
        final CredDefV1Record credDef = credDefRegistry.get(credDefId);
        if (credDef == null) {
            throw VdrException.notFound("creddef", credDefId);
        }
        if (!issuerDid.equals(credDef.issuerId())) {
            throw VdrException.invalid(
                    "issuer '"
                            + issuerDid
                            + "' does not match issuer of referenced creddef '"
                            + credDefId
                            + "'");
        }
        if (!credDef.value().has("revocation")) {
            throw VdrException.invalid(
                    "creddef '" + credDefId + "' has no revocation key, so it is not revocable");
        }
        didService.assertDidActive(issuerDid);

        final RevRegDefV1Record record =
                new RevRegDefV1Record(
                        normalizedId,
                        issuerDid,
                        VdrTypes.REV_REG_CL_ACCUM,
                        credDefId,
                        revRegDef.get("tag").asText(),
                        revRegDef.get("value"),
                        signerDid,
                        txTimestamp.toString());
        revRegDefRegistry.put(normalizedId, record);
        eventEmitter.emit(
                VdrEvents.REV_REG_DEF_CREATED,
                Map.of("id", normalizedId, "issuerId", issuerDid, "credDefId", credDefId));
        return record;
    }

    /**
     * Resolves a v1 revocation registry definition.
     *
     * @param id definition identifier
     * @return the stored record
     * @throws VdrException if the identifier is blank or nothing is stored under it
     */
    public RevRegDefV1Record getRevRegDef(final String id) {
        final String normalizedId = validationService.requireNotBlank(id, "id");
        final RevRegDefV1Record record = revRegDefRegistry.get(normalizedId);
        if (record == null) {
            throw VdrException.notFound("revregdef", normalizedId);
        }
        return record;
    }

    /**
     * Lists the v1 revocation registry definitions.
     *
     * @return every stored v1 revocation registry definition with its identifier
     */
    public List<RegistryEntry<RevRegDefV1Record>> listRevRegDefs() {
        return revRegDefRegistry.listAll();
    }

    /**
     * Publishes the first status list of a v1 registry, at version 0.
     *
     * @param signerDid DID resolved from the verified token
     * @param revRegDefId parent v1 definition identifier
     * @param statusListJson the status list as the issuer submits it (no timestamp)
     * @return the stored record; {@code timestamp} is the transaction time in Unix seconds
     * @throws VdrException if the list is malformed or names another registry or issuer, its length
     *     is not the definition's {@code maxCredNum}, the definition is missing, the signer does
     *     not own it, or a list already exists for it
     */
    public RevStatusListRecord createStatusList(
            final String signerDid, final String revRegDefId, final String statusListJson) {
        final String normalizedId = validationService.requireNotBlank(revRegDefId, "revRegDefId");
        final JsonNode statusList = requireStatusListFor(normalizedId, statusListJson);

        final RevRegDefV1Record parent = requireOwnedDefinition(signerDid, normalizedId);
        requireFitsDefinition(statusList, parent);

        if (statusListRegistry.exists(normalizedId)) {
            throw VdrException.duplicate("revregentry", normalizedId);
        }

        final String now = txTimestamp.toString();
        final RevStatusListRecord record =
                new RevStatusListRecord(
                        normalizedId,
                        parent.issuerId(),
                        statusList.get("revocationList"),
                        statusList.get("currentAccumulator").asText(),
                        txTimestamp.getEpochSecond(),
                        0L,
                        now,
                        now);
        statusListRegistry.put(normalizedId, record);
        eventEmitter.emit(VdrEvents.REV_REG_ENTRY_CREATED, eventPayload(record));
        return record;
    }

    /**
     * Replaces the status list of a v1 registry and increments its version.
     *
     * @param signerDid DID resolved from the verified token
     * @param revRegDefId parent v1 definition identifier
     * @param statusListJson the new status list as the issuer submits it
     * @return the stored record
     * @throws VdrException on the conditions of {@link #createStatusList}, except that the list
     *     must already exist, and {@code FAILED_PRECONDITION} if its version is exhausted
     */
    public RevStatusListRecord updateStatusList(
            final String signerDid, final String revRegDefId, final String statusListJson) {
        final String normalizedId = validationService.requireNotBlank(revRegDefId, "revRegDefId");
        final JsonNode statusList = requireStatusListFor(normalizedId, statusListJson);

        final RevStatusListRecord existing = requireStatusList(normalizedId);
        requireFitsDefinition(statusList, requireOwnedDefinition(signerDid, normalizedId));
        return applyUpdate(existing, statusList);
    }

    /**
     * Replaces the status list of a v1 registry only while every guarded registry, v1 or v2, still
     * stands at the version the caller observed.
     *
     * <p>Same order and same guarantee as {@link
     * RevRegEntryService#updateRevRegEntryIfGuardsUnchanged}: inputs and guards are parsed first,
     * ownership is checked before any guard is read, and each guard is read inside the transaction,
     * so its key joins the read set and MVCC validation re-checks it at commit.
     *
     * @param signerDid DID resolved from the verified token
     * @param revRegDefId parent v1 definition identifier
     * @param statusListJson the new status list as the issuer submits it
     * @param guardsJson guard array; see {@link ValidationService#parseRevRegEntryGuards}
     * @return the stored record together with the guards it was conditioned on
     * @throws VdrException on the conditions of {@link #updateStatusList}, {@code NOT_FOUND} if a
     *     guarded registry is missing, or {@code FAILED_PRECONDITION} if one has moved
     */
    public GuardedStatusListUpdate updateStatusListIfGuardsUnchanged(
            final String signerDid,
            final String revRegDefId,
            final String statusListJson,
            final String guardsJson) {
        final String normalizedId = validationService.requireNotBlank(revRegDefId, "revRegDefId");
        final JsonNode statusList = requireStatusListFor(normalizedId, statusListJson);
        final List<RevRegEntryGuard> guards =
                validationService.parseRevRegEntryGuards(guardsJson, "guards");

        final RevStatusListRecord existing = requireStatusList(normalizedId);
        requireFitsDefinition(statusList, requireOwnedDefinition(signerDid, normalizedId));

        final List<CheckedRevRegEntryGuard> checkedGuards =
                revRegEntryService.checkGuards(
                        guards,
                        normalizedId,
                        new RevRegEntryRecord(normalizedId, null, existing.version()));
        return new GuardedStatusListUpdate(applyUpdate(existing, statusList), checkedGuards);
    }

    /**
     * Resolves the current status list of a v1 registry.
     *
     * @param revRegDefId parent v1 definition identifier
     * @return the stored record
     * @throws VdrException if the identifier is blank or no list exists
     */
    public RevStatusListRecord getStatusList(final String revRegDefId) {
        return requireStatusList(validationService.requireNotBlank(revRegDefId, "revRegDefId"));
    }

    /**
     * Returns every revision of a v1 status list, oldest first, from the peer's history index.
     *
     * @param revRegDefId parent v1 definition identifier
     * @return chronological revisions, empty if no list was ever created
     * @throws VdrException if the identifier is blank
     */
    public List<KeyRevision<RevStatusListRecord>> getStatusListHistory(final String revRegDefId) {
        return statusListRegistry.history(
                validationService.requireNotBlank(revRegDefId, "revRegDefId"));
    }

    private JsonNode requireStatusListFor(final String revRegDefId, final String statusListJson) {
        final JsonNode statusList = validationService.requireStatusListV1(statusListJson);
        validationService.requireMatchingIds(
                revRegDefId, statusList.get("revRegDefId").asText(), "statusList.revRegDefId");
        return statusList;
    }

    private RevStatusListRecord requireStatusList(final String revRegDefId) {
        final RevStatusListRecord record = statusListRegistry.get(revRegDefId);
        if (record == null) {
            throw VdrException.notFound("revregentry", revRegDefId);
        }
        return record;
    }

    private RevRegDefV1Record requireOwnedDefinition(
            final String signerDid, final String revRegDefId) {
        final RevRegDefV1Record parent = revRegDefRegistry.get(revRegDefId);
        if (parent == null) {
            throw VdrException.notFound("revregdef", revRegDefId);
        }
        authorizationService.assertSignerOwnsEntity(
                signerDid, parent.ownerId(), "revregdef", revRegDefId);
        return parent;
    }

    /** The list must name the definition's issuer and hold one bit per credential. */
    private void requireFitsDefinition(final JsonNode statusList, final RevRegDefV1Record parent) {
        requireIssuer(statusList, parent.issuerId(), "statusList");
        final long maxCredNum = parent.value().get("maxCredNum").asLong();
        final int length = statusList.get("revocationList").size();
        if (length != maxCredNum) {
            throw VdrException.invalid(
                    "statusList.revocationList has "
                            + length
                            + " entries but the registry's maxCredNum is "
                            + maxCredNum);
        }
    }

    private void requireIssuer(
            final JsonNode object, final String issuerDid, final String section) {
        if (!issuerDid.equals(object.get("issuerId").asText())) {
            throw VdrException.invalid(
                    section + ".issuerId must be '" + issuerDid + "', the issuer of the registry");
        }
    }

    private RevStatusListRecord applyUpdate(
            final RevStatusListRecord existing, final JsonNode statusList) {
        final RevStatusListRecord updated =
                new RevStatusListRecord(
                        existing.revRegDefId(),
                        existing.issuerId(),
                        statusList.get("revocationList"),
                        statusList.get("currentAccumulator").asText(),
                        txTimestamp.getEpochSecond(),
                        RevRegEntryVersion.next(existing.version()),
                        existing.createdAt(),
                        txTimestamp.toString());
        statusListRegistry.put(updated.revRegDefId(), updated);
        eventEmitter.emit(VdrEvents.REV_REG_ENTRY_UPDATED, eventPayload(updated));
        return updated;
    }

    private Map<String, Object> eventPayload(final RevStatusListRecord record) {
        return Map.of(
                "revRegDefId", record.revRegDefId(),
                "currentAccumulator", record.currentAccumulator(),
                "version", record.version());
    }
}
