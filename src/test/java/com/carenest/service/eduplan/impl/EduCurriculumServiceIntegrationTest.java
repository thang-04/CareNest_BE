package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carenest.dto.eduplan.CurriculumContentResponse;
import com.carenest.dto.eduplan.CurriculumGoalResponse;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.eduplan.EduCurriculumService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Danh mục Chương trình GDMN của Bộ (EDU-28) nạp bằng V33/V34, đọc qua service thật. Cần Docker. */
@SpringBootTest
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class EduCurriculumServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    private EduCurriculumService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    private Long ageGroup(String code) {
        return jdbc.queryForObject("SELECT id FROM age_groups WHERE code = ?", Long.class, code);
    }

    private Long curriculumNurseryGroup() {
        return jdbc.queryForObject("""
                INSERT INTO age_groups (code, name, short_name, sort_order, age_from_months, age_to_months)
                VALUES ('test-nt-24-36', 'Nhà trẻ nguồn chương trình', 'NT nguồn', 10, 24, 36)
                RETURNING id
                """, Long.class);
    }

    @Test
    void curriculumMatchesExactMonthsAfterSchoolGroupIsRenamedAndRecreated() {
        Long originalId = curriculumNurseryGroup();
        var originalGoals = service.getGoals(originalId);
        var originalContents = service.getContents(originalId);
        assertThat(originalGoals).isNotEmpty();
        jdbc.update("UPDATE age_groups SET age_from_months = 30, age_to_months = 42 WHERE id = ?", originalId);
        entityManager.clear();
        assertThat(service.getGoals(originalId)).isEmpty();
        assertThat(service.getContents(originalId)).isEmpty();

        Long newId = jdbc.queryForObject("""
                INSERT INTO age_groups (code, name, short_name, sort_order, age_from_months, age_to_months)
                VALUES ('new-24-36', 'Nhà trẻ mới', 'NT mới', 10, 24, 36)
                RETURNING id
                """, Long.class);
        assertThat(newId).isNotEqualTo(originalId);
        assertThat(service.getGoals(newId)).isEqualTo(originalGoals);
        assertThat(service.getContents(newId)).isEqualTo(originalContents);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM pg_constraint WHERE contype = 'f'
                    AND confrelid = 'age_groups'::regclass
                    AND conrelid::regclass::text LIKE 'edu_curriculum_%'
                """, Integer.class)).isZero();
    }

    @Test
    @DisplayName("EDU-28: nguồn là VBHN 01/VBHN-BGDĐT ngày 13/4/2021, có link và phạm vi")
    void sourceDocument() {
        assertThat(service.getSources()).singleElement().satisfies(s -> {
            assertThat(s.documentNo()).isEqualTo("01/VBHN-BGDĐT");
            assertThat(s.issuedDate()).isEqualTo(LocalDate.of(2021, 4, 13));
            assertThat(s.issuer()).isEqualTo("Bộ Giáo dục và Đào tạo");
            assertThat(s.officialUrl()).startsWith("https://");
            assertThat(s.retrievedFromUrl()).startsWith("https://");
            assertThat(s.scopeNote()).contains("Kết quả mong đợi", "Nội dung giáo dục theo độ tuổi");
        });
    }

    @Test
    @DisplayName("EDU-28: đủ mục tiêu và gợi ý nội dung cho 4 nhóm tuổi")
    void countsPerAgeGroup() {
        Long nursery = curriculumNurseryGroup();
        assertThat(service.getGoals(nursery)).hasSize(41);
        assertThat(service.getGoals(ageGroup("ag-3"))).hasSize(84);
        assertThat(service.getGoals(ageGroup("ag-4"))).hasSize(99);
        assertThat(service.getGoals(ageGroup("ag-5"))).hasSize(107);
        assertThat(service.getContents(nursery)).hasSize(82);
        // EDU-98 ghép chính xác khoảng tháng: nhóm chuẩn 25–36 không tự ghép nguồn 24–36.
        assertThat(service.getGoals(ageGroup("ag-2"))).isEmpty();
        assertThat(service.getContents(ageGroup("ag-2"))).isEmpty();
        assertThat(service.getContents(ageGroup("ag-3"))).hasSize(119);
        assertThat(service.getContents(ageGroup("ag-4"))).hasSize(143);
        assertThat(service.getContents(ageGroup("ag-5"))).hasSize(150);
    }

    @Test
    void curriculumUsesTheSelectedYearsAgeRangeForTheSameGroup() {
        Long nursery = ageGroup("ag-2");
        Long legacyYear = insertNurserySchoolYear(nursery, 2023, 24);
        Long standardYear = insertNurserySchoolYear(nursery, 2024, 25);
        CurrentUser reader = new CurrentUser(1L, "teacher", "teacher", "Teacher", null, Set.of(CareNestRole.TEACHER));

        assertThat(service.getGoals(nursery, legacyYear, reader)).hasSize(41);
        assertThat(service.getContents(nursery, legacyYear, reader)).hasSize(82);
        assertThat(service.getGoals(nursery, standardYear, reader)).isEmpty();
        assertThat(service.getContents(nursery, standardYear, reader)).isEmpty();
        assertThatThrownBy(() -> service.getGoals(ageGroup("ag-3"), legacyYear, reader))
                .isInstanceOfSatisfying(
                        GlobalException.class,
                        ex -> assertThat(ex.getApiCode()).isEqualTo(ApiCode.AGE_GROUP_NOT_FOUND));
    }

    private Long insertNurserySchoolYear(Long ageGroupId, int startYear, int ageFromMonths) {
        Long schoolYearId = jdbc.queryForObject(
                """
                INSERT INTO school_years (name, start_date, end_date, status)
                VALUES (?, ?, ?, 'CLOSED') RETURNING id
                """,
                Long.class,
                startYear + "-" + (startYear + 1),
                LocalDate.of(startYear, 9, 1),
                LocalDate.of(startYear + 1, 5, 31));
        jdbc.update("""
                INSERT INTO school_year_age_group_members (school_year_id, age_group_id, name, short_name,
                    age_from_months, age_to_months, meal_sessions, max_class_size, nutrition_note)
                SELECT ?, id, name, short_name, ?, age_to_months, meal_sessions, max_class_size, nutrition_note
                FROM age_groups WHERE id = ?
                """, schoolYearId, ageFromMonths, ageGroupId);
        return schoolYearId;
    }

    @Test
    @DisplayName("EDU-28: câu nguyên văn theo cách Thái Dương (câu đánh số = MT, gạch đầu dòng = nội dung)")
    void verbatimThaiDuongMapping() {
        List<CurriculumGoalResponse> goals = service.getGoals(ageGroup("ag-3"));
        assertThat(goals.getFirst()).satisfies(g -> {
            assertThat(g.domainName()).isEqualTo("Phát triển thể chất");
            assertThat(g.subDomain()).isEqualTo("Phát triển vận động");
            assertThat(g.groupText()).isEqualTo("Thực hiện được các động tác phát triển các nhóm cơ và hô hấp");
            assertThat(g.goalText()).isEqualTo("Thực hiện đủ các động tác trong bài tập thể dục theo hướng dẫn.");
            assertThat(g.contents()).isEmpty();
        });
        assertThat(goals)
                .filteredOn(g -> "2.1".equals(g.goalNo()) && g.sectionRef().endsWith("› I › a) › 2 › 2.1"))
                .singleElement()
                .satisfies(g -> {
                    assertThat(g.goalText()).isEqualTo("Giữ được thăng bằng cơ thể khi thực hiện vận động:");
                    assertThat(g.contents())
                            .containsExactly("Đi hết đoạn đường hẹp (3m x 0,2m).", "Đi kiễng gót liên tục 3m.");
                });
    }

    @Test
    @DisplayName("EDU-28: nhà trẻ tách mục IV: hát, vẽ, nặn vào Phát triển thẩm mỹ")
    void nurseryAestheticsSplit() {
        List<CurriculumGoalResponse> goals = service.getGoals(curriculumNurseryGroup());
        assertThat(goals)
                .filteredOn(g -> g.sectionRef().startsWith("Phần hai › D › IV › 4"))
                .isNotEmpty()
                .allMatch(g -> g.domainName().equals("Phát triển thẩm mỹ"));
        assertThat(goals)
                .filteredOn(g -> g.sectionRef().startsWith("Phần hai › D › IV › 1"))
                .isNotEmpty()
                .allMatch(g -> g.domainName().equals("Phát triển tình cảm và kỹ năng xã hội"));
    }

    @Test
    @DisplayName("EDU-28: gợi ý nội dung mục C có nhãn nhóm và tham chiếu mục")
    void contentSuggestions() {
        List<CurriculumContentResponse> contents = service.getContents(ageGroup("ag-3"));
        assertThat(contents)
                .filteredOn(c -> "Đi kiễng gót.".equals(c.text()))
                .singleElement()
                .satisfies(c -> {
                    assertThat(c.label()).isEqualTo("Đi và chạy");
                    assertThat(c.sectionRef()).isEqualTo("Phần ba › C › I › a) › 2");
                    assertThat(c.domainName()).isEqualTo("Phát triển thể chất");
                });
    }

    @Test
    @DisplayName(
            "EDU-28: danh mục 3 tầng — mục tiêu cùng nhóm dùng chung id nhóm; nội dung mục C trỏ cùng lĩnh vực con")
    void threeTiersShareIds() {
        List<CurriculumGoalResponse> goals = service.getGoals(ageGroup("ag-3"));
        assertThat(goals).allMatch(g -> g.expectedResultId() != null);
        assertThat(goals)
                .filteredOn(g -> g.sectionRef().contains("› I › a) › 2 › "))
                .hasSizeGreaterThan(1)
                .extracting(CurriculumGoalResponse::expectedResultId)
                .containsOnly(goals.stream()
                        .filter(g -> g.sectionRef().endsWith("› I › a) › 2 › 2.1"))
                        .findFirst()
                        .orElseThrow()
                        .expectedResultId());
        Long movement = goals.getFirst().subDomainId();
        assertThat(movement).isNotNull();
        assertThat(goals)
                .filteredOn(g -> "Phát triển vận động".equals(g.subDomain()))
                .extracting(CurriculumGoalResponse::subDomainId)
                .containsOnly(movement);
        assertThat(service.getContents(ageGroup("ag-3")))
                .filteredOn(c -> "Phát triển vận động".equals(c.subDomain()))
                .isNotEmpty()
                .extracting(CurriculumContentResponse::subDomainId)
                .containsOnly(movement);
    }

    @Test
    @DisplayName("EDU-28: nhóm tuổi không tồn tại ⇒ 2202")
    void unknownAgeGroup() {
        assertThatThrownBy(() -> service.getGoals(999_999L))
                .isInstanceOf(GlobalException.class)
                .satisfies(
                        ex -> assertThat(((GlobalException) ex).getApiCode()).isEqualTo(ApiCode.AGE_GROUP_NOT_FOUND));
    }
}
