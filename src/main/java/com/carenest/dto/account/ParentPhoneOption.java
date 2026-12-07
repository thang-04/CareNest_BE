package com.carenest.dto.account;

import java.util.List;

public record ParentPhoneOption(
        Long childId,
        String childName,
        Long guardianId,
        String guardianName,
        String phone,
        boolean loginNumber,
        List<AffectedChild> affectedChildren) {
    public record AffectedChild(Long id, String name, Long guardianId) {}

    @Override
    public String toString() {
        return "ParentPhoneOption[guardianId=" + guardianId + "]";
    }
}
