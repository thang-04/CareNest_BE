package com.carenest.entity.child;

import com.carenest.utils.enums.YesNo;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Hành chính của trẻ, 1–1 (CHD-05; dữ liệu nhạy cảm, phiếu khám đọc từ đây). Nguồn chi trả luôn BHYT. Lưu ở cột của
 * {@code children} (V283); {@link Child#getProfile()} null = trẻ chưa có hồ sơ hành chính.
 */
@Getter
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChildProfile {

    public static final String PAYMENT_SOURCE = "BHYT";

    @Column(name = "id_number", length = 20)
    private String idNumber;

    @Enumerated(EnumType.STRING)
    @Column(length = 3)
    private YesNo premature;

    @Column(name = "gestation_weeks")
    private Short gestationWeeks;

    @Column(length = 100)
    private String ethnicity;

    @Column(length = 100)
    private String beneficiary;

    @Column(name = "payment_source", length = 20)
    private String paymentSource;

    @Column(name = "blood_type", length = 100)
    private String bloodType;

    @Column(name = "address_province", length = 100)
    private String addressProvince;

    @Column(name = "address_ward", length = 100)
    private String addressWard;

    @Column(name = "address_street", length = 300)
    private String addressStreet;

    public static ChildProfile create(
            String idNumber,
            YesNo premature,
            Short gestationWeeks,
            String ethnicity,
            String beneficiary,
            String bloodType,
            String addressProvince,
            String addressWard,
            String addressStreet) {
        ChildProfile profile = new ChildProfile();
        profile.update(
                idNumber,
                premature,
                gestationWeeks,
                ethnicity,
                beneficiary,
                bloodType,
                addressProvince,
                addressWard,
                addressStreet);
        return profile;
    }

    /** Sửa hành chính ở Sửa hồ sơ (CHD-05); nguồn chi trả luôn BHYT. */
    public void update(
            String idNumber,
            YesNo premature,
            Short gestationWeeks,
            String ethnicity,
            String beneficiary,
            String bloodType,
            String addressProvince,
            String addressWard,
            String addressStreet) {
        this.idNumber = idNumber;
        this.premature = premature;
        this.gestationWeeks = gestationWeeks;
        this.ethnicity = ethnicity;
        this.beneficiary = beneficiary;
        this.paymentSource = PAYMENT_SOURCE;
        this.bloodType = bloodType;
        this.addressProvince = addressProvince;
        this.addressWard = addressWard;
        this.addressStreet = addressStreet;
    }
}
