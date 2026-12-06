package io.github.snktibor.vdr.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * A v1-profile revocation status list as stored: the AnonCreds v1 object ({@code issuerId}, {@code
 * revRegDefId}, {@code revocationList}, {@code currentAccumulator}, {@code timestamp}) plus the
 * audit {@code version} and times the v2 entry also carries.
 *
 * <p>It lives under the same key as a v2 revocation registry entry and uses the same names for
 * {@code revRegDefId} and {@code version}. That is what lets a guard name either kind: the guard
 * reads only the version, and both records answer to it.
 *
 * @param revRegDefId parent v1 revocation registry definition identifier
 * @param issuerId issuer DID of the parent definition
 * @param revocationList one 0 (valid) or 1 (revoked) per credential, as validated
 * @param currentAccumulator accumulator the issuer computed for this list, stored as given
 * @param timestamp transaction time in Unix seconds, the time this list is valid from
 * @param version 0 at creation, +1 per update
 * @param createdAt client-declared creation time (ISO-8601)
 * @param updatedAt client-declared time of the last write (ISO-8601)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RevStatusListRecord(
        String revRegDefId,
        String issuerId,
        JsonNode revocationList,
        String currentAccumulator,
        long timestamp,
        long version,
        String createdAt,
        String updatedAt) {}
