package io.github.snktibor.vdr.contract;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.snktibor.vdr.context.SsiContext;
import io.github.snktibor.vdr.exception.VdrException;
import io.github.snktibor.vdr.ledger.KeyRevision;
import io.github.snktibor.vdr.ledger.RegistryEntry;
import io.github.snktibor.vdr.logic.AnonCredsV1Service;
import io.github.snktibor.vdr.logic.CheckedRevRegEntryGuard;
import io.github.snktibor.vdr.logic.GuardedRevRegEntryUpdate;
import io.github.snktibor.vdr.logic.ValidationService;
import io.github.snktibor.vdr.model.CredentialDefinitionRecord;
import io.github.snktibor.vdr.model.DidDocument;
import io.github.snktibor.vdr.model.RevRegDefRecord;
import io.github.snktibor.vdr.model.RevRegEntryRecord;
import io.github.snktibor.vdr.model.RevStatusListRecord;
import io.github.snktibor.vdr.model.SchemaRecord;
import io.github.snktibor.vdr.util.JsonUtil;
import java.util.List;
import java.util.function.Supplier;
import org.hyperledger.fabric.contract.Context;
import org.hyperledger.fabric.contract.ContractInterface;
import org.hyperledger.fabric.contract.annotation.Contract;
import org.hyperledger.fabric.contract.annotation.Transaction;
import org.hyperledger.fabric.shim.ChaincodeException;
import org.hyperledger.fabric.shim.ChaincodeStub;

/**
 * Layer 1: Contract API. This class serves as the entry point for all Hyperledger Fabric
 * transactions. It is responsible for routing transaction requests, performing basic
 * string-to-object conversions, and handling JSON serialization/deserialization.
 *
 * <p>Following the VDR 4-tier architecture, this layer contains NO business logic or direct ledger
 * I/O; instead, it delegates to {@link io.github.snktibor.vdr.logic.DidService} and other service
 * classes via {@link io.github.snktibor.vdr.context.SsiContext}.
 *
 * <p>Two object profiles share this contract. An identifier under {@code /anoncreds/v1/} names a
 * v1-profile object (CL credential definition, CL_ACCUM registry, revocation status list) and is
 * routed to {@link AnonCredsV1Service}; every other identifier takes the v2 path unchanged. The
 * routing reads nothing from the ledger, see {@link ValidationService#isV1ObjectId}.
 */
@Contract(name = "VdrContract")
public class VdrContract implements ContractInterface {

    /**
     * Creates a custom transaction context for SSI operations. Overriding this method allows us to
     * provide a specialized {@link SsiContext} that initializes registries and services for each
     * transaction.
     *
     * @param stub The Fabric ChaincodeStub used to interact with the ledger.
     * @return A new instance of {@link SsiContext}.
     */
    @Override
    public Context createContext(final ChaincodeStub stub) {
        return new SsiContext(stub);
    }

