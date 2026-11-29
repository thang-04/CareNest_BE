package com.carenest.service.account.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.carenest.dto.organization.SchoolYearDetailResponse;
import com.carenest.entity.account.PermissionChangeLog;
import com.carenest.entity.account.UserPermissionOverride;
import com.carenest.repository.account.PermissionChangeLogRepository;
import com.carenest.repository.account.UserPermissionOverrideRepository;
import com.carenest.service.organization.SchoolYearService;
import com.carenest.utils.enums.PermissionEffect;
import com.carenest.utils.enums.PermissionScope;
import com.carenest.utils.enums.PermissionState;
import com.carenest.utils.enums.SchoolYearStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PermissionYearExpiryTest {

    private static final Long YEAR_ID = 7L;
    private static final Long CLOSER_ID = 1L;

    @Mock
    private UserPermissionOverrideRepository overrideRepository;

    @Mock
    private PermissionChangeLogRepository changeLogRepository;

    @Mock
    private SchoolYearService schoolYearService;

    @InjectMocks
    private PermissionYearExpiry expiry;

    @Test
    @DisplayName(
            "AUTH-30: năm đóng ⇒ mỗi việc giao riêng ghi lịch sử → INHERIT, người đóng năm là người thực hiện, rồi xoá")
    void expiredRowsAreLoggedThenDeleted() {
        UserPermissionOverride grant = row(10L, "MENU_MANAGE", PermissionEffect.GRANT, PermissionScope.SCHOOL);
        UserPermissionOverride revoke = row(11L, "CHILD_ENROLL", PermissionEffect.REVOKE, null);
        given(overrideRepository.findExpired()).willReturn(List.of(grant, revoke));
        given(schoolYearService.findSchoolYearDetail(YEAR_ID)).willReturn(Optional.of(year(CLOSER_ID)));

        expiry.expireClosedYears();

        ArgumentCaptor<List<PermissionChangeLog>> logs = listCaptor();
        verify(changeLogRepository).saveAll(logs.capture());
        assertThat(logs.getValue()).hasSize(2).allSatisfy(log -> {
            assertThat(log.getActorUserId()).isEqualTo(CLOSER_ID);
            assertThat(log.getAfterState()).isEqualTo(PermissionState.INHERIT);
            assertThat(log.getReason()).isEqualTo("Hết hạn cùng năm học 2025-2026");
        });
        assertThat(logs.getValue().get(0).getBeforeState()).isEqualTo(PermissionState.GRANT);
        assertThat(logs.getValue().get(0).getBeforeScope()).isEqualTo(PermissionScope.SCHOOL);
        assertThat(logs.getValue().get(1).getBeforeState()).isEqualTo(PermissionState.REVOKE);
        assertThat(logs.getValue().get(0).getBatchId())
                .isEqualTo(logs.getValue().get(1).getBatchId());
        verify(overrideRepository).deleteAll(List.of(grant, revoke));
    }

    @Test
    @DisplayName("AUTH-30: năm cũ không có người đóng ⇒ ghi người đã giao quyền")
    void yearWithoutCloserFallsBackToGrantor() {
        UserPermissionOverride grant = row(10L, "STOCK_MANAGE", PermissionEffect.GRANT, PermissionScope.CAMPUS);
        given(overrideRepository.findExpiredByUserId(10L)).willReturn(List.of(grant));
        given(schoolYearService.findSchoolYearDetail(YEAR_ID)).willReturn(Optional.of(year(null)));

        assertThat(expiry.expireForUser(10L)).isEqualTo(1);

        ArgumentCaptor<List<PermissionChangeLog>> logs = listCaptor();
        verify(changeLogRepository).saveAll(logs.capture());
        assertThat(logs.getValue())
                .singleElement()
                .satisfies(log -> assertThat(log.getActorUserId()).isEqualTo(grant.getCreatedBy()));
    }

    @Test
    @DisplayName("AUTH-30: không có dòng hết hạn ⇒ không ghi, không xoá")
    void nothingExpiredDoesNothing() {
        given(overrideRepository.findExpired()).willReturn(List.of());

        expiry.expireClosedYears();

        verify(changeLogRepository, never()).saveAll(any());
        verify(overrideRepository, never()).deleteAll(any());
    }

    @Test
    @DisplayName("AUTH-30: không đọc được năm học ⇒ giữ dòng, lần sau thử lại")
    void unknownYearKeepsRows() {
        given(overrideRepository.findExpired())
                .willReturn(List.of(row(10L, "MENU_MANAGE", PermissionEffect.GRANT, PermissionScope.SCHOOL)));
        given(schoolYearService.findSchoolYearDetail(YEAR_ID)).willReturn(Optional.empty());

        expiry.expireClosedYears();

        verify(overrideRepository, never()).deleteAll(any());
    }

    private static UserPermissionOverride row(
            Long userId, String code, PermissionEffect effect, PermissionScope scope) {
        UserPermissionOverride override = UserPermissionOverride.create(userId, code, effect, scope, "x", 99L);
        override.assignSchoolYear(YEAR_ID);
        return override;
    }

    private static SchoolYearDetailResponse year(Long closedBy) {
        LocalDate day = LocalDate.of(2025, 9, 1);
        return new SchoolYearDetailResponse(
                YEAR_ID,
                "2025-2026",
                day,
                day.plusYears(1),
                day,
                day,
                day,
                day,
                SchoolYearStatus.CLOSED,
                0L,
                null,
                null,
                Instant.parse("2026-06-01T00:00:00Z"),
                closedBy,
                null,
                null,
                day,
                false);
    }

    @SuppressWarnings("unchecked")
    private static <T> ArgumentCaptor<List<T>> listCaptor() {
        return ArgumentCaptor.forClass(List.class);
    }
}
