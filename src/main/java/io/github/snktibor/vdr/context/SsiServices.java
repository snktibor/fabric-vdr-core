package io.github.snktibor.vdr.context;

import io.github.snktibor.vdr.ledger.ChaincodeEventEmitter;
import io.github.snktibor.vdr.ledger.CredDefV1Registry;
import io.github.snktibor.vdr.ledger.CredentialDefinitionRegistry;
import io.github.snktibor.vdr.ledger.DidRegistry;
import io.github.snktibor.vdr.ledger.JwtNonceRegistry;
import io.github.snktibor.vdr.ledger.RevRegDefRegistry;
import io.github.snktibor.vdr.ledger.RevRegDefV1Registry;
import io.github.snktibor.vdr.ledger.RevRegEntryRegistry;
import io.github.snktibor.vdr.ledger.RevStatusListRegistry;
import io.github.snktibor.vdr.ledger.SchemaRegistry;
import io.github.snktibor.vdr.logic.AnonCredsV1Service;
import io.github.snktibor.vdr.logic.AuthorizationService;
import io.github.snktibor.vdr.logic.CredentialDefinitionService;
import io.github.snktibor.vdr.logic.DidService;
import io.github.snktibor.vdr.logic.JwtValidator;
import io.github.snktibor.vdr.logic.RevRegDefService;
import io.github.snktibor.vdr.logic.RevRegEntryService;
import io.github.snktibor.vdr.logic.SchemaService;
import io.github.snktibor.vdr.logic.ValidationService;
import java.time.Instant;

/**
 * Per-transaction dependency container that wires SSI business services.
 *
 * <p>Within the 4-tier architecture this class belongs to the context/DI layer. It creates a fresh
 * service graph for each chaincode invocation, ensuring transaction isolation and thread-safe usage
 * of service dependencies.
 */
public class SsiServices {

    private final AuthorizationService authorizationService;
    private final ValidationService validationService;
    private final JwtValidator jwtValidator;
    private final DidService didService;
    private final SchemaService schemaService;
    private final CredentialDefinitionService credentialDefinitionService;
    private final RevRegDefService revRegDefService;
    private final RevRegEntryService revRegEntryService;
    private final AnonCredsV1Service anonCredsV1Service;

    /**
     * Builds the service graph for one transaction using transaction-scoped registries.
     *
     * <p>Cross-cutting concerns (authorization and validation) are instantiated once and shared by
     * domain services so ownership and fail-fast checks remain consistent across DID, schema,
     * credential definition, and revocation registry flows. The AnonCreds object services take the
     * DID service rather than the DID registry: resolving an issuer DID and requiring it to be
     * active is a DID domain rule, not a data-access concern.
     *
     * @param didRegistry DID data access component for ledger reads/writes
     * @param schemaRegistry schema data access component for ledger reads/writes
     * @param credDefRegistry credential definition data access component
     * @param revRegDefRegistry revocation registry definition data access component
     * @param revRegEntryRegistry revocation registry entry data access component
     * @param jwtNonceRegistry consumed JWT token id data access component
     * @param credDefV1Registry v1-profile credential definition data access component
     * @param revRegDefV1Registry v1-profile revocation registry definition data access component
     * @param statusListRegistry v1 revocation status list data access component
     * @param eventEmitter chaincode event emitter shared by all mutating services
     * @param txTimestamp client-declared transaction time shared by all mutating services
     */
    public SsiServices(
            final DidRegistry didRegistry,
            final SchemaRegistry schemaRegistry,
            final CredentialDefinitionRegistry credDefRegistry,
            final RevRegDefRegistry revRegDefRegistry,
            final RevRegEntryRegistry revRegEntryRegistry,
            final JwtNonceRegistry jwtNonceRegistry,
            final CredDefV1Registry credDefV1Registry,
            final RevRegDefV1Registry revRegDefV1Registry,
            final RevStatusListRegistry statusListRegistry,
            final ChaincodeEventEmitter eventEmitter,
            final Instant txTimestamp) {
        // Cross-cutting services first, then domain services that depend on them.
        this.authorizationService = new AuthorizationService();
        this.validationService = new ValidationService();
        this.jwtValidator = new JwtValidator(didRegistry, jwtNonceRegistry);
        this.didService =
                new DidService(
                        didRegistry,
                        authorizationService,
                        validationService,
                        eventEmitter,
                        txTimestamp);
        this.schemaService =
                new SchemaService(
                        schemaRegistry,
                        didService,
                        authorizationService,
                        validationService,
                        eventEmitter,
                        txTimestamp);
        this.credentialDefinitionService =
                new CredentialDefinitionService(
                        credDefRegistry,
                        schemaRegistry,
                        didService,
                        authorizationService,
                        validationService,
                        eventEmitter,
                        txTimestamp);
        this.revRegDefService =
                new RevRegDefService(
                        revRegDefRegistry,
                        credDefRegistry,
                        didService,
                        authorizationService,
                        validationService,
                        eventEmitter,
                        txTimestamp);
        this.revRegEntryService =
                new RevRegEntryService(
                        revRegEntryRegistry,
                        revRegDefRegistry,
                        authorizationService,
                        validationService,
                        eventEmitter,
                        txTimestamp);
        this.anonCredsV1Service =
                new AnonCredsV1Service(
                        credDefV1Registry,
                        revRegDefV1Registry,
                        statusListRegistry,
                        schemaRegistry,
                        didService,
                        authorizationService,
                        validationService,
                        revRegEntryService,
                        eventEmitter,
                        txTimestamp);
    }

    /**
     * Exposes DID business operations to the contract layer.
     *
     * @return transaction-scoped {@link DidService} with injected dependencies
     */
    public DidService getDidService() {
        return didService;
    }

    /**
     * Exposes the shared transaction JWT validator.
     *
     * @return transaction-scoped {@link JwtValidator}
     */
    public JwtValidator getJwtValidator() {
        return jwtValidator;
    }

    /**
     * Exposes schema business operations to the contract layer.
     *
     * @return transaction-scoped {@link SchemaService} with injected dependencies
     */
    public SchemaService getSchemaService() {
        return schemaService;
    }

    /**
     * Exposes credential definition business operations to the contract layer.
     *
     * @return transaction-scoped {@link CredentialDefinitionService}
     */
    public CredentialDefinitionService getCredentialDefinitionService() {
        return credentialDefinitionService;
    }

    /**
     * Exposes revocation registry definition business operations to the contract layer.
     *
     * @return transaction-scoped {@link RevRegDefService}
     */
    public RevRegDefService getRevRegDefService() {
        return revRegDefService;
    }

    /**
     * Exposes revocation registry entry business operations to the contract layer.
     *
     * @return transaction-scoped {@link RevRegEntryService}
     */
    public RevRegEntryService getRevRegEntryService() {
        return revRegEntryService;
    }

    /**
     * Returns the v1-profile service.
     *
     * @return the service for CL credential definitions, CL_ACCUM registries and status lists
     */
    public AnonCredsV1Service getAnonCredsV1Service() {
        return anonCredsV1Service;
    }
}
