package com.carenest.service.account.impl;

import com.carenest.dto.account.ParentPhoneOption;
import com.carenest.dto.account.PhoneChangeContact;
import com.carenest.dto.child.GuardianChildSummary;
import com.carenest.entity.account.GuardianPhoneChangeRequest;
import com.carenest.entity.child.ChildGuardian;
import com.carenest.exception.GlobalException;
import com.carenest.repository.child.ChildGuardianRepository;
import com.carenest.service.child.ChildIntakeService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.ChildStatus;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ParentPhoneTargets {
    private final ChildGuardianRepository guardians;
    private final ChildIntakeService intake;

    record Family(Long userId, List<ChildGuardian> rows, Map<Long, GuardianChildSummary> children) {
        List<ParentPhoneOption> options() {
            return rows.stream()
                    .filter(this::selectable)
                    .map(row -> new ParentPhoneOption(
                            row.getChildId(),
                            children.get(row.getChildId()).fullName(),
                            row.getId(),
                            row.getFullName(),
                            row.getPhone(),
                            row.getUserId() != null,
                            affected(row).stream()
                                    .map(g -> new ParentPhoneOption.AffectedChild(
                                            g.getChildId(),
                                            children.get(g.getChildId()).fullName(),
                                            g.getId()))
                                    .toList()))
                    .toList();
        }

        ChildGuardian selected(Long childId, Long guardianId) {
            return rows.stream()
                    .filter(row ->
                            row.getId().equals(guardianId) && row.getChildId().equals(childId))
                    .filter(this::selectable)
                    .findFirst()
                    .orElseThrow(() -> GlobalException.of(ApiCode.CHILD_ACCESS_DENIED));
        }

        private boolean selectable(ChildGuardian row) {
            GuardianChildSummary child = children.get(row.getChildId());
            return child != null
                    && child.status() != ChildStatus.LEFT
                    && (row.getUserId() == null || row.getUserId().equals(userId));
        }

        List<ChildGuardian> affected(ChildGuardian selected) {
            return rows.stream()
                    .filter(row -> {
                        if (selected.getUserId() != null) return userId.equals(row.getUserId());
                        if (row.getId().equals(selected.getId())) return true;
                        return selectable(row)
                                && row.getUserId() == null
                                && selected.getCitizenId() != null
                                && !selected.getCitizenId().isBlank()
                                && selected.getCitizenId().equals(row.getCitizenId());
                    })
                    .sorted(Comparator.comparing(ChildGuardian::getId))
                    .toList();
        }
    }

    Family load(Long userId, boolean lock) {
        List<Long> ids = guardians.findLinkedChildIds(userId).stream()
                .distinct()
                .sorted()
                .toList();
        if (ids.isEmpty()) return new Family(userId, List.of(), Map.of());
        List<ChildGuardian> rows = new ArrayList<>();
        if (lock) {
            for (Long childId : ids) {
                List<ChildGuardian> group = guardians.lockByChildId(childId);
                if (group.stream().anyMatch(g -> userId.equals(g.getUserId()))) rows.addAll(group);
            }
        } else {
            rows.addAll(guardians.findFamilyRows(userId));
        }
        var children = intake.findChildSummaries(ids).stream()
                .collect(Collectors.toMap(GuardianChildSummary::id, Function.identity()));
        if (rows.stream().anyMatch(g -> !children.containsKey(g.getChildId()))) throw stale();
        return new Family(userId, rows, children);
    }

    static List<PhoneChangeContact> snapshot(List<ChildGuardian> affected) {
        return affected.stream()
                .map(g -> new PhoneChangeContact(g.getChildId(), g.getId(), g.getPhone()))
                .toList();
    }

    List<ChildGuardian> recheck(GuardianPhoneChangeRequest request) {
        Family family = load(request.getRequestedBy(), true);
        ChildGuardian selected = family.rows().stream()
                .filter(g -> g.getId().equals(request.getGuardianId())
                        && g.getChildId().equals(request.getChildId())
                        && family.selectable(g))
                .findFirst()
                .orElseThrow(ParentPhoneTargets::stale);
        List<ChildGuardian> affected = family.affected(selected);
        if (!Objects.equals(selected.getUserId(), request.getUserId())
                || !snapshot(affected).equals(request.getAffectedContacts())) throw stale();
        return affected;
    }

    static GlobalException stale() {
        return GlobalException.of(
                ApiCode.PHONE_CHANGE_REQUEST_STALE,
                "Hồ sơ hoặc liên kết đã thay đổi. Vui lòng tải lại trước khi gửi yêu cầu mới.");
    }
}
