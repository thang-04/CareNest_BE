package com.carenest.service.eduplan.impl;

import com.carenest.dto.eduplan.EduConfigRequest;
import com.carenest.dto.eduplan.EduConfigResponse;
import com.carenest.dto.organization.AgeGroupResponse;
import com.carenest.dto.organization.SchoolYearResponse;
import com.carenest.entity.eduplan.EduDomain;
import com.carenest.entity.eduplan.EduSettings;
import com.carenest.exception.GlobalException;
import com.carenest.mapper.eduplan.EduYearPlanMapper;
import com.carenest.repository.eduplan.EduDomainRepository;
import com.carenest.repository.eduplan.EduSettingsRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.EduPlanAccessPolicy;
import com.carenest.service.account.AccountService;
import com.carenest.service.eduplan.EduConfigService;
import com.carenest.service.eduplan.EduWorkflowService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class EduConfigServiceImpl implements EduConfigService {
    private static final String LOG_PREFIX = "[EduConfigServiceImpl]";
    // Kế hoạch ngày lấy môn, đề tài từ dòng này nên không bỏ được
    private static final String LESSON_ROW_KEY = "hoc";
    private static final TypeReference<List<EduConfigResponse.WeekRow>> WEEK_ROWS = new TypeReference<>() {};

    private final EduDomainRepository domainRepository;
    private final EduSettingsRepository settingsRepository;
    private final SchoolStructureService schoolStructureService;
    private final EduPlanAccessPolicy accessPolicy;
    private final EduYearPlanMapper mapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final AccountService accountService;
    private final StaffAssignmentService staffAssignmentService;
    private final EduWorkflowService workflowService;

    @Override
    public EduConfigResponse getEduConfig() {
        String logPrefix = LOG_PREFIX + "|getEduConfig";
        log.info("{}|START", logPrefix);
        try {
            EduConfigResponse config = toConfig(null);
            log.info("{}|END", logPrefix);
            return config;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public EduConfigResponse getEduConfig(CurrentUser currentUser) {
        String logPrefix = LOG_PREFIX + "|getEduConfig|userId=" + (currentUser != null ? currentUser.userId() : null);
        log.info("{}|START", logPrefix);
        try {
            EduConfigResponse config = toConfig(currentUser);
            log.info("{}|END", logPrefix);
            return config;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public EduConfigResponse updateEduConfig(CurrentUser currentUser, EduConfigRequest request) {
        String logPrefix = LOG_PREFIX + "|updateEduConfig|userId=" + currentUser.userId();
        log.info("{}|START", logPrefix);
        try {
            // EDU-11/94/97: cấu hình kế hoạch giáo dục chỉ Hiệu trưởng có phân công hiệu lực được thay đổi.
            // EDU-108: HT cố định; PHT khi được bật EDU_PLAN_CONFIG
            if (!accessPolicy.canEditConfig(currentUser)) {
                throw GlobalException.of(ApiCode.EDU_CONFIG_FORBIDDEN);
            }

            EduSettings settings =
                    settingsRepository.findForUpdate().orElseThrow(() -> GlobalException.of(ApiCode.CONFIG_MISSING));

            EduConfigResponse.Signers currentSigners =
                    objectMapper.readValue(settings.getSigners(), EduConfigResponse.Signers.class);
            EduConfigRequest.Signers signers = request.signers();
            if (signers != null) {
                boolean matchesProjection = Objects.equals(signers.year(), currentSigners.year())
                        && Objects.equals(signers.branch(), currentSigners.branch())
                        && Objects.equals(signers.week(), currentSigners.week());
                if (!matchesProjection) {
                    throw GlobalException.of(ApiCode.EDU_CONFIG_FORBIDDEN);
                }
            }

            List<EduConfigResponse.WeekRow> weekRows = normalizeWeekRows(request.weekRows());
            List<EduDomain> domains = saveDomains(request.extraDomains());
            guardRename(domains, request.domainLabels());
            applyLabels(domains, request.domainLabels());

            settings.update(
                    settings.getSigners(),
                    objectMapper.writeValueAsString(weekRows),
                    currentUser.userId(),
                    clock.instant());

            EduConfigResponse config = toConfig(currentUser);
            log.info("{}|END", logPrefix);
            return config;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private EduConfigResponse toConfig(CurrentUser currentUser) {
        EduSettings settings = settingsRepository
                .findById(EduSettings.SINGLETON_ID)
                .orElseThrow(() -> GlobalException.of(ApiCode.CONFIG_MISSING));

        com.carenest.dto.eduplan.EduWorkflowPolicyResponse workflow = null;
        boolean canConfigure = false;
        List<Long> yearCreationScopes = List.of();

        if (currentUser != null) {
            workflow = workflowService.getPolicy(currentUser);
            canConfigure = accessPolicy.canEditConfig(currentUser);
            EduWorkflowPolicy.RolePolicy yearPolicy = workflowService.loadPolicy("year");
            yearCreationScopes = schoolStructureService.findAgeGroups().stream()
                    .filter(ag -> accessPolicy.canAuthorYearPlan(currentUser, yearPolicy, ag.id()))
                    .map(AgeGroupResponse::id)
                    .toList();
        }

        String defaults = settingsRepository.readPlanDefaults();
        return new EduConfigResponse(
                domainRepository.findAllByActiveTrueOrderBySortOrderAsc().stream()
                        .map(mapper::toConfigDomain)
                        .toList(),
                schoolStructureService.findSchoolYears(),
                schoolStructureService.findAgeGroups(),
                objectMapper.readValue(settings.getSigners(), EduConfigResponse.Signers.class),
                objectMapper.readValue(settings.getWeekRows(), WEEK_ROWS),
                signerNames(),
                workflow,
                canConfigure,
                yearCreationScopes,
                currentUser == null
                        ? List.of()
                        : schoolStructureService.findAgeGroups().stream()
                                .filter(age -> accessPolicy.canAuthorYearPlan(
                                        currentUser, workflowService.loadPolicy("schoolYear"), age.id()))
                                .map(AgeGroupResponse::id)
                                .toList(),
                canConfigure,
                objectMapper.readTree(defaults == null ? "{}" : defaults),
                schoolStructureService.hasPreparingSchoolYear(LocalDate.now(clock)));
    }

    // EDU-21: họ tên in dưới chỗ ký; Tổ trưởng của từng nhóm tuổi theo năm học (hôm nay nếu thuộc năm đó, không thì đầu
    // năm)
    private EduConfigResponse.SignerNames signerNames() {
        LocalDate today = LocalDate.now(clock);
        List<AgeGroupResponse> ageGroups = schoolStructureService.findAgeGroups();
        Map<String, Map<String, Set<Long>>> leaderIds = new LinkedHashMap<>();
        for (SchoolYearResponse year : schoolStructureService.findSchoolYears()) {
            LocalDate at =
                    !today.isBefore(year.startDate()) && !today.isAfter(year.endDate()) ? today : year.startDate();
            Map<String, Set<Long>> byGroup = new LinkedHashMap<>();
            ageGroups.forEach(ag ->
                    byGroup.put(ag.code(), staffAssignmentService.findActiveTeamLeaderIds(year.id(), ag.id(), at)));
            leaderIds.put(year.name(), byGroup);
        }
        Map<Long, String> names = accountService.findFullNames(leaderIds.values().stream()
                .flatMap(m -> m.values().stream())
                .flatMap(Set::stream)
                .collect(Collectors.toSet()));
        Map<String, Map<String, List<String>>> teamLeaders = new LinkedHashMap<>();
        leaderIds.forEach((year, byGroup) -> {
            Map<String, List<String>> named = new LinkedHashMap<>();
            byGroup.forEach((code, ids) -> named.put(
                    code,
                    ids.stream()
                            .map(names::get)
                            .filter(Objects::nonNull)
                            .sorted()
                            .toList()));
            teamLeaders.put(year, named);
        });
        return new EduConfigResponse.SignerNames(
                accountService.findActiveFullNamesByRole(CareNestRole.PRINCIPAL),
                accountService.findActiveFullNamesByRole(CareNestRole.VICE_PRINCIPAL),
                teamLeaders);
    }

    private static List<EduConfigResponse.WeekRow> normalizeWeekRows(List<EduConfigRequest.WeekRow> rows) {
        Set<String> keys = new HashSet<>();
        List<EduConfigResponse.WeekRow> result = rows.stream()
                .map(r -> new EduConfigResponse.WeekRow(
                        r.key().trim(),
                        r.label().trim(),
                        // Mặc định cả tuần thì dòng đó cũng được gộp
                        r.canMerge() || r.allWeek(),
                        r.allWeek(),
                        r.extraLabel() == null || r.extraLabel().isBlank()
                                ? null
                                : r.extraLabel().trim()))
                .toList();
        if (!result.stream().allMatch(r -> keys.add(r.key()))) {
            throw GlobalException.of(ApiCode.WEEK_ROW_KEY_DUPLICATE);
        }
        if (!keys.contains(LESSON_ROW_KEY)) {
            throw GlobalException.of(ApiCode.LESSON_ROW_REQUIRED);
        }
        return result;
    }

    /** Lĩnh vực thêm: bật theo thứ tự yêu cầu sau 5 lĩnh vực chuẩn, tạo mới nếu chưa có, ẩn lĩnh vực bị bỏ. */
    private List<EduDomain> saveDomains(List<String> requestedExtras) {
        List<EduDomain> domains = domainRepository.findAllByOrderBySortOrderAsc();
        Set<String> standardNames = domains.stream()
                .filter(EduDomain::isStandard)
                .map(d -> d.getName().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        List<String> extras = requestedExtras.stream().map(String::trim).toList();
        Set<String> seen = new HashSet<>();
        for (String name : extras) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (standardNames.contains(lower) || !seen.add(lower)) {
                throw GlobalException.of(ApiCode.DOMAIN_NAME_EXISTS, name);
            }
        }
        Map<String, EduDomain> extraByName = domains.stream()
                .filter(d -> !d.isStandard())
                .collect(Collectors.toMap(EduDomain::getName, Function.identity()));
        short base = (short) (standardNames.size() + 1);
        for (int i = 0; i < extras.size(); i++) {
            short order = (short) (base + i);
            EduDomain existing = extraByName.remove(extras.get(i));
            if (existing == null) {
                domainRepository.save(EduDomain.createExtra(extras.get(i), order));
            } else {
                existing.placeExtra(true, order);
            }
        }
        extraByName.values().forEach(d -> d.placeExtra(false, d.getSortOrder()));
        return domainRepository.findAllByOrderBySortOrderAsc();
    }

    /** EDU-11: chỉ đổi tên khi đang chuẩn bị năm học; hồ sơ đã ban hành giữ tên cũ trong bản chụp. */
    private void guardRename(List<EduDomain> domains, Map<String, String> labels) {
        boolean renamed = domains.stream()
                .anyMatch(d -> labels.containsKey(d.getName())
                        && !Objects.equals(cleanLabel(d.getName(), labels.get(d.getName())), d.getDisplayLabel()));
        if (!renamed) return;
        if (!schoolStructureService.hasPreparingSchoolYear(LocalDate.now(clock))) {
            throw GlobalException.of(ApiCode.EDU_DOMAIN_RENAME_LOCKED);
        }
        String current = objectMapper.writeValueAsString(domains.stream()
                .filter(d -> d.getDisplayLabel() != null)
                .collect(Collectors.toMap(EduDomain::getName, EduDomain::getDisplayLabel)));
        settingsRepository.freezeDomainLabels(current);
        settingsRepository.freezeReleaseMemberDomainLabels(current);
    }

    // Tên hiển thị để trống hoặc trùng tên gốc thì dùng lại tên gốc
    private static String cleanLabel(String name, String label) {
        String clean = label == null ? "" : label.trim();
        return clean.isEmpty() || clean.equals(name) ? null : clean;
    }

    private static void applyLabels(List<EduDomain> domains, Map<String, String> labels) {
        for (EduDomain domain : domains) {
            if (!labels.containsKey(domain.getName())) {
                continue;
            }
            domain.rename(cleanLabel(domain.getName(), labels.get(domain.getName())));
        }
    }
}
