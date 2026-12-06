package io.github.snktibor.vdr.e2e.entity;

import static org.junit.jupiter.api.Assertions.fail;

import io.github.snktibor.vdr.TestVectors;
import io.github.snktibor.vdr.e2e.support.ScenarioContext;
import io.github.snktibor.vdr.e2e.support.TransactionExecutor;
import io.github.snktibor.vdr.logic.AnonCredsObjectTypes;
import io.github.snktibor.vdr.logic.VdrTypes;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Provisions revocation registries that share nothing with each other.
 *
 * <p>The lifecycle handlers memoise one implicit issuer DID, schema, credential definition and
 * revocation registry definition per scenario, so every entry they create belongs to the same
 * registry. A cross-registry scenario needs the opposite: two owners that cannot authorise each
 * other's writes and two ledger keys that cannot collide. Since {@code createRevRegDef} requires
 * the definition's issuer to match the issuer of the referenced credential definition, independence
 * has to start at the DID and run through the whole chain — DID, schema, credential definition,
 * definition, genesis entry.
 *
 * <p>The handle passed in resolves to the definition id, matching how {@link
 * RevRegEntryEntityHandler} addresses an entry by its parent definition.
 *
 * <p>A registry is provisioned in either profile: v2 (VB20, an accumulator per entry) or v1
 * (CL_ACCUM, a revocation status list per entry). Both answer {@code getRevRegEntry} with a {@code
 * version}, which is all the concurrency steps read.
 */
public class IndependentRegistryFixture {

    private static final String SCHEMA_NAME = "Test Schema";
    private static final String SCHEMA_VERSION = "1.0";
    private static final String SCHEMA_ATTRIBUTES = "[\"attr1\", \"attr2\"]";
    private static final String CRED_DEF_TAG = "tag-1";
    private static final String GENESIS_ACCUM_VALUE = TestVectors.accumValue("accum-genesis");

    private final TransactionExecutor executor;
    private final ScenarioContext context;
    private final DidEntityHandler didHandler;
    private final List<String> provisionedHandles = new ArrayList<>();
    private final Set<String> v1Handles = new HashSet<>();

    /** Capacity of every v1 registry here: a short list keeps the written state small. */
    private static final int V1_MAX_CRED_NUM = 8;

    public IndependentRegistryFixture(
            final TransactionExecutor executor,
            final ScenarioContext context,
            final DidEntityHandler didHandler) {
        this.executor = executor;
        this.context = context;
        this.didHandler = didHandler;
    }

    /**
     * Creates a registry owned by a freshly minted issuer, up to and including its genesis entry.
     *
     * @param handle scenario-facing name; resolves to the definition id afterwards
     */
    public void provision(final String handle) {
        provision(handle, false);
    }

    /**
     * Creates a v1-profile registry owned by a freshly minted issuer: CL credential definition,
     * CL_ACCUM definition and a genesis status list with every credential valid.
     *
     * @param handle scenario-facing name; resolves to the definition id afterwards
     */
    public void provisionV1(final String handle) {
        provision(handle, true);
    }

    private void provision(final String handle, final boolean v1) {
        final String issuerSeed = handle + "-issuer";
        didHandler.create(issuerSeed);
        requireSuccess(handle, "issuer DID");
        final String issuerDid = context.resolveId(issuerSeed);
        final KeyPair keyPair = context.requireDidKeyPair(issuerDid);

        final String schemaId =
                AbstractEntityHandler.mintObjectId(issuerDid, AnonCredsObjectTypes.SCHEMA);
        executor.submitSigned(
                "createSchema",
                issuerDid,
                keyPair,
                schemaId,
                SCHEMA_NAME,
                SCHEMA_VERSION,
                SCHEMA_ATTRIBUTES);
        requireSuccess(handle, "schema");

        final String revRegDefId =
                v1
                        ? provisionV1Registry(handle, issuerDid, keyPair, schemaId)
                        : provisionV2Registry(handle, issuerDid, keyPair, schemaId);

        context.setEffectiveId(handle, revRegDefId);
        context.recordOwner(revRegDefId, issuerDid);
        provisionedHandles.add(handle);
        if (v1) {
            v1Handles.add(handle);
        }
    }

