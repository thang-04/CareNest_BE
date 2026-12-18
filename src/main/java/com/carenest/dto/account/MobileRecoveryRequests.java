package com.carenest.dto.account;

import jakarta.validation.constraints.*;

public final class MobileRecoveryRequests {
    private MobileRecoveryRequests() {}

    public record MobileForgot(@NotBlank @Size(max = 255) String identifier) {
        @Override
        public String toString() {
            return "MobileRecovery[redacted]";
        }
    }

    public record MobileResend(
            @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{43}") String requestId) {
        @Override
        public String toString() {
            return "MobileRecovery[redacted]";
        }
    }

    public record MobileVerify(
            @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{43}") String requestId,
            @NotNull @Pattern(regexp = "[0-9]{6}") String otp) {
        @Override
        public String toString() {
            return "MobileRecovery[redacted]";
        }
    }
}
