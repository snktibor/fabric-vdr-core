package io.github.snktibor.vdr.ledger;

/**
 * Canonical composite-key object type prefixes for VDR ledger records.
 *
 * <p>These constants define deterministic namespace segments used by layer-4 registries when
 * creating Fabric composite keys. Centralizing them prevents accidental key collisions and keeps
 * storage conventions consistent across DID, schema, credential definition, and revocation registry
 * entities.
 */
public final class LedgerNamespaces {

    /** Composite-key namespace for DID documents. */
    public static final String DID = "DID";

    /** Composite-key namespace for schema records. */
    public static final String SCHEMA = "SCHEMA";

    /** Composite-key namespace for credential definition records. */
    public static final String CRED_DEF = "CREDDEF";

    /** Composite-key namespace for revocation registry definition records. */
    public static final String REV_REG_DEF = "REVREGDEF";

    /** Composite-key namespace for v1-profile credential definition records. */
    public static final String CRED_DEF_V1 = "CREDDEFV1";

    /** Composite-key namespace for v1-profile revocation registry definition records. */
    public static final String REV_REG_DEF_V1 = "REVREGDEFV1";

    /**
     * Composite-key namespace for revocation registry entry records, and for v1 revocation status
     * lists, which share it so that one guard read serves both.
     */
    public static final String REV_REG_ENTRY = "REVREGENTRY";

    /** Composite-key namespace for consumed DID-JWT token id (nonce) records. */
    public static final String JWT_NONCE = "JWTNONCE";

    /** Utility class constructor is private to prevent instantiation. */
    private LedgerNamespaces() {}
}
