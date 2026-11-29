package com.carenest.dto.account;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

public final class MobileAuthResponses {
    private MobileAuthResponses() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name = "MobileAuthSession")
    public record Session(
            String accessToken,
            String refreshToken,
            Instant expiresAt,
            boolean passwordChangeRequired,
            String changeToken,
            MyAccountResponse account) {
        @Override
        public String toString() {
            return "Session[redacted]";
        }
    }
}
