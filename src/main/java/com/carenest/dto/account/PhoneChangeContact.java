package com.carenest.dto.account;

/** Snapshot used to compare the family records again at approval. */
public record PhoneChangeContact(Long childId, Long guardianId, String oldPhone) {
    @Override
    public String toString() {
        return "PhoneChangeContact[guardianId=" + guardianId + "]";
    }
}
