package com.carenest.dto.account;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class MobileAuthRequests {
    private MobileAuthRequests() {}

    @Schema(name = "MobileAuthLogin")
    public record Login(
            @NotBlank @Size(max = 255) String identifier,
            @NotBlank @Size(max = 128) String password) {
        @Override
        public String toString() {
            return "Login[redacted]";
        }
    }

    @Schema(name = "MobileAuthRefresh")
    public record Refresh(@NotBlank @Size(max = 4096) String refreshToken) {
        @Override
        public String toString() {
            return "Refresh[redacted]";
        }
    }

    @Schema(name = "MobileAuthSetup")
    public record Setup(
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String changeToken,
            @NotBlank @Size(min = 8, max = 128) String newPassword,
            @NotBlank @Size(min = 8, max = 128) String confirmPassword) {
        @Override
        public String toString() {
            return "Setup[redacted]";
        }
    }
}
