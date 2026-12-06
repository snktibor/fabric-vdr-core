package io.github.snktibor.vdr.ledger;

import io.github.snktibor.vdr.model.RevStatusListRecord;
import org.hyperledger.fabric.shim.ChaincodeStub;

/**
 * Ledger registry for v1 revocation status lists. It shares the revocation registry entry namespace
 * on purpose: a guard reads that namespace, so it can name a v1 list as well as a v2 entry. Keys
 * cannot collide, since a v1 definition identifier always carries {@code /anoncreds/v1/} and a v2
 * one {@code /anoncreds/v2/}.
 */
public class RevStatusListRegistry extends BaseRegistry<RevStatusListRecord> {

    /**
     * Creates a transaction-scoped registry.
     *
     * @param stub Fabric chaincode stub used to access world state in this transaction
     */
    public RevStatusListRegistry(final ChaincodeStub stub) {
        super(stub, LedgerNamespaces.REV_REG_ENTRY, RevStatusListRecord.class);
    }
}