    /**
     * Registers a new Decentralized Identifier (DID) document on the ledger. This transaction
     * validates the input, ensures the DID does not already exist, and records the DID itself as
     * its own owner — registration is open and ownership is self-assigned first come, first served.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier for the DID, in {@code did:<method>:<method-specific-id>}
     *     syntax; no DID method is privileged.
     * @param didDocumentJson The raw JSON representation of the DID document.
     * @return The canonical JSON representation of the created {@link DidDocument}.
     * @throws ChaincodeException If validation fails or the DID already exists.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String createDid(final SsiContext ctx, final String id, final String didDocumentJson) {
        return execute(
                () -> {
                    final DidDocument document =
                            ctx.getServices().getDidService().createDid(id, didDocumentJson);
                    return JsonUtil.toCanonicalJson(document);
                });
    }

    /**
     * Retrieves an existing DID document from the ledger by its ID. This is a read-only transaction
     * (EVALUATE).
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier of the DID to retrieve.
     * @return The canonical JSON representation of the {@link DidDocument}.
     * @throws ChaincodeException If the DID document is not found.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String getDid(final SsiContext ctx, final String id) {
        return execute(
                () -> JsonUtil.toCanonicalJson(ctx.getServices().getDidService().getDid(id)));
    }

    /**
     * Deactivates a DID document, marking it as INACTIVE on the ledger. This operation follows the
     * SSI principle of an append-only ledger by using soft-deletion. Only the owner of the DID
     * document can perform this action.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier of the DID to deactivate.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON representation of the updated {@link DidDocument}.
     * @throws ChaincodeException If the caller is not the owner or the DID is not found.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String deactivateDid(final SsiContext ctx, final String id, final String jwt) {
        return execute(
                () ->
                        JsonUtil.toCanonicalJson(
                                ctx.getServices()
                                        .getDidService()
                                        .deactivateDid(
                                                requireSignerDid(ctx, jwt, "deactivateDid"), id)));
    }

    /**
     * Updates an existing DID document when it is still active and owned by the caller.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier of the DID to update.
     * @param didDocumentJson The replacement DID document JSON payload.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON representation of the updated {@link DidDocument}.
     * @throws ChaincodeException If validation or authorization fails.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String updateDid(
            final SsiContext ctx, final String id, final String didDocumentJson, final String jwt) {
        return execute(
                () ->
                        JsonUtil.toCanonicalJson(
                                ctx.getServices()
                                        .getDidService()
                                        .updateDid(
                                                requireSignerDid(ctx, jwt, "updateDid"),
                                                id,
                                                didDocumentJson)));
    }

    /**
     * Lists all registered DID documents on the ledger. Iterates through all entries stored under
     * the DID composite key namespace.
     *
     * @param ctx The custom SSI transaction context.
     * @return A JSON array containing all DID registry entries.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String listDids(final SsiContext ctx) {
        return execute(() -> toEntryList(ctx.getServices().getDidService().listDids()));
    }

    /**
     * Registers a new SSI Schema on the ledger. Schemas define the structure of credentials. This
     * method validates the schema structure and associates it with an issuer DID.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier for the schema: a DID URL rooted at the issuer's DID, which
     *     is the sole source of the issuer owning this schema (see {@link
     *     io.github.snktibor.vdr.logic.ValidationService#requireValidObjectId}).
     * @param name The human-readable name of the schema.
     * @param version The version string of the schema.
     * @param attrNamesJson A JSON array of attribute names defined in the schema.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON representation of the created {@link SchemaRecord}.
     * @throws ChaincodeException If validation fails or the schema ID is duplicated.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String createSchema(
            final SsiContext ctx,
            final String id,
            final String name,
            final String version,
            final String attrNamesJson,
            final String jwt) {
        return execute(
                () -> {
                    final SchemaRecord schemaRecord =
                            ctx.getServices()
                                    .getSchemaService()
                                    .createSchema(
                                            requireSignerDid(ctx, jwt, "createSchema"),
                                            id,
                                            name,
                                            version,
                                            attrNamesJson);
                    return JsonUtil.toCanonicalJson(schemaRecord);
                });
    }

    /**
     * Retrieves an existing Schema from the ledger by its ID.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier of the schema to retrieve.
     * @return The canonical JSON representation of the {@link SchemaRecord}.
     * @throws ChaincodeException If the schema is not found.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String getSchema(final SsiContext ctx, final String id) {
        return execute(
                () -> JsonUtil.toCanonicalJson(ctx.getServices().getSchemaService().getSchema(id)));
    }

    /**
     * Lists all registered Schemas on the ledger.
     *
     * @param ctx The custom SSI transaction context.
     * @return A JSON array containing all schema registry entries.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String listSchemas(final SsiContext ctx) {
        return execute(() -> toEntryList(ctx.getServices().getSchemaService().listSchemas()));
    }

    /**
     * Creates a new Credential Definition on the ledger. A credential definition describes the
     * structure and details of a verifiable credential. It is linked to a schema and an issuer DID,
     * with the signer DID recorded as owner.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier for the credential definition: a DID URL rooted at the
     *     issuer's DID, which is the sole source of the issuer who owns this credential definition
     *     (see {@link io.github.snktibor.vdr.logic.ValidationService#requireValidObjectId}).
     * @param schemaId The ID of the schema this credential definition adheres to.
     * @param type The credential definition type; must be allowlisted (see {@link
     *     io.github.snktibor.vdr.logic.VdrTypes#CRED_DEF_TYPES}).
     * @param tag An arbitrary tag for the credential definition.
     * @param publicMetadataJson Optional public metadata associated with the credential definition
     *     as a JSON string.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON representation of the created {@link CredentialDefinitionRecord}.
     * @throws ChaincodeException If validation fails, the schema or issuer DID is missing, the
     *     issuer DID is not active, or the ID is duplicated.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String createCredDef(
            final SsiContext ctx,
            final String id,
            final String schemaId,
            final String type,
            final String tag,
            final String publicMetadataJson,
            final String jwt) {
        return execute(
                () -> {
                    final CredentialDefinitionRecord credDefRecord =
                            ctx.getServices()
                                    .getCredentialDefinitionService()
                                    .createCredDef(
                                            requireSignerDid(ctx, jwt, "createCredDef"),
                                            id,
                                            schemaId,
                                            type,
                                            tag,
                                            publicMetadataJson);
                    return JsonUtil.toCanonicalJson(credDefRecord);
                });
    }

    /**
     * Retrieves an existing Credential Definition from the ledger by its ID.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier of the credential definition to retrieve.
     * @return The canonical JSON representation of the {@link CredentialDefinitionRecord}.
     * @throws ChaincodeException If the credential definition is not found.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String getCredDef(final SsiContext ctx, final String id) {
        return execute(
                () -> {
                    if (ValidationService.isV1ObjectId(id)) {
                        return JsonUtil.toCanonicalJson(
                                ctx.getServices().getAnonCredsV1Service().getCredDef(id));
                    }
                    return JsonUtil.toCanonicalJson(
                            ctx.getServices().getCredentialDefinitionService().getCredDef(id));
                });
    }

    /**
     * Creates a v1-profile credential definition: the AnonCreds v1 object with a CL public key, as
     * the v1 agent frameworks produce it. {@link #getCredDef} resolves it by the same identifier.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The identifier, {@code <issuer DID>/anoncreds/v1/PUBLIC_CRED_DEF/<UUIDv7>}.
     * @param credDefJson The v1 object: exactly {@code issuerId}, {@code schemaId}, {@code type}
     *     ({@code CL}), {@code tag} and {@code value}; see {@link
     *     ValidationService#requireCredDefV1}.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON of the stored record: the v1 object plus {@code id}, {@code
     *     ownerId} and {@code createdAt}.
     * @throws ChaincodeException If validation fails, the issuer does not match, the schema is
     *     missing, the issuer DID is not active, or the ID is duplicated.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String createCredDefV1(
            final SsiContext ctx, final String id, final String credDefJson, final String jwt) {
        return execute(
                () ->
                        JsonUtil.toCanonicalJson(
                                ctx.getServices()
                                        .getAnonCredsV1Service()
                                        .createCredDef(
                                                requireSignerDid(ctx, jwt, "createCredDefV1"),
                                                id,
                                                credDefJson)));
    }

    /**
     * Lists all registered Credential Definitions on the ledger: the v2 ones, then the v1 ones. The
     * identifier tells the two apart ({@code /anoncreds/v1/}), and with it the shape of the value.
     *
     * @param ctx The custom SSI transaction context.
     * @return A JSON array containing all credential definition registry entries.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String listCredDefs(final SsiContext ctx) {
        return execute(
                () ->
                        toEntryList(
                                ctx.getServices().getCredentialDefinitionService().listCredDefs(),
                                ctx.getServices().getAnonCredsV1Service().listCredDefs()));
    }

    /**
     * Creates a new Revocation Registry Definition on the ledger. A revocation registry definition
     * publishes the parameters, capacity, and public cryptographic keys used to revoke credentials
     * under the tails-free AnonCreds v2 VB20 accumulator scheme. It is linked to a credential
     * definition and an issuer DID, with the signer DID recorded as owner, and strictly immutable
     * once created.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier for the revocation registry definition: a DID URL rooted at
     *     the issuer's DID, which is the sole source of the issuer who owns this revocation
     *     registry definition (see {@link
     *     io.github.snktibor.vdr.logic.ValidationService#requireValidObjectId}).
     * @param credDefId The ID of the credential definition this registry revokes against.
     * @param type The revocation scheme identifier; must be allowlisted (see {@link
     *     io.github.snktibor.vdr.logic.VdrTypes#REV_REG_DEF_TYPES}).
     * @param publicKeysJson The public revocation keys JSON object; exactly one field
     *     'revocationVerifyingKey' holding a compressed BLS12-381 G2 point as 192 lowercase hex
     *     characters.
     * @param maxCredNum The maximum number of credentials the registry can track.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON representation of the created {@link RevRegDefRecord}.
     * @throws ChaincodeException If validation fails, the credential definition or issuer DID is
     *     missing or inconsistent, the issuer DID is not active, or the ID is duplicated.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String createRevRegDef(
            final SsiContext ctx,
            final String id,
            final String credDefId,
            final String type,
            final String publicKeysJson,
            final long maxCredNum,
            final String jwt) {
        return execute(
                () -> {
                    final RevRegDefRecord revRegDefRecord =
                            ctx.getServices()
                                    .getRevRegDefService()
                                    .createRevRegDef(
                                            requireSignerDid(ctx, jwt, "createRevRegDef"),
                                            id,
                                            credDefId,
                                            type,
                                            publicKeysJson,
                                            maxCredNum);
                    return JsonUtil.toCanonicalJson(revRegDefRecord);
                });
    }

    /**
     * Retrieves an existing Revocation Registry Definition from the ledger by its ID.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The unique identifier of the revocation registry definition to retrieve.
     * @return The canonical JSON representation of the {@link RevRegDefRecord}.
     * @throws ChaincodeException If the revocation registry definition is not found.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String getRevRegDef(final SsiContext ctx, final String id) {
        return execute(
                () -> {
                    if (ValidationService.isV1ObjectId(id)) {
                        return JsonUtil.toCanonicalJson(
                                ctx.getServices().getAnonCredsV1Service().getRevRegDef(id));
                    }
                    return JsonUtil.toCanonicalJson(
                            ctx.getServices().getRevRegDefService().getRevRegDef(id));
                });
    }

    /**
     * Creates a v1-profile revocation registry definition: the AnonCreds v1 CL_ACCUM object, tails
     * file location and hash included. {@link #getRevRegDef} resolves it by the same identifier,
     * and the registry's status lists go through the revocation registry entry transactions.
     *
     * @param ctx The custom SSI transaction context.
     * @param id The identifier, {@code <issuer DID>/anoncreds/v1/REV_REG_DEF/<UUIDv7>}.
     * @param revRegDefJson The v1 object: exactly {@code issuerId}, {@code revocDefType} ({@code
     *     CL_ACCUM}), {@code credDefId}, {@code tag} and {@code value}; see {@link
     *     ValidationService#requireRevRegDefV1}.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON of the stored record: the v1 object plus {@code id}, {@code
     *     ownerId} and {@code createdAt}.
     * @throws ChaincodeException If validation fails, the issuer does not match, the credential
     *     definition is missing, foreign or not revocable, the issuer DID is not active, or the ID
     *     is duplicated.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String createRevRegDefV1(
            final SsiContext ctx, final String id, final String revRegDefJson, final String jwt) {
        return execute(
                () ->
                        JsonUtil.toCanonicalJson(
                                ctx.getServices()
                                        .getAnonCredsV1Service()
                                        .createRevRegDef(
                                                requireSignerDid(ctx, jwt, "createRevRegDefV1"),
                                                id,
                                                revRegDefJson)));
    }

    /**
     * Lists all registered Revocation Registry Definitions on the ledger: the v2 ones, then the v1
     * ones, told apart by the identifier as in {@link #listCredDefs}.
     *
     * @param ctx The custom SSI transaction context.
     * @return A JSON array containing all revocation registry definition registry entries.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String listRevRegDefs(final SsiContext ctx) {
        return execute(
                () ->
                        toEntryList(
                                ctx.getServices().getRevRegDefService().listRevRegDefs(),
                                ctx.getServices().getAnonCredsV1Service().listRevRegDefs()));
    }

    /**
     * Creates the genesis Revocation Registry Entry for a revocation registry definition. The entry
     * stores the off-chain-computed VB20 accumulator value (a compressed BLS12-381 G1 point in
     * canonical hex form) — never a bit-string of revoked indices — and is the only mutable record
     * type in the VDR. Only the owner of the parent revocation registry definition may create it.
     *
     * <p>For a v1 registry ({@code revRegDefId} under {@code /anoncreds/v1/}) {@code accumValue}
     * carries the revocation status list instead: a JSON object with exactly {@code issuerId},
     * {@code revRegDefId}, {@code revocationList} and {@code currentAccumulator}. The registry adds
     * {@code timestamp}, the transaction time in Unix seconds.
     *
     * @param ctx The custom SSI transaction context.
     * @param revRegDefId The ID of the parent revocation registry definition, which is also the
     *     entry's own identity: exactly one entry exists per definition.
     * @param accumValue The genesis accumulator value computed off chain by the issuer: a
     *     compressed BLS12-381 G1 point as exactly 96 lowercase hex characters.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON representation of the created {@link RevRegEntryRecord}.
     * @throws ChaincodeException If validation fails, the parent revocation registry definition is
     *     missing, the caller does not own it, or an entry already exists for it.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String createRevRegEntry(
            final SsiContext ctx,
            final String revRegDefId,
            final String accumValue,
            final String jwt) {
        return execute(
                () -> {
                    if (ValidationService.isV1ObjectId(revRegDefId)) {
                        return JsonUtil.toCanonicalJson(
                                ctx.getServices()
                                        .getAnonCredsV1Service()
                                        .createStatusList(
                                                requireSignerDid(ctx, jwt, "createRevRegEntry"),
                                                revRegDefId,
                                                accumValue));
                    }
                    final RevRegEntryRecord revRegEntryRecord =
                            ctx.getServices()
                                    .getRevRegEntryService()
                                    .createRevRegEntry(
                                            requireSignerDid(ctx, jwt, "createRevRegEntry"),
                                            revRegDefId,
                                            accumValue);
                    return JsonUtil.toCanonicalJson(revRegEntryRecord);
                });
    }

    /**
     * Replaces the accumulator value of an existing Revocation Registry Entry in place. Each
     * successful update increments the entry's audit version; concurrent submits against the same
     * key are serialized by Fabric MVCC validation. Only the owner of the parent revocation
     * registry definition may update the entry.
     *
     * <p>For a v1 registry ({@code revRegDefId} under {@code /anoncreds/v1/}) {@code accumValue}
     * carries the revocation status list instead: a JSON object with exactly {@code issuerId},
     * {@code revRegDefId}, {@code revocationList} and {@code currentAccumulator}. The registry adds
     * {@code timestamp}, the transaction time in Unix seconds.
     *
     * @param ctx The custom SSI transaction context.
     * @param revRegDefId The ID of the parent revocation registry definition whose entry to update.
     * @param accumValue The replacement accumulator value computed off chain by the issuer: a
     *     compressed BLS12-381 G1 point as exactly 96 lowercase hex characters.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return The canonical JSON representation of the updated {@link RevRegEntryRecord}.
     * @throws ChaincodeException If validation fails, the entry or its parent definition is
     *     missing, or the caller does not own the parent revocation registry definition.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String updateRevRegEntry(
            final SsiContext ctx,
            final String revRegDefId,
            final String accumValue,
            final String jwt) {
        return execute(
                () -> {
                    if (ValidationService.isV1ObjectId(revRegDefId)) {
                        return JsonUtil.toCanonicalJson(
                                ctx.getServices()
                                        .getAnonCredsV1Service()
                                        .updateStatusList(
                                                requireSignerDid(ctx, jwt, "updateRevRegEntry"),
                                                revRegDefId,
                                                accumValue));
                    }
                    return JsonUtil.toCanonicalJson(
                            ctx.getServices()
                                    .getRevRegEntryService()
                                    .updateRevRegEntry(
                                            requireSignerDid(ctx, jwt, "updateRevRegEntry"),
                                            revRegDefId,
                                            accumValue));
                });
    }

    /**
     * Replaces the accumulator value of a Revocation Registry Entry only while every registry named
     * in {@code guardsJson} still stands at the version the caller observed. Otherwise the
     * transaction is rejected with {@code FAILED_PRECONDITION} and writes nothing.
     *
     * <p>This is the conditional counterpart of {@link #updateRevRegEntry}, not a replacement for
     * it: the plain update stays the right call for an issuer whose revocation depends on no other
     * registry's state. What the guarded path adds is that the guarded entries are read inside the
     * transaction, so their keys join its read set and Fabric MVCC validation re-checks them at
     * commit time — the check a client-side query before submitting cannot give. The target may
     * name itself as a guard, turning the update into a compare-and-swap on its own version.
     *
     * <p>The response carries two version numbers under deliberately different names. {@code
     * entry.version} is the target's version after this update, the value a later update of the
     * same entry submits as its own expected version. Each {@code guards[i].checkedVersion} is the
     * version that guard was tested against, the value a later update submits to guard that
     * registry again. For a self-guard the two differ by exactly one, and swapping them fails.
     *
     * <p>For a v1 registry ({@code revRegDefId} under {@code /anoncreds/v1/}) {@code accumValue}
     * carries the revocation status list instead: a JSON object with exactly {@code issuerId},
     * {@code revRegDefId}, {@code revocationList} and {@code currentAccumulator}. The registry adds
     * {@code timestamp}, the transaction time in Unix seconds. A guard may name a registry of
     * either profile, whatever the profile of the target: it compares versions only, and both kinds
     * of record carry one.
     *
     * @param ctx The custom SSI transaction context.
     * @param revRegDefId The ID of the parent revocation registry definition whose entry to update.
     * @param accumValue The replacement accumulator value computed off chain by the issuer: a
     *     compressed BLS12-381 G1 point as exactly 96 lowercase hex characters.
     * @param guardsJson A JSON array of guards, each an object with exactly {@code revRegDefId} and
     *     an integral {@code expectedVersion}. The array must be non-empty, may not name a registry
     *     twice, may not repeat a key inside an element, and may not carry trailing content: the
     *     token's scope digest binds this text literally, so it must have exactly one reading. A
     *     client therefore serializes it once and submits the identical string it signed.
     * @param jwt The JWT token containing the issuer claim for authentication and authorization.
     * @return A canonical JSON object with {@code entry}, the updated {@link RevRegEntryRecord},
     *     and {@code guards}, one {@code revRegDefId}/{@code checkedVersion} pair per guard in
     *     submission order.
     * @throws ChaincodeException If validation fails, the entry, its parent definition or a guarded
     *     entry is missing, the caller does not own the parent revocation registry definition, or a
     *     guarded registry has moved off its expected version.
     */
    @Transaction(intent = Transaction.TYPE.SUBMIT)
    public String updateRevRegEntryIfGuardsUnchanged(
            final SsiContext ctx,
            final String revRegDefId,
            final String accumValue,
            final String guardsJson,
            final String jwt) {
        return execute(
                () -> {
                    if (ValidationService.isV1ObjectId(revRegDefId)) {
                        final AnonCredsV1Service.GuardedStatusListUpdate update =
                                ctx.getServices()
                                        .getAnonCredsV1Service()
                                        .updateStatusListIfGuardsUnchanged(
                                                requireSignerDid(
                                                        ctx,
                                                        jwt,
                                                        "updateRevRegEntryIfGuardsUnchanged"),
                                                revRegDefId,
                                                accumValue,
                                                guardsJson);
                        return guardedResponse(update.entry(), update.checkedGuards());
                    }
                    final GuardedRevRegEntryUpdate update =
                            ctx.getServices()
                                    .getRevRegEntryService()
                                    .updateRevRegEntryIfGuardsUnchanged(
                                            requireSignerDid(
                                                    ctx, jwt, "updateRevRegEntryIfGuardsUnchanged"),
                                            revRegDefId,
                                            accumValue,
                                            guardsJson);
                    return guardedResponse(update.getEntry(), update.getCheckedGuards());
                });
    }

