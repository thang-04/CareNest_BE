package com.carenest.entity.child;

import com.carenest.utils.enums.DeclarationState;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Khai báo sức khỏe, 1–1 với trẻ (CHD-06, HLT-06). Mục "Có" phải có nội dung, mục khác thì không (CHECK V280); danh
 * sách dị ứng ở {@link ChildAllergy}. Lưu ở cột của {@code children} (V280); {@link Child#getDeclaration()} null = trẻ
 * chưa khai báo.
 */
@Getter
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChildHealthDeclaration {

    @Enumerated(EnumType.STRING)
    @Column(name = "allergies_state", length = 20)
    private DeclarationState allergiesState;

    @Enumerated(EnumType.STRING)
    @Column(name = "diet_state", length = 20)
    private DeclarationState dietState;

    @Column(name = "diet_text", length = 500)
    private String dietText;

    @Enumerated(EnumType.STRING)
    @Column(name = "other_notes_state", length = 20)
    private DeclarationState otherNotesState;

    @Column(name = "other_notes_text", length = 500)
    private String otherNotesText;

    @Enumerated(EnumType.STRING)
    @Column(name = "self_history_state", length = 20)
    private DeclarationState selfHistoryState;

    @Column(name = "self_history_text", length = 300)
    private String selfHistoryText;

    @Enumerated(EnumType.STRING)
    @Column(name = "family_history_state", length = 20)
    private DeclarationState familyHistoryState;

    @Column(name = "family_history_text", length = 300)
    private String familyHistoryText;

    @Enumerated(EnumType.STRING)
    @Column(name = "tb_contact_state", length = 20)
    private DeclarationState tbContactState;

    @Column(name = "tb_contact_date")
    private LocalDate tbContactDate;

    @Column(name = "health_declared_by")
    private Long declaredBy;

    @Column(name = "health_declared_at")
    private Instant declaredAt;

    /** Nội dung từng mục; text = null khi không phải "Có" (service đã chuẩn hóa). */
    public record Answer(DeclarationState state, String text) {}

    public static ChildHealthDeclaration declare(
            DeclarationState allergiesState,
            Answer diet,
            Answer otherNotes,
            Answer selfHistory,
            Answer familyHistory,
            DeclarationState tbContactState,
            LocalDate tbContactDate,
            Long declaredBy,
            Instant declaredAt) {
        ChildHealthDeclaration declaration = new ChildHealthDeclaration();
        declaration.allergiesState = allergiesState;
        declaration.dietState = diet.state();
        declaration.dietText = diet.text();
        declaration.otherNotesState = otherNotes.state();
        declaration.otherNotesText = otherNotes.text();
        declaration.selfHistoryState = selfHistory.state();
        declaration.selfHistoryText = selfHistory.text();
        declaration.familyHistoryState = familyHistory.state();
        declaration.familyHistoryText = familyHistory.text();
        declaration.tbContactState = tbContactState;
        declaration.tbContactDate = tbContactDate;
        declaration.declaredBy = declaredBy;
        declaration.declaredAt = declaredAt;
        return declaration;
    }

    /** Sửa khai báo (CHD-06, mục 4.5): mọi mục; người khai, lúc khai = lần sửa này. */
    public void update(
            DeclarationState allergiesState,
            Answer diet,
            Answer otherNotes,
            Answer selfHistory,
            Answer familyHistory,
            DeclarationState tbContactState,
            LocalDate tbContactDate,
            Long declaredBy,
            Instant declaredAt) {
        this.allergiesState = allergiesState;
        this.dietState = diet.state();
        this.dietText = diet.text();
        this.otherNotesState = otherNotes.state();
        this.otherNotesText = otherNotes.text();
        updateMedicalHistory(selfHistory, familyHistory, tbContactState, tbContactDate);
        this.declaredBy = declaredBy;
        this.declaredAt = declaredAt;
    }

    /** Cập nhật tiền sử (từ phiếu khám; HLT-06); các mục khác, người khai, lúc khai giữ nguyên. */
    public void updateMedicalHistory(
            Answer selfHistory, Answer familyHistory, DeclarationState tbContactState, LocalDate tbContactDate) {
        this.selfHistoryState = selfHistory.state();
        this.selfHistoryText = selfHistory.text();
        this.familyHistoryState = familyHistory.state();
        this.familyHistoryText = familyHistory.text();
        this.tbContactState = tbContactState;
        this.tbContactDate = tbContactDate;
    }
}
