package io.github.snktibor.vdr.ledger;

import io.github.snktibor.vdr.model.CredDefV1Record;
import org.hyperledger.fabric.shim.ChaincodeStub;

/** Ledger registry for v1-profile credential definitions, in a namespace of their own. */
public class CredDefV1Registry extends BaseRegistry<CredDefV1Record> {

    /**
     * Creates a transaction-scoped registry.
     *
     * @param stub Fabric chaincode stub used to access world state in this transaction
     */
    public CredDefV1Registry(final ChaincodeStub stub) {
        super(stub, LedgerNamespaces.CRED_DEF_V1, CredDefV1Record.class);
    }
}
