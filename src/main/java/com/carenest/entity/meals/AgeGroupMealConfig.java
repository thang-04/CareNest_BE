package com.carenest.entity.meals;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * Giá suất và chuẩn dinh dưỡng của một nhóm tuổi từ ngày hiệu lực (NUT-17, NUT-19, NUT-24, NUT-25, NUT-26). Bản đã tới ngày hiệu lực chỉ đọc,
 * đổi thì tạo bản mới. Bữa trong ngày nằm ở {@code age_groups.meal_sessions}.
 */
@Getter
@Entity
@Table(name = "age_group_meal_configs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgeGroupMealConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "age_group_id", nullable = false)
    private Long ageGroupId;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "meal_price", nullable = false)
    private BigDecimal mealPrice;

    /** NUT-38: giá suất từng bữa; đã nhập thì mealPrice = tổng giá các bữa nhóm tuổi được phục vụ. */
    @Column(name = "morning_price")
    private BigDecimal morningPrice;

    @Column(name = "lunch_price")
    private BigDecimal lunchPrice;

    @Column(name = "afternoon_price")
    private BigDecimal afternoonPrice;

    /** NUT-19: phần giá suất dành cho dịch vụ; ngân sách thực phẩm = mealPrice − serviceFee. */
    @Column(name = "service_fee", nullable = false)
    private BigDecimal serviceFee = BigDecimal.ZERO;

    /** NUT-19: chi phí thực phẩm được lệch ngân sách tối đa bấy nhiêu % thì vẫn đạt tiền. */
    @Column(name = "budget_tolerance_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal budgetTolerancePct = BigDecimal.valueOf(5);

    @Column(name = "kcal_min")
    private BigDecimal kcalMin;

    @Column(name = "kcal_max")
    private BigDecimal kcalMax;

    @Column(name = "protein_pct_min")
    private BigDecimal proteinPctMin;

    @Column(name = "protein_pct_max")
    private BigDecimal proteinPctMax;

    @Column(name = "lipid_pct_min")
    private BigDecimal lipidPctMin;

    @Column(name = "lipid_pct_max")
    private BigDecimal lipidPctMax;

    @Column(name = "glucid_pct_min")
    private BigDecimal glucidPctMin;

    @Column(name = "glucid_pct_max")
    private BigDecimal glucidPctMax;

    @Column(name = "animal_protein_g_min")
    private BigDecimal animalProteinGMin;

    @Column(name = "animal_protein_g_max")
    private BigDecimal animalProteinGMax;

    @Column(name = "plant_protein_g_min")
    private BigDecimal plantProteinGMin;

    @Column(name = "plant_protein_g_max")
    private BigDecimal plantProteinGMax;

    @Column(name = "animal_lipid_g_min")
    private BigDecimal animalLipidGMin;

    @Column(name = "animal_lipid_g_max")
    private BigDecimal animalLipidGMax;

    @Column(name = "plant_lipid_g_min")
    private BigDecimal plantLipidGMin;

    @Column(name = "plant_lipid_g_max")
    private BigDecimal plantLipidGMax;

    @Column(name = "glucid_g_min")
    private BigDecimal glucidGMin;

    @Column(name = "glucid_g_max")
    private BigDecimal glucidGMax;

    @Column(name = "morning_kcal_pct_min")
    private BigDecimal morningKcalPctMin;

    @Column(name = "morning_kcal_pct_max")
    private BigDecimal morningKcalPctMax;

    @Column(name = "lunch_kcal_pct_min")
    private BigDecimal lunchKcalPctMin;

    @Column(name = "lunch_kcal_pct_max")
    private BigDecimal lunchKcalPctMax;

    @Column(name = "afternoon_kcal_pct_min")
    private BigDecimal afternoonKcalPctMin;

    @Column(name = "afternoon_kcal_pct_max")
    private BigDecimal afternoonKcalPctMax;

    @Column(name = "daily_kcal_min")
    private BigDecimal dailyKcalMin;

    @Column(name = "daily_kcal_max")
    private BigDecimal dailyKcalMax;

    // NUT-26: định mức vi chất mỗi trẻ mỗi ngày trên các bữa trường phục vụ; max null = chỉ cần đạt tối thiểu
    @Column(name = "calcium_min")
    private BigDecimal calciumMin;

    @Column(name = "calcium_max")
    private BigDecimal calciumMax;

    @Column(name = "phosphorus_min")
    private BigDecimal phosphorusMin;

    @Column(name = "phosphorus_max")
    private BigDecimal phosphorusMax;

    @Column(name = "iron_min")
    private BigDecimal ironMin;

    @Column(name = "iron_max")
    private BigDecimal ironMax;

    @Column(name = "vitamin_a_min")
    private BigDecimal vitaminAMin;

    @Column(name = "vitamin_a_max")
    private BigDecimal vitaminAMax;

    @Column(name = "vitamin_b1_min")
    private BigDecimal vitaminB1Min;

    @Column(name = "vitamin_b1_max")
    private BigDecimal vitaminB1Max;

    @Column(name = "vitamin_b2_min")
    private BigDecimal vitaminB2Min;

    @Column(name = "vitamin_b2_max")
    private BigDecimal vitaminB2Max;

    @Column(name = "vitamin_pp_min")
    private BigDecimal vitaminPpMin;

    @Column(name = "vitamin_pp_max")
    private BigDecimal vitaminPpMax;

    @Column(name = "vitamin_c_min")
    private BigDecimal vitaminCMin;

    @Column(name = "vitamin_c_max")
    private BigDecimal vitaminCMax;

    @Column(name = "zinc_min")
    private BigDecimal zincMin;

    @Column(name = "zinc_max")
    private BigDecimal zincMax;

    // NUT-28: cơ cấu áp dụng P:L:G (% năng lượng); null = chưa chọn
    @Column(name = "applied_protein_pct")
    private BigDecimal appliedProteinPct;

    @Column(name = "applied_lipid_pct")
    private BigDecimal appliedLipidPct;

    @Column(name = "applied_glucid_pct")
    private BigDecimal appliedGlucidPct;

    @Column(name = "norm_basis", nullable = false, length = 300)
    private String normBasis = "";

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static AgeGroupMealConfig create(Long ageGroupId, Long createdBy) {
        AgeGroupMealConfig config = new AgeGroupMealConfig();
        config.ageGroupId = ageGroupId;
        config.createdBy = createdBy;
        config.updatedBy = createdBy;
        return config;
    }

    public void changeSessionPrices(BigDecimal morning, BigDecimal lunch, BigDecimal afternoon) {
        this.morningPrice = morning;
        this.lunchPrice = lunch;
        this.afternoonPrice = afternoon;
    }

    public void changeBudgetTolerance(BigDecimal tolerancePct) {
        this.budgetTolerancePct = tolerancePct;
    }

    public void changeInfo(
            LocalDate effectiveFrom,
            BigDecimal mealPrice,
            BigDecimal serviceFee,
            Norms norms,
            String normBasis,
            Long updatedBy) {
        this.effectiveFrom = effectiveFrom;
        this.mealPrice = mealPrice;
        this.serviceFee = serviceFee;
        this.kcalMin = norms.kcalMin();
        this.kcalMax = norms.kcalMax();
        this.proteinPctMin = norms.proteinPctMin();
        this.proteinPctMax = norms.proteinPctMax();
        this.lipidPctMin = norms.lipidPctMin();
        this.lipidPctMax = norms.lipidPctMax();
        this.glucidPctMin = norms.glucidPctMin();
        this.glucidPctMax = norms.glucidPctMax();
        this.animalProteinGMin = norms.animalProteinGMin();
        this.animalProteinGMax = norms.animalProteinGMax();
        this.plantProteinGMin = norms.plantProteinGMin();
        this.plantProteinGMax = norms.plantProteinGMax();
        this.animalLipidGMin = norms.animalLipidGMin();
        this.animalLipidGMax = norms.animalLipidGMax();
        this.plantLipidGMin = norms.plantLipidGMin();
        this.plantLipidGMax = norms.plantLipidGMax();
        this.glucidGMin = norms.glucidGMin();
        this.glucidGMax = norms.glucidGMax();
        this.morningKcalPctMin = norms.morningKcalPctMin();
        this.morningKcalPctMax = norms.morningKcalPctMax();
        this.lunchKcalPctMin = norms.lunchKcalPctMin();
        this.lunchKcalPctMax = norms.lunchKcalPctMax();
        this.afternoonKcalPctMin = norms.afternoonKcalPctMin();
        this.afternoonKcalPctMax = norms.afternoonKcalPctMax();
        this.dailyKcalMin = norms.dailyKcalMin();
        this.dailyKcalMax = norms.dailyKcalMax();
        this.calciumMin = norms.calciumMin();
        this.calciumMax = norms.calciumMax();
        this.phosphorusMin = norms.phosphorusMin();
        this.phosphorusMax = norms.phosphorusMax();
        this.ironMin = norms.ironMin();
        this.ironMax = norms.ironMax();
        this.vitaminAMin = norms.vitaminAMin();
        this.vitaminAMax = norms.vitaminAMax();
        this.vitaminB1Min = norms.vitaminB1Min();
        this.vitaminB1Max = norms.vitaminB1Max();
        this.vitaminB2Min = norms.vitaminB2Min();
        this.vitaminB2Max = norms.vitaminB2Max();
        this.vitaminPpMin = norms.vitaminPpMin();
        this.vitaminPpMax = norms.vitaminPpMax();
        this.vitaminCMin = norms.vitaminCMin();
        this.vitaminCMax = norms.vitaminCMax();
        this.zincMin = norms.zincMin();
        this.zincMax = norms.zincMax();
        this.appliedProteinPct = norms.appliedProteinPct();
        this.appliedLipidPct = norms.appliedLipidPct();
        this.appliedGlucidPct = norms.appliedGlucidPct();
        this.normBasis = normBasis;
        this.updatedBy = updatedBy;
    }

    /**
     * Khoảng chuẩn dinh dưỡng; null = trường chưa chốt chuẩn cho chỉ số đó. P:L:G là % năng lượng (cơ cấu áp dụng),
     * đạm/béo ĐV-TV và bột đường là gam/trẻ/ngày (NUT-24), mỗi bữa là % nhu cầu năng lượng cả ngày {@code dailyKcalMax} = nhu cầu năng lượng cả ngày tối đa (NUT-25),
     * vi chất là tổng mỗi trẻ mỗi ngày (NUT-26).
     */
    public record Norms(
            BigDecimal kcalMin,
            BigDecimal kcalMax,
            BigDecimal proteinPctMin,
            BigDecimal proteinPctMax,
            BigDecimal lipidPctMin,
            BigDecimal lipidPctMax,
            BigDecimal glucidPctMin,
            BigDecimal glucidPctMax,
            BigDecimal animalProteinGMin,
            BigDecimal animalProteinGMax,
            BigDecimal plantProteinGMin,
            BigDecimal plantProteinGMax,
            BigDecimal animalLipidGMin,
            BigDecimal animalLipidGMax,
            BigDecimal plantLipidGMin,
            BigDecimal plantLipidGMax,
            BigDecimal glucidGMin,
            BigDecimal glucidGMax,
            BigDecimal morningKcalPctMin,
            BigDecimal morningKcalPctMax,
            BigDecimal lunchKcalPctMin,
            BigDecimal lunchKcalPctMax,
            BigDecimal afternoonKcalPctMin,
            BigDecimal afternoonKcalPctMax,
            BigDecimal dailyKcalMin,
            BigDecimal dailyKcalMax,
            BigDecimal calciumMin,
            BigDecimal calciumMax,
            BigDecimal phosphorusMin,
            BigDecimal phosphorusMax,
            BigDecimal ironMin,
            BigDecimal ironMax,
            BigDecimal vitaminAMin,
            BigDecimal vitaminAMax,
            BigDecimal vitaminB1Min,
            BigDecimal vitaminB1Max,
            BigDecimal vitaminB2Min,
            BigDecimal vitaminB2Max,
            BigDecimal vitaminPpMin,
            BigDecimal vitaminPpMax,
            BigDecimal vitaminCMin,
            BigDecimal vitaminCMax,
            BigDecimal zincMin,
            BigDecimal zincMax,
            BigDecimal appliedProteinPct,
            BigDecimal appliedLipidPct,
            BigDecimal appliedGlucidPct) {}
}