    /**
     * Renders a guarded update's response: the updated record under {@code entry}, and one {@code
     * revRegDefId}/{@code checkedVersion} pair per guard in submission order.
     *
     * @param entry the updated record of either profile
     * @param checkedGuards the guards that passed
     * @return canonical JSON response
     */
    private String guardedResponse(
            final Object entry, final List<CheckedRevRegEntryGuard> checkedGuards) {
        final ArrayNode guards = JsonUtil.arrayNode();
        for (final CheckedRevRegEntryGuard guard : checkedGuards) {
            final ObjectNode item = JsonUtil.objectNode();
            item.put("revRegDefId", guard.getRevRegDefId());
            // The version the service read out of world state, not the one submitted.
            item.put("checkedVersion", guard.getCheckedVersion());
            guards.add(item);
        }
        final ObjectNode response = JsonUtil.objectNode();
        response.set("entry", JsonUtil.readTree(JsonUtil.toCanonicalJson(entry)));
        response.set("guards", guards);
        return JsonUtil.toCanonicalJson(response);
    }

    /**
     * Retrieves the Revocation Registry Entry for a revocation registry definition.
     *
     * @param ctx The custom SSI transaction context.
     * @param revRegDefId The ID of the parent revocation registry definition whose entry to
     *     retrieve.
     * @return The canonical JSON representation of the {@link RevRegEntryRecord}.
     * @throws ChaincodeException If no entry exists for the revocation registry definition.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String getRevRegEntry(final SsiContext ctx, final String revRegDefId) {
        return execute(
                () -> {
                    if (ValidationService.isV1ObjectId(revRegDefId)) {
                        return JsonUtil.toCanonicalJson(
                                ctx.getServices()
                                        .getAnonCredsV1Service()
                                        .getStatusList(revRegDefId));
                    }
                    return JsonUtil.toCanonicalJson(
                            ctx.getServices().getRevRegEntryService().getRevRegEntry(revRegDefId));
                });
    }

    /**
     * Returns the accumulator revision history of a Revocation Registry Entry, oldest first. A
     * verifier can use this to resolve the accumulator value that was current at a given point in
     * time, since entry updates overwrite the value in place.
     *
     * <p>Every array element has the same shape, so a client binds against one schema: {@code
     * txId}, {@code timestamp} (the writing client's declared transaction time — audit metadata,
     * not attested), {@code deleted}, {@code accumValue} and {@code version}. Should a future
     * revision ever delete the entry, that revision carries {@code "deleted":true} and JSON {@code
     * null} for both record fields. An empty array means no entry was ever created for the
     * definition.
     *
     * <p>For a v1 registry each element carries the status list instead of the accumulator: {@code
     * txId}, {@code timestamp}, {@code deleted}, {@code revocationList}, {@code currentAccumulator}
     * and {@code version}. A resolver asked for the list valid at a time takes the last element
     * whose {@code timestamp} is not later than that time.
     *
     * @param ctx The custom SSI transaction context.
     * @param revRegDefId The ID of the parent revocation registry definition whose entry history to
     *     retrieve.
     * @return A canonical JSON array of revisions in chronological (oldest-first) order.
     */
    @Transaction(intent = Transaction.TYPE.EVALUATE)
    public String getRevRegEntryHistory(final SsiContext ctx, final String revRegDefId) {
        return execute(
                () -> {
                    if (ValidationService.isV1ObjectId(revRegDefId)) {
                        return statusListHistory(
                                ctx.getServices()
                                        .getAnonCredsV1Service()
                                        .getStatusListHistory(revRegDefId));
                    }
                    final List<KeyRevision<RevRegEntryRecord>> revisions =
                            ctx.getServices()
                                    .getRevRegEntryService()
                                    .getRevRegEntryHistory(revRegDefId);
                    final ArrayNode results = JsonUtil.arrayNode();
                    for (final KeyRevision<RevRegEntryRecord> revision : revisions) {
                        final ObjectNode item = JsonUtil.objectNode();
                        item.put("txId", revision.getTxId());
                        item.put(
                                "timestamp",
                                revision.getTimestamp() == null
                                        ? null
                                        : revision.getTimestamp().toString());
                        item.put("deleted", revision.isDeleted());
                        if (revision.isDeleted()) {
                            item.putNull("accumValue");
                            item.putNull("version");
                        } else {
                            item.put("accumValue", revision.getValue().getAccumValue());
                            item.put("version", revision.getValue().getVersion());
                        }
                        results.add(item);
                    }
                    return JsonUtil.toCanonicalJson(results);
                });
    }

