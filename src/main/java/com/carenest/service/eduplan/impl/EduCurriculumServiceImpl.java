package com.carenest.service.eduplan.impl;

import com.carenest.dto.eduplan.CurriculumContentResponse;
import com.carenest.dto.eduplan.CurriculumGoalResponse;
import com.carenest.dto.eduplan.CurriculumRef;
import com.carenest.dto.eduplan.CurriculumSourceResponse;
import com.carenest.entity.eduplan.EduCurriculumExpectedResult;
import com.carenest.entity.eduplan.EduCurriculumGoal;
import com.carenest.entity.eduplan.EduCurriculumGoalContent;
import com.carenest.entity.eduplan.EduCurriculumSubDomain;
import com.carenest.entity.eduplan.EduDomain;
import com.carenest.exception.GlobalException;
import com.carenest.repository.eduplan.EduCurriculumContentRepository;
import com.carenest.repository.eduplan.EduCurriculumExpectedResultRepository;
import com.carenest.repository.eduplan.EduCurriculumGoalContentRepository;
import com.carenest.repository.eduplan.EduCurriculumGoalRepository;
import com.carenest.repository.eduplan.EduCurriculumSourceRepository;
import com.carenest.repository.eduplan.EduCurriculumSubDomainRepository;
import com.carenest.repository.eduplan.EduDomainRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.eduplan.EduCurriculumService;
import com.carenest.service.organization.AgeGroupService;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.EduGoalRowKind;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EduCurriculumServiceImpl implements EduCurriculumService {
    private static final String LOG_PREFIX = "[EduCurriculumServiceImpl]";

    private final EduCurriculumSourceRepository sourceRepository;
    private final EduCurriculumSubDomainRepository subDomainRepository;
    private final EduCurriculumExpectedResultRepository expectedResultRepository;
    private final EduCurriculumGoalRepository goalRepository;
    private final EduCurriculumGoalContentRepository goalContentRepository;
    private final EduCurriculumContentRepository contentRepository;
    private final EduDomainRepository domainRepository;
    private final SchoolStructureService schoolStructureService;
    private final AgeGroupService ageGroupService;

    @Override
    public List<CurriculumSourceResponse> getSources() {
        String logPrefix = LOG_PREFIX + "|getSources";
        log.info("{}|START", logPrefix);
        try {
            List<CurriculumSourceResponse> sources =
                    sourceRepository.findAllByActiveTrueOrderByIssuedDateDesc().stream()
                            .map(s -> new CurriculumSourceResponse(
                                    s.getId(),
                                    s.getCode(),
                                    s.getTitle(),
                                    s.getDocumentNo(),
                                    s.getIssuedDate(),
                                    s.getIssuer(),
                                    s.getOfficialUrl(),
                                    s.getRetrievedFromUrl(),
                                    s.getRetrievedAt(),
                                    s.getScopeNote()))
                            .toList();
            log.info("{}|END", logPrefix);
            return sources;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public List<CurriculumGoalResponse> getGoals(Long ageGroupId, Long schoolYearId, CurrentUser currentUser) {
        String logPrefix = LOG_PREFIX + "|getGoals|ageGroupId=" + ageGroupId;
        log.info("{}|START", logPrefix);
        try {
            var groupRange = requireAgeRange(ageGroupId, schoolYearId, currentUser);
            List<EduCurriculumGoal> goals =
                    goalRepository.findAllByAgeFromMonthsAndAgeToMonthsOrderBySourceIdAscSortOrderAsc(
                            groupRange.ageFromMonths(), groupRange.ageToMonths());
            Map<Long, List<String>> contents = goals.isEmpty()
                    ? Map.of()
                    : goalContentRepository
                            .findAllByCurriculumGoalIdInOrderByCurriculumGoalIdAscSortOrderAsc(
                                    goals.stream().map(EduCurriculumGoal::getId).toList())
                            .stream()
                            .collect(Collectors.groupingBy(
                                    EduCurriculumGoalContent::getCurriculumGoalId,
                                    Collectors.mapping(EduCurriculumGoalContent::getText, Collectors.toList())));
            Map<Long, String> domainNames = domainNames();
            Map<Long, EduCurriculumSubDomain> subDomains = subDomains(groupRange);
            Map<Long, EduCurriculumExpectedResult> groups = expectedResultRepository
                    .findAllByAgeFromMonthsAndAgeToMonthsOrderBySourceIdAscSortOrderAsc(
                            groupRange.ageFromMonths(), groupRange.ageToMonths())
                    .stream()
                    .collect(Collectors.toMap(EduCurriculumExpectedResult::getId, Function.identity()));
            List<CurriculumGoalResponse> result = goals.stream()
                    .map(g -> {
                        EduCurriculumExpectedResult group = groups.get(g.getExpectedResultId());
                        Long subDomainId = group.getSubDomainId();
                        return new CurriculumGoalResponse(
                                g.getId(),
                                g.getSourceId(),
                                g.getDomainId(),
                                domainNames.get(g.getDomainId()),
                                subDomainId,
                                subDomainId == null
                                        ? null
                                        : subDomains.get(subDomainId).getText(),
                                group.getId(),
                                group.getGroupNo(),
                                group.getText(),
                                g.getGoalNo(),
                                g.getGoalText(),
                                g.getSectionRef(),
                                g.getSortOrder(),
                                contents.getOrDefault(g.getId(), List.of()));
                    })
                    .toList();
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public List<CurriculumContentResponse> getContents(Long ageGroupId, Long schoolYearId, CurrentUser currentUser) {
        String logPrefix = LOG_PREFIX + "|getContents|ageGroupId=" + ageGroupId;
        log.info("{}|START", logPrefix);
        try {
            var groupRange = requireAgeRange(ageGroupId, schoolYearId, currentUser);
            Map<Long, String> domainNames = domainNames();
            Map<Long, EduCurriculumSubDomain> subDomains = subDomains(groupRange);
            List<CurriculumContentResponse> result = contentRepository
                    .findAllByAgeFromMonthsAndAgeToMonthsOrderBySourceIdAscSortOrderAsc(
                            groupRange.ageFromMonths(), groupRange.ageToMonths())
                    .stream()
                    .map(c -> new CurriculumContentResponse(
                            c.getId(),
                            c.getSourceId(),
                            c.getDomainId(),
                            domainNames.get(c.getDomainId()),
                            c.getSubDomainId(),
                            c.getSubDomainId() == null
                                    ? null
                                    : subDomains.get(c.getSubDomainId()).getText(),
                            c.getCategoryNo(),
                            c.getCategory(),
                            c.getLabel(),
                            c.getText(),
                            c.getSectionRef(),
                            c.getSortOrder()))
                    .toList();
            log.info("{}|END", logPrefix);
            return result;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    public Map<Long, CurriculumRef> findRefs(EduGoalRowKind kind, Collection<Long> ids) {
        String logPrefix = LOG_PREFIX + "|findRefs|kind=" + kind + "|count=" + ids.size();
        log.info("{}|START", logPrefix);
        try {
            List<CurriculumRef> found = ids.isEmpty()
                    ? List.of()
                    : switch (kind) {
                        case SUB ->
                            subDomainRepository.findAllById(ids).stream()
                                    .map(s -> new CurriculumRef(
                                            s.getId(), s.getAgeFromMonths(), s.getAgeToMonths(), s.getText(), null))
                                    .toList();
                        case GROUP ->
                            expectedResultRepository.findAllById(ids).stream()
                                    .map(r -> new CurriculumRef(
                                            r.getId(), r.getAgeFromMonths(), r.getAgeToMonths(), r.getText(), null))
                                    .toList();
                        case GOAL ->
                            goalRepository.findAllById(ids).stream()
                                    .map(g -> new CurriculumRef(
                                            g.getId(),
                                            g.getAgeFromMonths(),
                                            g.getAgeToMonths(),
                                            g.getGoalText(),
                                            g.getSectionRef()))
                                    .toList();
                    };
            Map<Long, CurriculumRef> refs =
                    found.stream().collect(Collectors.toMap(CurriculumRef::id, Function.identity()));
            log.info("{}|END", logPrefix);
            return refs;
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private record AgeRange(Short ageFromMonths, Short ageToMonths) {}

    private AgeRange requireAgeRange(Long ageGroupId, Long schoolYearId, CurrentUser currentUser) {
        if (ageGroupId == null) throw GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND);
        if (schoolYearId != null) {
            var group = ageGroupService.getYearAgeGroups(currentUser, schoolYearId).stream()
                    .filter(candidate -> ageGroupId.equals(candidate.id()))
                    .findFirst()
                    .orElseThrow(() -> GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND));
            return new AgeRange(months(group.ageFromMonths()), months(group.ageToMonths()));
        }
        var group = schoolStructureService
                .findAgeGroup(ageGroupId)
                .orElseThrow(() -> GlobalException.of(ApiCode.AGE_GROUP_NOT_FOUND));
        return new AgeRange(group.ageFromMonths(), group.ageToMonths());
    }

    private static Short months(Integer value) {
        return value == null ? null : value.shortValue();
    }

    private Map<Long, EduCurriculumSubDomain> subDomains(AgeRange groupRange) {
        return subDomainRepository
                .findAllByAgeFromMonthsAndAgeToMonthsOrderBySourceIdAscSortOrderAsc(
                        groupRange.ageFromMonths(), groupRange.ageToMonths())
                .stream()
                .collect(Collectors.toMap(EduCurriculumSubDomain::getId, Function.identity()));
    }

    private Map<Long, String> domainNames() {
        return domainRepository.findAllByOrderBySortOrderAsc().stream()
                .collect(Collectors.toMap(EduDomain::getId, EduDomain::getName));
    }
}
