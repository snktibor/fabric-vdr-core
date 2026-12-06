package io.github.snktibor.vdr.ledger;

import io.github.snktibor.vdr.model.RevRegDefV1Record;
import org.hyperledger.fabric.shim.ChaincodeStub;

/** Ledger registry for v1-profile revocation registry definitions, in a namespace of their own. */
public class RevRegDefV1Registry extends BaseRegistry<RevRegDefV1Record> {

    /**
     * Creates a transaction-scoped registry.
     *
     * @param stub Fabric chaincode stub used to access world state in this transaction
     */
    public RevRegDefV1Registry(final ChaincodeStub stub) {
        super(stub, LedgerNamespaces.REV_REG_DEF_V1, RevRegDefV1Record.class);
    }
}
