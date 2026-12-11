package com.carenest.utils.enums;

/** Vai trò của người thao tác lúc ghi lịch sử kế hoạch giáo dục (edu_plan_events.actor_role, D28). */
public enum EduActorRole {
    PRINCIPAL("Hiệu trưởng", "Hiệu trưởng"),
    VICE_PRINCIPAL("Phó hiệu trưởng", "Phó hiệu trưởng"),
    TEAM_LEADER("Tổ trưởng", "Tổ trưởng nhóm tuổi"),
    AUTHOR("Người soạn", "Người soạn");

    private final String classLabel;
    private final String planLabel;

    EduActorRole(String classLabel, String planLabel) {
        this.classLabel = classLabel;
        this.planLabel = planLabel;
    }

    /** Nhãn trong lịch sử hồ sơ lớp. */
    public String classLabel() {
        return classLabel;
    }

    /** Nhãn trong lịch sử kế hoạch năm/tổ. */
    public String planLabel() {
        return planLabel;
    }

    /** Nhãn đã ghi (hồ sơ lớp hoặc năm/tổ) → vai trò; nhãn lạ/rỗng ⇒ null. */
    public static EduActorRole fromLabel(String label) {
        if (label == null || label.isBlank()) return null;
        for (EduActorRole r : values()) if (r.classLabel.equals(label) || r.planLabel.equals(label)) return r;
        return null;
    }
}
