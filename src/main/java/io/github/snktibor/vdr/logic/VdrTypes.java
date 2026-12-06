package io.github.snktibor.vdr.logic;

import java.util.Set;

/**
 * Allowlisted {@code type} identifiers for credential definitions and revocation registry
 * definitions.
 *
 * <p>These identifiers are INVENTED BY THIS VDR. The AnonCreds v2 reference implementation
 * (hyperledger/anoncreds-v2-rs, crate {@code credx} 0.2.1) defines no wire-level scheme constant:
 * its statements are serde-tagged by Rust type name and its only scheme strings are Merlin
 * transcript domain-separation labels. Until the specification canonicalizes identifiers, this
 * registry namespaces its own as {@code <family>/<scheme-token>/<version>}, where the scheme token
 * is the reference implementation's module name — the only stable name it offers. A future
 * canonical identifier can be added to the allowlist alongside these and ours retired.
 *
 * <p>The two allowlists cover the v2 objects only. The v1 profile ({@code /anoncreds/v1/}
 * identifiers) has one fixed name per object, {@link #CRED_DEF_CL} and {@link #REV_REG_CL_ACCUM},
 * taken from the AnonCreds v1 specification.
 *
 * <p>The revocation scheme is named for what the reference actually implements: the VB20
 * pairing-based accumulator (Vitto–Biryukov, <a href="https://eprint.iacr.org/2020/777">eprint
 * 2020/777</a>, {@code credx::knox::accumulator::vb20}). ALLOSAUR (eprint 2022/1362) is an
 * unimplemented multi-party witness-update layer on top of it and is deliberately not claimed here.
 */
public final class VdrTypes {

    /** BBS short-group signature scheme ({@code credx::knox::bbs}). */
    public static final String CRED_DEF_BBS_V1 = "ANONCREDS_V2/BBS/1.0";

    /** Pointcheval–Sanders short-group signature scheme ({@code credx::knox::ps}). */
    public static final String CRED_DEF_PS_V1 = "ANONCREDS_V2/PS/1.0";

    /** VB20 pairing-based accumulator revocation ({@code credx::knox::accumulator::vb20}). */
    public static final String REV_REG_VB20_V1 = "ANONCREDS_V2/VB20/1.0";

    /**
     * AnonCreds v1 CL signature scheme. Unlike the v2 tokens above, the v1 specification names it
     * itself, as the only legal {@code type} of a v1 credential definition.
     */
    public static final String CRED_DEF_CL = "CL";

    /** AnonCreds v1 CL accumulator revocation, the only legal v1 {@code revocDefType}. */
    public static final String REV_REG_CL_ACCUM = "CL_ACCUM";

    /** Legal values for {@code CredentialDefinitionRecord.type}. */
    public static final Set<String> CRED_DEF_TYPES = Set.of(CRED_DEF_BBS_V1, CRED_DEF_PS_V1);

    /** Legal values for {@code RevRegDefRecord.type}. */
    public static final Set<String> REV_REG_DEF_TYPES = Set.of(REV_REG_VB20_V1);

    /** Utility class constructor is private to prevent instantiation. */
    private VdrTypes() {}
}
