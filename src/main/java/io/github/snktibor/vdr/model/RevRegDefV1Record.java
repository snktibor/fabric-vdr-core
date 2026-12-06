package io.github.snktibor.vdr.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * A v1-profile revocation registry definition as stored: the AnonCreds v1 object ({@code issuerId},
 * {@code revocDefType}, {@code credDefId}, {@code tag}, {@code value}) plus the registry's own
 * {@code id}, {@code ownerId} and {@code createdAt}. Immutable once created.
 *
 * @param id definition identifier, under {@code <issuer DID>/anoncreds/v1/}
 * @param issuerId issuer DID the identifier is rooted at
 * @param revocDefType always {@code CL_ACCUM}
 * @param credDefId referenced v1 credential definition identifier
 * @param tag issuer-chosen tag
 * @param value {@code publicKeys}, {@code maxCredNum}, {@code tailsLocation}, {@code tailsHash}, as
 *     validated
 * @param ownerId signer DID recorded at creation
 * @param createdAt client-declared creation time (ISO-8601)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RevRegDefV1Record(
        String id,
        String issuerId,
        String revocDefType,
        String credDefId,
        String tag,
        JsonNode value,
        String ownerId,
        String createdAt) {}