    /**
     * Renders a v1 status list history in the envelope of the v2 one: {@code txId}, {@code
     * timestamp} and {@code deleted}, then the list's own fields, JSON null on a tombstone.
     *
     * @param revisions revisions oldest first
     * @return canonical JSON array
     */
    private String statusListHistory(final List<KeyRevision<RevStatusListRecord>> revisions) {
        final ArrayNode results = JsonUtil.arrayNode();
        for (final KeyRevision<RevStatusListRecord> revision : revisions) {
            final ObjectNode item = JsonUtil.objectNode();
            item.put("txId", revision.getTxId());
            item.put(
                    "timestamp",
                    revision.getTimestamp() == null ? null : revision.getTimestamp().toString());
            item.put("deleted", revision.isDeleted());
            if (revision.isDeleted()) {
                item.putNull("revocationList");
                item.putNull("currentAccumulator");
                item.putNull("version");
            } else {
                item.set("revocationList", revision.getValue().revocationList());
                item.put("currentAccumulator", revision.getValue().currentAccumulator());
                item.put("version", revision.getValue().version());
            }
            results.add(item);
        }
        return JsonUtil.toCanonicalJson(results);
    }

    /**
     * Validates JWT and returns authenticated signer DID for submit transactions.
     *
     * <p>The validator re-derives the token's transaction scope from the invocation itself: the
     * plain method name plus the submitted arguments read from the stub. Every JWT-gated
     * transaction takes the token as its final argument by convention; this is enforced here so the
     * scope digest is always computed over exactly the non-JWT arguments the client submitted.
     *
     * @param ctx transaction context with scoped service graph
     * @param jwt compact JWT token
     * @param method plain transaction method name being invoked (no contract-name prefix)
     * @return signer DID resolved from validated token
     */
    private String requireSignerDid(final SsiContext ctx, final String jwt, final String method) {
        final List<String> parameters = ctx.getStub().getParameters();
        final int lastIndex = parameters.size() - 1;
        if (lastIndex < 0 || !parameters.get(lastIndex).equals(jwt)) {
            throw VdrException.unauthorized(
                    "authorization failed: jwt must be the final transaction argument");
        }
        final List<String> scopeArgs = parameters.subList(0, lastIndex);
        return ctx.getServices()
                .getJwtValidator()
                .validate(jwt, ctx.getTxTimestamp(), method, scopeArgs)
                .getSignerDid();
    }

