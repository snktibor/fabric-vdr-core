package io.github.snktibor.vdr.context;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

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
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link SsiServices} dependency graph construction.
 *
 * <p>Ensures all domain services are created when transaction-scoped registries are provided.
 */
class SsiServicesTest {

    /** Verifies constructor wiring exposes all expected service instances. */
    @Test
    void constructorWiresServices() {
        final DidRegistry didRegistry = mock(DidRegistry.class);
        final SchemaRegistry schemaRegistry = mock(SchemaRegistry.class);
        final CredentialDefinitionRegistry credDefRegistry =
                mock(CredentialDefinitionRegistry.class);
        final RevRegDefRegistry revRegDefRegistry = mock(RevRegDefRegistry.class);
        final RevRegEntryRegistry revRegEntryRegistry = mock(RevRegEntryRegistry.class);
        final JwtNonceRegistry jwtNonceRegistry = mock(JwtNonceRegistry.class);
        final ChaincodeEventEmitter eventEmitter = mock(ChaincodeEventEmitter.class);

        final SsiServices services =
                new SsiServices(
                        didRegistry,
                        schemaRegistry,
                        credDefRegistry,
                        revRegDefRegistry,
                        revRegEntryRegistry,
                        jwtNonceRegistry,
                        mock(CredDefV1Registry.class),
                        mock(RevRegDefV1Registry.class),
                        mock(RevStatusListRegistry.class),
                        eventEmitter,
                        Instant.parse("2026-07-12T10:15:30Z"));

        assertNotNull(services.getJwtValidator());
        assertNotNull(services.getDidService());
        assertNotNull(services.getSchemaService());
        assertNotNull(services.getCredentialDefinitionService());
        assertNotNull(services.getRevRegDefService());
        assertNotNull(services.getRevRegEntryService());
        assertNotNull(services.getAnonCredsV1Service());
    }
}
