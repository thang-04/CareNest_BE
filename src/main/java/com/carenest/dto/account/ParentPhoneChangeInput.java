package com.carenest.dto.account;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;

public record ParentPhoneChangeInput(
        @NotNull Long childId,
        @NotNull Long guardianId,
        String newPhone,
        String reason,
        @NotNull Boolean expectedLoginNumber,
        @NotNull String expectedPhone,
        @NotEmpty List<@NotNull Long> expectedGuardianIds) {
    @Override
    public String toString() {
        return "ParentPhoneChangeInput[childId=" + childId + "]";
    }
}
