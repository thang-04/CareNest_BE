package com.carenest.repository.child;

import static org.assertj.core.api.Assertions.assertThat;

import com.carenest.entity.account.UserAccount;
import com.carenest.entity.child.Child;
import com.carenest.entity.child.ChildHealthDeclaration;
import com.carenest.repository.account.UserAccountRepository;
import com.carenest.utils.enums.DeclarationState;
import com.carenest.utils.enums.Gender;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Khai báo, hồ sơ hành chính là cột của children (V282): một giao dịch khác đang giữ bản Child cũ (job nghỉ học, đổi
 * ảnh, báo ăn) chỉ ghi cột mình đổi, không ghi đè khai báo vừa lưu. Cần Docker.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ChildConcurrentUpdateIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    private ChildRepository childRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("CHD-06: lưu bản Child cũ ở giao dịch khác không ghi đè khai báo sức khỏe vừa sửa")
    void staleChildWriteKeepsNewerDeclaration() {
        Long userId = userAccountRepository
                .saveAndFlush(UserAccount.create("kc-cc-1", "concurrent.cc1", null, "Phó hiệu trưởng"))
                .getId();
        Long childId = transactionTemplate.execute(status -> {
            Child child = Child.enroll(
                    "HS28401",
                    "Trẻ",
                    LocalDate.of(2022, 1, 1),
                    Gender.FEMALE,
                    true,
                    null,
                    LocalDate.of(2026, 9, 1),
                    true);
            child.declareHealth(ChildHealthDeclaration.declare(
                    DeclarationState.NONE_REPORTED,
                    none(),
                    none(),
                    none(),
                    none(),
                    DeclarationState.NONE_REPORTED,
                    null,
                    userId,
                    Instant.parse("2026-09-01T01:00:00Z")));
            return childRepository.saveAndFlush(child).getId();
        });

        EntityManager stale = entityManagerFactory.createEntityManager();
        try {
            stale.getTransaction().begin();
            Child old = stale.find(Child.class, childId);

            transactionTemplate.executeWithoutResult(status -> childRepository
                    .findById(childId)
                    .orElseThrow()
                    .getDeclaration()
                    .update(
                            DeclarationState.REPORTED,
                            new ChildHealthDeclaration.Answer(DeclarationState.REPORTED, "Ăn chay"),
                            none(),
                            none(),
                            none(),
                            DeclarationState.NONE_REPORTED,
                            null,
                            userId,
                            Instant.parse("2026-10-01T01:00:00Z")));

            old.changeMealRegistration(false);
            stale.getTransaction().commit();
        } finally {
            stale.close();
        }

        assertThat(jdbc.queryForMap(
                        "SELECT allergies_state, diet_text, meal_registered FROM children WHERE id = ?", childId))
                .containsEntry("allergies_state", "REPORTED")
                .containsEntry("diet_text", "Ăn chay")
                .containsEntry("meal_registered", false);
    }

    private static ChildHealthDeclaration.Answer none() {
        return new ChildHealthDeclaration.Answer(DeclarationState.NONE_REPORTED, null);
    }
}
