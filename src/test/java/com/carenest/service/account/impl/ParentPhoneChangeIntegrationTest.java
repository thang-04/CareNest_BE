package com.carenest.service.account.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.carenest.dto.account.GuardianPhoneChangeResponse;
import com.carenest.dto.account.ParentPhoneChangeInput;
import com.carenest.dto.account.ParentPhoneOption;
import com.carenest.exception.GlobalException;
import com.carenest.integration.keycloak.IdentityProviderClient;
import com.carenest.integration.sms.SmsGateway;
import com.carenest.security.CurrentUser;
import com.carenest.security.TestPermissions;
import com.carenest.service.account.GuardianPhoneChangeService;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.PhoneChangeStatus;
import com.carenest.utils.enums.SmsStatus;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class ParentPhoneChangeIntegrationTest {
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("pgvector/pgvector:pg17");

    @Autowired
    GuardianPhoneChangeService service;

    @Autowired
    com.carenest.service.child.ChildPhotoService profiles;

    @Autowired
    com.carenest.service.child.ChildIntakeService intake;

    @Autowired
    JdbcTemplate db;

    @Autowired
    EntityManager em;

    @MockitoBean
    IdentityProviderClient identity;

    @MockitoBean
    SmsGateway sms;

    CurrentUser parent, principal, vice;
    long an, binh, motherA, motherB, fatherA, fatherB, unrelatedFather;
    static final String OLD = "0900000011", LOGIN = "0900000022", NEW = "0900000033";

    @BeforeEach
    void family() {
        long a = id("INSERT INTO campuses(code,name) VALUES ('PHONE-A','A') RETURNING id");
        long b = id("INSERT INTO campuses(code,name) VALUES ('PHONE-B','B') RETURNING id");
        parent = user(LOGIN, CareNestRole.PARENT);
        principal = user("phone.principal", CareNestRole.PRINCIPAL);
        vice = user("phone.vice", CareNestRole.VICE_PRINCIPAL);
        db.update(
                "INSERT INTO staff_assignments(user_id,staff_role,valid_from) VALUES (?,'PRINCIPAL','2020-01-01')",
                principal.userId());
        db.update(
                "INSERT INTO staff_assignments(user_id,staff_role,campus_id,valid_from) VALUES (?,'VICE_PRINCIPAL',?,'2020-01-01')",
                vice.userId(),
                a);
        an = child("An", a);
        binh = child("Binh", b);
        motherA = guardian(an, true);
        motherB = guardian(binh, true);
        fatherA = guardian(an, false);
        fatherB = guardian(binh, false);
        unrelatedFather = guardian(child("Khac", a), false);
    }

    private long id(String sql, Object... args) {
        return db.queryForObject(sql, Long.class, args);
    }

    private CurrentUser user(String username, CareNestRole role) {
        long uid = id(
                "INSERT INTO user_accounts(keycloak_user_id,username,full_name,primary_role) VALUES (?,?,?,?) RETURNING id",
                "test-" + username,
                username,
                "Người thử",
                role.name());
        return TestPermissions.userWithDefaults(uid, role);
    }

    private long child(String name, long campus) {
        return id(
                "INSERT INTO children(code,full_name,date_of_birth,gender,status,intake_campus_id,enrolled_on) VALUES (?,?,'2022-01-01','MALE','PENDING_PLACEMENT',?,current_date) RETURNING id",
                "PC" + name,
                name,
                campus);
    }

    private long guardian(long child, boolean login) {
        return id(
                "INSERT INTO child_guardians(child_id,position,full_name,relationship,phone,citizen_id,user_id,account_recipient,linked_at) VALUES (?,?,?,?,?,?,?,?,?) RETURNING id",
                child,
                login ? 0 : 1,
                login ? "Mẹ" : "Bố",
                login ? "MOTHER" : "FATHER",
                login ? LOGIN : OLD,
                login ? "001000000001" : "001000000002",
                login ? parent.userId() : null,
                login,
                login ? java.sql.Timestamp.from(java.time.Instant.now()) : null);
    }

    private String phone(long guardian) {
        return db.queryForObject("SELECT phone FROM child_guardians WHERE id=?", String.class, guardian);
    }

    private GuardianPhoneChangeResponse submit(long guardian, long sibling) {
        var response = service.requestFromParent(
                parent,
                new ParentPhoneChangeInput(
                        an,
                        guardian,
                        NEW,
                        "Đổi số liên hệ",
                        guardian == motherA,
                        guardian == motherA ? LOGIN : OLD,
                        List.of(guardian, sibling)));
        em.flush();
        em.clear();
        return response;
    }

    @Test
    void contactApprovalUpdatesBothChildrenAndNoOtherRecord() {
        var options = service.parentOptions(parent);
        assertThat(options).hasSize(4);
        var father = options.stream()
                .filter(o -> o.guardianId().equals(fatherA))
                .findFirst()
                .orElseThrow();
        assertThat(father.loginNumber()).isFalse();
        assertThat(father.affectedChildren())
                .extracting(ParentPhoneOption.AffectedChild::id)
                .containsExactly(an, binh);
        var request = submit(fatherA, fatherB);
        assertThat(request.requestedBy()).isEqualTo(parent.userId());
        assertThat(request.status()).isEqualTo(PhoneChangeStatus.PENDING);
        assertThat(phone(fatherA)).isEqualTo(OLD);
        assertThat(service.list(vice, PhoneChangeStatus.PENDING)).isEmpty();
        assertThat(service.list(principal, PhoneChangeStatus.PENDING))
                .extracting(GuardianPhoneChangeResponse::id)
                .contains(request.id());
        var decision = service.approve(principal, request.id());
        em.flush();
        assertThat(decision.smsStatus()).isNull();
        assertThat(phone(fatherA)).isEqualTo(NEW);
        assertThat(phone(fatherB)).isEqualTo(NEW);
        assertThat(phone(unrelatedFather)).isEqualTo(OLD);
        em.clear();
        for (long child : List.of(an, binh)) {
            assertThat(profiles.getProfile(parent, child).guardians())
                    .extracting(g -> g.phone())
                    .contains(NEW)
                    .doesNotContain(OLD);
            assertThat(intake.findGuardianContacts(child))
                    .extracting(g -> g.phone())
                    .contains(NEW)
                    .doesNotContain(OLD);
        }
        assertThat(phone(motherA)).isEqualTo(LOGIN);
        verifyNoInteractions(identity, sms);
    }

    @Test
    void accountApprovalUpdatesBothRowsAndSendsOnePasswordToNewNumber() {
        var request = submit(motherA, motherB);
        var result = service.approve(principal, request.id());
        em.flush();
        assertThat(result.smsStatus()).isEqualTo(SmsStatus.SENT);
        assertThat(phone(motherA)).isEqualTo(NEW);
        assertThat(phone(motherB)).isEqualTo(NEW);
        assertThat(phone(fatherA)).isEqualTo(OLD);
        assertThat(db.queryForObject("SELECT username FROM user_accounts WHERE id=?", String.class, parent.userId()))
                .isEqualTo(NEW);
        verify(identity).updateUsername("test-" + LOGIN, NEW);
        verify(identity).resetTemporaryPassword(eq("test-" + LOGIN), anyString());
        verify(sms).send(eq(NEW), anyString());
        verifyNoMoreInteractions(sms);
    }

    @Test
    void rejectedRequestPreservesBothContacts() {
        var request = submit(fatherA, fatherB);
        assertThat(service.reject(principal, request.id(), null).status()).isEqualTo(PhoneChangeStatus.REJECTED);
        assertThat(phone(fatherA)).isEqualTo(OLD);
        assertThat(phone(fatherB)).isEqualTo(OLD);
        verifyNoInteractions(sms);
    }

    @Test
    void restrictedViceCannotDecideCrossCampusRequest() {
        var request = submit(fatherA, fatherB);
        assertThatThrownBy(() -> service.approve(vice, request.id())).isInstanceOf(GlobalException.class);
        assertThat(phone(fatherA)).isEqualTo(OLD);
        verifyNoInteractions(sms);
    }

    @Test
    void staleSiblingBlocksAllUpdates() {
        var request = submit(fatherA, fatherB);
        db.update("UPDATE child_guardians SET phone='0900000044' WHERE id=?", fatherB);
        assertThatThrownBy(() -> service.approve(principal, request.id())).isInstanceOf(GlobalException.class);
        assertThat(phone(fatherA)).isEqualTo(OLD);
        verifyNoInteractions(sms);
    }

    @Test
    void cannotRequestForAnUnrelatedChild() {
        assertThatThrownBy(() -> submit(unrelatedFather, fatherB)).isInstanceOf(GlobalException.class);
    }

    @Test
    void missingIdentityLimitsContactChangeToSelectedRow() {
        db.execute("SET CONSTRAINTS ALL IMMEDIATE");
        // Seed an old row that predates the mandatory ID rule.
        db.execute("ALTER TABLE child_guardians DISABLE TRIGGER ck_child_guardians_citizen_id_required");
        db.update("UPDATE child_guardians SET citizen_id=NULL WHERE id=?", fatherA);
        db.execute("ALTER TABLE child_guardians ENABLE TRIGGER ck_child_guardians_citizen_id_required");
        var option = service.parentOptions(parent).stream()
                .filter(o -> o.guardianId().equals(fatherA))
                .findFirst()
                .orElseThrow();
        assertThat(option.affectedChildren())
                .extracting(ParentPhoneOption.AffectedChild::id)
                .containsExactly(an);
        var req = service.requestFromParent(
                parent, new ParentPhoneChangeInput(an, fatherA, NEW, "Đổi liên hệ", false, OLD, List.of(fatherA)));
        service.approve(principal, req.id());
        em.flush();
        assertThat(phone(fatherA)).isEqualTo(NEW);
        assertThat(phone(fatherB)).isEqualTo(OLD);
    }

    @Test
    void cannotSilentlyExpandPreview() {
        assertThatThrownBy(() -> service.requestFromParent(
                        parent, new ParentPhoneChangeInput(an, fatherA, NEW, "Đổi số", false, OLD, List.of(fatherA))))
                .isInstanceOf(GlobalException.class);
    }

    @Test
    void rejectsNumberOfOtherGuardian() {
        assertThatThrownBy(() -> service.requestFromParent(
                        parent,
                        new ParentPhoneChangeInput(
                                an, fatherA, LOGIN, "Đổi số", false, OLD, List.of(fatherA, fatherB))))
                .isInstanceOf(GlobalException.class);
    }
}