    private String provisionV2Registry(
            final String handle,
            final String issuerDid,
            final KeyPair keyPair,
            final String schemaId) {
        final String credDefId =
                AbstractEntityHandler.mintObjectId(issuerDid, AnonCredsObjectTypes.PUBLIC_CRED_DEF);
        executor.submitSigned(
                "createCredDef",
                issuerDid,
                keyPair,
                credDefId,
                schemaId,
                VdrTypes.CRED_DEF_BBS_V1,
                CRED_DEF_TAG,
                "{}");
        requireSuccess(handle, "credential definition");

        final String revRegDefId =
                AbstractEntityHandler.mintObjectId(issuerDid, AnonCredsObjectTypes.REV_REG_DEF);
        executor.submitSigned(
                "createRevRegDef",
                issuerDid,
                keyPair,
                revRegDefId,
                credDefId,
                VdrTypes.REV_REG_VB20_V1,
                TestVectors.REVOCATION_PUBLIC_KEYS_JSON,
                "1000");
        requireSuccess(handle, "revocation registry definition");

        executor.submitSigned(
                "createRevRegEntry", issuerDid, keyPair, revRegDefId, GENESIS_ACCUM_VALUE);
        requireSuccess(handle, "genesis entry");
        return revRegDefId;
    }

    private String provisionV1Registry(
            final String handle,
            final String issuerDid,
            final KeyPair keyPair,
            final String schemaId) {
        final String credDefId = v1ObjectId(issuerDid, AnonCredsObjectTypes.PUBLIC_CRED_DEF);
        executor.submitSigned(
                "createCredDefV1",
                issuerDid,
                keyPair,
                credDefId,
                TestVectors.v1CredDefJson(issuerDid, schemaId));
        requireSuccess(handle, "v1 credential definition");

        final String revRegDefId = v1ObjectId(issuerDid, AnonCredsObjectTypes.REV_REG_DEF);
        executor.submitSigned(
                "createRevRegDefV1",
                issuerDid,
                keyPair,
                revRegDefId,
                TestVectors.v1RevRegDefJson(issuerDid, credDefId, V1_MAX_CRED_NUM));
        requireSuccess(handle, "v1 revocation registry definition");

        executor.submitSigned(
                "createRevRegEntry",
                issuerDid,
                keyPair,
                revRegDefId,
                TestVectors.v1StatusListJson(
                        issuerDid, revRegDefId, V1_MAX_CRED_NUM, "accum-genesis"));
        requireSuccess(handle, "genesis status list");
        return revRegDefId;
    }

    private static String v1ObjectId(final String issuerDid, final String objectType) {
        return AbstractEntityHandler.mintObjectId(issuerDid, objectType)
                .replace("/anoncreds/v2/", "/anoncreds/v1/");
    }

    /**
     * The value an update of {@code handle} submits for an accumulator alias: the accumulator
     * itself for a v2 registry, and for a v1 registry a status list that revokes credential 0 and
     * carries an accumulator string derived from the alias.
     *
     * @param handle provisioned registry
     * @param accumAlias feature-file accumulator alias
     * @return the {@code accumValue} argument of the update
     */
    public String revocationValue(final String handle, final String accumAlias) {
        if (!v1Handles.contains(handle)) {
            return TestVectors.accumValue(accumAlias);
        }
        return TestVectors.v1StatusListJson(
                issuerDid(handle), revRegDefId(handle), V1_MAX_CRED_NUM, accumAlias, 0);
    }

    /** Handles provisioned in this scenario, in provisioning order. */
    public List<String> provisionedHandles() {
        return List.copyOf(provisionedHandles);
    }

    /** The definition id a handle resolves to. */
    public String revRegDefId(final String handle) {
        if (!context.hasEffectiveId(handle)) {
            throw new IllegalStateException(
                    "No independent registry provisioned under handle '" + handle + "'.");
        }
        return context.resolveId(handle);
    }

    /** The issuer DID that owns the registry behind {@code handle}. */
    public String issuerDid(final String handle) {
        return context.requireOwner(revRegDefId(handle));
    }

    /** The signing key pair of the issuer that owns the registry behind {@code handle}. */
    public KeyPair issuerKeyPair(final String handle) {
        return context.requireDidKeyPair(issuerDid(handle));
    }

    private void requireSuccess(final String handle, final String stage) {
        if (context.lastTransactionException() != null) {
            fail(
                    "Setup failed: could not create the "
                            + stage
                            + " of independent registry '"
                            + handle
                            + "'. Error: "
                            + context.lastTransactionException().getMessage());
        }
    }
}