    /**
     * Converts lists of {@link RegistryEntry} objects into one canonical JSON array string, in the
     * order given. Each entry in the resulting JSON array will contain an "id" field and a "value"
     * field representing the serialized domain object.
     *
     * @param entryLists The lists of {@link RegistryEntry} objects to convert.
     * @return A canonical JSON array string of the entries.
     */
    @SafeVarargs
    private String toEntryList(final List<? extends RegistryEntry<?>>... entryLists) {
        final ArrayNode results = JsonUtil.arrayNode();
        for (final List<? extends RegistryEntry<?>> entries : entryLists) {
            for (final RegistryEntry<?> entry : entries) {
                final ObjectNode item = JsonUtil.objectNode();
                item.put("id", entry.getId());
                item.set("value", JsonUtil.readTree(JsonUtil.toCanonicalJson(entry.getValue())));
                results.add(item);
            }
        }
        return JsonUtil.toCanonicalJson(results);
    }

    /**
     * Executes a given action and wraps any {@link VdrException} into a Fabric {@link
     * ChaincodeException}. This ensures that business logic exceptions are properly translated into
     * Fabric-specific error codes and messages, preventing raw exceptions from propagating.
     *
     * @param <T> The return type of the action.
     * @param action The supplier function encapsulating the business logic to execute.
     * @return The result of the action.
     * @throws ChaincodeException If a {@link VdrException} occurs during execution.
     */
    private <T> T execute(final Supplier<T> action) {
        try {
            return action.get();
        } catch (final VdrException exception) {
            throw new ChaincodeException(exception.getMessage(), exception.getErrorCode());
        }
    }
}
