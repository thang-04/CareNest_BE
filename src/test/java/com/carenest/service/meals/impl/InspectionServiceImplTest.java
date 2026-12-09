package com.carenest.service.meals.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.dto.meals.InspectionDayResponse;
import com.carenest.dto.meals.InspectionReopenRequest;
import com.carenest.dto.meals.InspectionSaveRequest;
import com.carenest.dto.meals.InspectionSheetResponse;
import com.carenest.dto.meals.InspectionSignRequest;
import com.carenest.entity.meals.InspectionEvent;
import com.carenest.entity.meals.InspectionSheet;
import com.carenest.entity.meals.MealCount;
import com.carenest.exception.GlobalException;
import com.carenest.repository.meals.FoodSampleRepository;
import com.carenest.repository.meals.InspectionSheetRepository;
import com.carenest.repository.meals.MealCountRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.TestPermissions;
import com.carenest.security.authorization.CampusAccessPolicy;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.InspectionStatus;
import com.carenest.utils.enums.InspectionTab;
import com.carenest.utils.enums.Permission;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// Khung dòng được hỏi theo từng mẫu với tham số khác nhau, nên không bắt buộc mọi stub phải khớp chặt
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InspectionServiceImplTest {
    private static final Instant NOW = Instant.parse("2026-11-10T01:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 11, 10);
    private static final Long CAMPUS = 1L;
    private static final CurrentUser PHT = TestPermissions.userWithDefaults(7L, CareNestRole.VICE_PRINCIPAL);

    @Mock
    private InspectionSheetRepository sheetRepository;

    @Mock
    private FoodSampleRepository campusLookup;

    @Mock
    private InspectionSkeleton skeleton;

    @Mock
    private CampusAccessPolicy campusAccessPolicy;

    @Mock
    private MealCountRepository mealCountRepository;

    private final AtomicReference<InspectionSheet> stored = new AtomicReference<>();
    private InspectionServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new InspectionServiceImpl(
                sheetRepository,
                campusLookup,
                skeleton,
                mealCountRepository,
                campusAccessPolicy,
                Clock.fixed(NOW, ZoneOffset.UTC));
        // Mặc định sổ báo ăn của ngày đã xác nhận để ký được M2/M3
        MealCount confirmedCount = mock(MealCount.class);
        lenient().when(confirmedCount.isConfirmed()).thenReturn(true);
        lenient().when(mealCountRepository.findByCampusIdAndDate(CAMPUS, DAY)).thenReturn(List.of(confirmedCount));
        lenient().when(campusLookup.campusExists(CAMPUS)).thenReturn(true);
        lenient()
                .when(campusAccessPolicy.canEditCampus(PHT, Permission.FOOD_SAFETY_APPROVE, CAMPUS))
                .thenReturn(true);
        // Kho giả: một biên bản (điểm trường, ngày, mẫu) giữ trong bộ nhớ
        lenient()
                .when(sheetRepository.findByCampusIdAndSheetDateAndTab(eq(CAMPUS), eq(DAY), any()))
                .thenAnswer(call -> Optional.ofNullable(stored.get()));
        lenient()
                .when(sheetRepository.findByCampusIdAndSheetDate(CAMPUS, DAY))
                .thenAnswer(call -> stored.get() == null ? List.of() : List.of(stored.get()));
        lenient().when(sheetRepository.saveAndFlush(any(InspectionSheet.class))).thenAnswer(call -> {
            InspectionSheet sheet = call.getArgument(0);
            stored.set(sheet);
            return sheet;
        });
    }

    private static Map<String, Object> row(String key, String sensory) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("key", key);
        row.put("dishName", "Cá hấp");
        row.put("servings", 40);
        if (sensory != null) {
            row.put("sensory", sensory);
        }
        return row;
    }

    private static Map<String, Object> freshRow(String key, String sensory) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("key", key);
        row.put("name", "Thịt");
        row.put("sensory", sensory);
        return row;
    }

    @SafeVarargs
    private static InspectionSaveRequest save(int expectedVersion, Map<String, Object>... rows) {
        return new InspectionSaveRequest(expectedVersion, Map.of("place", "Bếp ăn"), List.of(rows), null);
    }

    private static void assertApiCode(Throwable thrown, ApiCode expected) {
        assertThat(thrown).isInstanceOf(GlobalException.class);
        assertThat(((GlobalException) thrown).getApiCode()).isEqualTo(expected);
    }

    private void savedAndSignable() {
        service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("LUNCH:KINDERGARTEN:5", "PASS")));
    }

    @Test
    @DisplayName("AC-1: chưa lưu thì trả khung dựng từ dữ liệu nguồn cho đủ năm mẫu")
    void dayShowsSkeletonWhenNothingSaved() {
        when(skeleton.rows(InspectionTab.PROCESS, CAMPUS, DAY)).thenReturn(List.of(row("LUNCH:KINDERGARTEN:5", null)));

        InspectionDayResponse day = service.getDay(PHT, CAMPUS, DAY);

        assertThat(day.canEdit()).isTrue();
        assertThat(day.sheets()).hasSize(InspectionTab.values().length);
        InspectionSheetResponse process = day.sheets().stream()
                .filter(s -> s.tab() == InspectionTab.PROCESS)
                .findFirst()
                .orElseThrow();
        assertThat(process.saved()).isFalse();
        assertThat(process.rows()).hasSize(1);
    }

    @Test
    @DisplayName("AC-2: lưu nháp rồi đọc lại giữ ô PHT nhập và lấy lại ô hệ thống từ nguồn mới")
    void saveKeepsInputAndRefreshesSystemCells() {
        Map<String, Object> input = row("LUNCH:KINDERGARTEN:5", "PASS");
        input.put("prepDoneAt", "08:30");
        InspectionSheetResponse saved = service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, input));
        assertThat(saved.version()).isEqualTo(1);
        assertThat(saved.status()).isEqualTo(InspectionStatus.DRAFT);

        // Nguồn đổi suất từ 40 sang 42 sau khi lưu nháp
        Map<String, Object> source = row("LUNCH:KINDERGARTEN:5", null);
        source.put("servings", 42);
        when(skeleton.rows(InspectionTab.PROCESS, CAMPUS, DAY)).thenReturn(List.of(source));
        InspectionDayResponse day = service.getDay(PHT, CAMPUS, DAY);

        Map<String, Object> shown = day.sheets().stream()
                .filter(s -> s.tab() == InspectionTab.PROCESS)
                .findFirst()
                .orElseThrow()
                .rows()
                .getFirst();
        assertThat(shown)
                .containsEntry("servings", 42)
                .containsEntry("prepDoneAt", "08:30")
                .containsEntry("sensory", "PASS");
    }

    @Test
    @DisplayName("Lưu lệch phiên bản ⇒ xung đột, không ghi đè bản người khác vừa lưu")
    void staleVersionIsRejected() {
        service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("a", null)));

        assertThatThrownBy(() -> service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("a", null))))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_STALE));
    }

    @Test
    @DisplayName("Ô lạ hoặc sai kiểu bị từ chối")
    void invalidCellsAreRejected() {
        Map<String, Object> unknown = row("a", null);
        unknown.put("hack", "x");
        Map<String, Object> badTime = row("b", null);
        badTime.put("prepDoneAt", "25:99");
        Map<String, Object> badValue = row("c", "MAYBE");

        for (Map<String, Object> bad : List.of(unknown, badTime, badValue)) {
            assertThatThrownBy(() -> service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, bad)))
                    .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_ROW_INVALID));
        }
        verify(sheetRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("INS-01: không có FOOD_SAFETY_APPROVE ở điểm trường thì không ghi được; ngày chưa tới bị từ chối")
    void writeNeedsPermissionAndNotFutureDate() {
        CurrentUser other = TestPermissions.userWithDefaults(8L, CareNestRole.TEACHER);

        assertThatThrownBy(() -> service.save(other, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("a", null))))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_ACCESS_DENIED));
        assertThatThrownBy(() ->
                        service.save(PHT, CAMPUS, DAY.plusDays(1), InspectionTab.PROCESS, save(0, row("a", null))))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_DATE_FUTURE));
    }

    @Test
    @DisplayName("INS-05: ngày đã qua ghi được không cần duyệt, nhưng thiếu lý do thì bị từ chối")
    void pastDayNeedsReasonOnly() {
        LocalDate past = DAY.minusDays(1);
        when(sheetRepository.findByCampusIdAndSheetDateAndTab(CAMPUS, past, InspectionTab.PROCESS))
                .thenAnswer(call -> Optional.ofNullable(stored.get()));
        InspectionSaveRequest noReason = new InspectionSaveRequest(0, Map.of(), List.of(row("a", "PASS")), " a ");

        assertThatThrownBy(() -> service.save(PHT, CAMPUS, past, InspectionTab.PROCESS, noReason))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_REASON_REQUIRED));
        verify(sheetRepository, never()).saveAndFlush(any());

        service.save(
                PHT,
                CAMPUS,
                past,
                InspectionTab.PROCESS,
                new InspectionSaveRequest(0, Map.of(), List.of(row("a", "PASS")), "  Quên ghi hôm qua "));

        // Tự lưu lại cùng lý do không sinh thêm dòng lịch sử
        service.save(
                PHT,
                CAMPUS,
                past,
                InspectionTab.PROCESS,
                new InspectionSaveRequest(1, Map.of(), List.of(row("a", "FAIL")), "Quên ghi hôm qua"));

        InspectionSheet saved = stored.get();
        assertThat(saved.getDocVersion()).isEqualTo(2);
        assertThat(saved.getHistory()).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo(InspectionEvent.PAST_EDITED);
            assertThat(event.note()).isEqualTo("Quên ghi hôm qua");
        });
    }

    @Test
    @DisplayName("INS-05: ngày hôm nay lưu nháp không cần lý do, không ghi lịch sử")
    void todayNeedsNoReason() {
        service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("a", "PASS")));

        assertThat(stored.get().getHistory()).isEmpty();
    }

    @Test
    @DisplayName("AC-3: ký khi còn dòng chưa Đạt / Không đạt ⇒ 422, biên bản vẫn nháp")
    void signNeedsEverySensoryChosen() {
        service.save(
                PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("a", "PASS"), row("b", null), row("c", "FAIL")));

        assertThatThrownBy(() -> service.sign(PHT, CAMPUS, DAY, InspectionTab.PROCESS, null))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_SENSORY_MISSING));
        assertThat(stored.get().getStatus()).isEqualTo(InspectionStatus.DRAFT);
    }

    @Test
    @DisplayName(
            "INS-02, QĐ 1246: dòng Không đạt (cảm quan hoặc xét nghiệm nhanh) phải ghi biện pháp xử lý mới ký được")
    void signNeedsActionForFailedRows() {
        // M1 tươi không có cột tên món/số suất của M2, M3
        Map<String, Object> failedSensory = freshRow("a", "FAIL");
        Map<String, Object> failedRapid = freshRow("b", "PASS");
        failedRapid.put("rapidTest", "FAIL");
        Map<String, Object> blankNote = freshRow("c", "FAIL");
        blankNote.put("note", "   ");
        service.save(PHT, CAMPUS, DAY, InspectionTab.FRESH, save(0, failedSensory, failedRapid, blankNote));

        assertThatThrownBy(() -> service.sign(PHT, CAMPUS, DAY, InspectionTab.FRESH, null))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_ACTION_MISSING))
                .hasMessageContaining("3");

        // Ghi đủ biện pháp xử lý cho cả ba dòng ⇒ ký được
        for (Map<String, Object> row : List.of(failedSensory, failedRapid, blankNote)) {
            row.put("note", "Trả lại nhà cung cấp");
        }
        service.save(PHT, CAMPUS, DAY, InspectionTab.FRESH, save(1, failedSensory, failedRapid, blankNote));

        assertThat(service.sign(PHT, CAMPUS, DAY, InspectionTab.FRESH, null).status())
                .isEqualTo(InspectionStatus.SIGNED);
    }

    @Test
    @DisplayName("INS-03: sổ báo ăn chưa xác nhận hoặc chưa có ⇒ M2/M3 chưa ký được, nêu lý do")
    void processAndServeNeedConfirmedMealCount() {
        MealCount pending = mock(MealCount.class);
        when(mealCountRepository.findByCampusIdAndDate(CAMPUS, DAY)).thenReturn(List.of(pending));
        InspectionSheetResponse draft =
                service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("LUNCH:KINDERGARTEN:5", "PASS")));
        assertThat(draft.signBlockedReason()).isNotNull();
        assertThatThrownBy(() -> service.sign(PHT, CAMPUS, DAY, InspectionTab.PROCESS, null))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_MEAL_COUNT_UNCONFIRMED));

        when(mealCountRepository.findByCampusIdAndDate(CAMPUS, DAY)).thenReturn(List.of());
        assertThatThrownBy(() -> service.sign(PHT, CAMPUS, DAY, InspectionTab.PROCESS, null))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_MEAL_COUNT_UNCONFIRMED));
    }

    @Test
    @DisplayName("INS-02: chưa lưu thì không chốt được; tên người ký quá 100 ký tự bị từ chối")
    void signNeedsSavedSheetAndShortSignerName() {
        assertThatThrownBy(() -> service.sign(PHT, CAMPUS, DAY, InspectionTab.PROCESS, null))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_NOT_SAVED));

        service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("a", "PASS")));

        assertThatThrownBy(() -> service.sign(
                        PHT, CAMPUS, DAY, InspectionTab.PROCESS, new InspectionSignRequest("a".repeat(101))))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_SIGNER_NAME_INVALID));
    }

    @Test
    @DisplayName("M5 không bắt buộc cột Đạt / Không đạt khi ký")
    void sampleSheetSignsWithoutSensory() {
        service.save(PHT, CAMPUS, DAY, InspectionTab.SAMPLE, save(0, row("sample:1", null)));

        InspectionSheetResponse signed = service.sign(PHT, CAMPUS, DAY, InspectionTab.SAMPLE, null);

        assertThat(signed.status()).isEqualTo(InspectionStatus.SIGNED);
    }

    @Test
    @DisplayName(
            "AC-4, AC-7: chốt ghi tên người ký (đã cắt khoảng trắng), khóa biên bản, bản chụp không đổi khi nguồn đổi")
    void signLocksAndSnapshots() {
        savedAndSignable();

        InspectionSheetResponse signed =
                service.sign(PHT, CAMPUS, DAY, InspectionTab.PROCESS, new InspectionSignRequest("  Nguyễn Thị Lan  "));

        assertThat(signed.status()).isEqualTo(InspectionStatus.SIGNED);
        assertThat(signed.signature().signerName()).isEqualTo("Nguyễn Thị Lan");
        assertThat(signed.signature().signedBy()).isEqualTo(PHT.userId());
        assertThat(signed.signature().documentVersion()).isEqualTo(1);
        assertThat(signed.history())
                .extracting(InspectionSheetResponse.Event::action)
                .containsExactly("SIGNED");

        // Nguồn đổi sau khi ký: biên bản vẫn trả bản chụp lúc ký
        Map<String, Object> changed = row("LUNCH:KINDERGARTEN:5", null);
        changed.put("servings", 99);
        lenient().when(skeleton.rows(InspectionTab.PROCESS, CAMPUS, DAY)).thenReturn(List.of(changed));
        InspectionSheetResponse again = service.getDay(PHT, CAMPUS, DAY).sheets().stream()
                .filter(s -> s.tab() == InspectionTab.PROCESS)
                .findFirst()
                .orElseThrow();
        assertThat(again.rows().getFirst()).containsEntry("servings", 40);

        // Sửa trực tiếp sau khi ký ⇒ 409
        assertThatThrownBy(() -> service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(1, row("x", "PASS"))))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_SIGNED));
    }

    @Test
    @DisplayName("AC-5, INS-04: sửa lại cần lý do; có lý do ⇒ về nháp, lần chốt cũ vào lịch sử, chốt lại được")
    void reopenNeedsReasonAndKeepsHistory() {
        savedAndSignable();
        InspectionSheetResponse signed = service.sign(PHT, CAMPUS, DAY, InspectionTab.PROCESS, null);
        // Không nhập tên ⇒ để trống cho trường ký tay trên bản in
        assertThat(signed.signature().signerName()).isNull();

        assertThatThrownBy(() ->
                        service.reopen(PHT, CAMPUS, DAY, InspectionTab.PROCESS, new InspectionReopenRequest("ab")))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_REASON_REQUIRED));

        InspectionSheetResponse reopened = service.reopen(
                PHT, CAMPUS, DAY, InspectionTab.PROCESS, new InspectionReopenRequest("  Nhập sai giờ  "));

        assertThat(reopened.status()).isEqualTo(InspectionStatus.DRAFT);
        assertThat(reopened.signature()).isNull();
        assertThat(reopened.version()).isEqualTo(2);
        assertThat(reopened.history())
                .extracting(InspectionSheetResponse.Event::action)
                .containsExactly("SIGNED", "REOPENED");
        assertThat(reopened.history().getLast().note()).isEqualTo("Nhập sai giờ");

        // Lưu và ký lại sau khi sửa
        Map<String, Object> failed = row("LUNCH:KINDERGARTEN:5", "FAIL");
        failed.put("note", "Loại bỏ, nấu lại");
        service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(2, failed));
        assertThat(service.sign(PHT, CAMPUS, DAY, InspectionTab.PROCESS, null).history())
                .hasSize(3);
    }

    @Test
    @DisplayName("Sửa lại biên bản chưa ký ⇒ 409")
    void reopenUnsignedIsRejected() {
        service.save(PHT, CAMPUS, DAY, InspectionTab.PROCESS, save(0, row("a", "PASS")));

        assertThatThrownBy(() ->
                        service.reopen(PHT, CAMPUS, DAY, InspectionTab.PROCESS, new InspectionReopenRequest("lý do")))
                .satisfies(ex -> assertApiCode(ex, ApiCode.INSPECTION_NOT_SIGNED));
    }
}
