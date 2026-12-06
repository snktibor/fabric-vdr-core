package io.github.snktibor.vdr.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * A v1-profile credential definition as stored: the AnonCreds v1 object ({@code issuerId}, {@code
 * schemaId}, {@code type}, {@code tag}, {@code value}) plus the registry's own {@code id}, {@code
 * ownerId} and {@code createdAt}. A client that expects the v1 object reads the five fields it
 * knows and can ignore the rest.
 *
 * @param id credential definition identifier, under {@code <issuer DID>/anoncreds/v1/}
 * @param issuerId issuer DID the identifier is rooted at
 * @param schemaId referenced schema identifier
 * @param type always {@code CL}
 * @param tag issuer-chosen tag
 * @param value the CL public key ({@code primary}, optional {@code revocation}), as validated
 * @param ownerId signer DID recorded at creation
 * @param createdAt client-declared creation time (ISO-8601)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CredDefV1Record(
        String id,
        String issuerId,
        String schemaId,
        String type,
        String tag,
        JsonNode value,
        String ownerId,
        String createdAt) {}
