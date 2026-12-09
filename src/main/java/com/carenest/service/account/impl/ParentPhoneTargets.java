package com.carenest.service.account.impl;

import com.carenest.dto.account.ParentPhoneOption;
import com.carenest.dto.account.PhoneChangeContact;
import com.carenest.dto.child.GuardianChildSummary;
import com.carenest.dto.child.GuardianFamilyRow;
import com.carenest.entity.account.GuardianPhoneChangeRequest;
import com.carenest.exception.GlobalException;
import com.carenest.service.child.ChildIntakeService;
import com.carenest.service.child.GuardianChildLinkService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.ChildStatus;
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
    private final GuardianChildLinkService guardians;
    private final ChildIntakeService intake;

    record Family(Long userId, List<GuardianFamilyRow> rows, Map<Long, GuardianChildSummary> children) {
        List<ParentPhoneOption> options() {
            return rows.stream()
                    .filter(this::selectable)
                    .map(row -> new ParentPhoneOption(
                            row.childId(),
                            children.get(row.childId()).fullName(),
                            row.id(),
                            row.fullName(),
                            row.phone(),
                            row.userId() != null,
                            affected(row).stream()
                                    .map(g -> new ParentPhoneOption.AffectedChild(
                                            g.childId(),
                                            children.get(g.childId()).fullName(),
                                            g.id()))
                                    .toList()))
                    .toList();
        }

        GuardianFamilyRow selected(Long childId, Long guardianId) {
            return rows.stream()
                    .filter(row -> row.id().equals(guardianId) && row.childId().equals(childId))
                    .filter(this::selectable)
                    .findFirst()
                    .orElseThrow(() -> GlobalException.of(ApiCode.CHILD_ACCESS_DENIED));
        }

        private boolean selectable(GuardianFamilyRow row) {
            GuardianChildSummary child = children.get(row.childId());
            return child != null
                    && child.status() != ChildStatus.LEFT
                    && (row.userId() == null || row.userId().equals(userId));
        }

        List<GuardianFamilyRow> affected(GuardianFamilyRow selected) {
            return rows.stream()
                    .filter(row -> {
                        if (selected.userId() != null) return userId.equals(row.userId());
                        if (row.id().equals(selected.id())) return true;
                        return selectable(row)
                                && row.userId() == null
                                && selected.citizenId() != null
                                && !selected.citizenId().isBlank()
                                && selected.citizenId().equals(row.citizenId());
                    })
                    .sorted(Comparator.comparing(GuardianFamilyRow::id))
                    .toList();
        }
    }

    Family load(Long userId, boolean lock) {
        List<GuardianFamilyRow> rows = lock ? guardians.lockFamilyRows(userId) : guardians.findFamilyRows(userId);
        if (rows.isEmpty()) return new Family(userId, List.of(), Map.of());
        List<Long> ids =
                rows.stream().map(GuardianFamilyRow::childId).distinct().toList();
        var children = intake.findChildSummaries(ids).stream()
                .collect(Collectors.toMap(GuardianChildSummary::id, Function.identity()));
        if (rows.stream().anyMatch(g -> !children.containsKey(g.childId()))) throw stale();
        return new Family(userId, rows, children);
    }

    static List<PhoneChangeContact> snapshot(List<GuardianFamilyRow> affected) {
        return affected.stream()
                .map(g -> new PhoneChangeContact(g.childId(), g.id(), g.phone()))
                .toList();
    }

    List<GuardianFamilyRow> recheck(GuardianPhoneChangeRequest request) {
        Family family = load(request.getRequestedBy(), true);
        GuardianFamilyRow selected = family.rows().stream()
                .filter(g -> g.id().equals(request.getGuardianId())
                        && g.childId().equals(request.getChildId())
                        && family.selectable(g))
                .findFirst()
                .orElseThrow(ParentPhoneTargets::stale);
        List<GuardianFamilyRow> affected = family.affected(selected);
        if (!Objects.equals(selected.userId(), request.getUserId())
                || !snapshot(affected).equals(request.getAffectedContacts())) throw stale();
        return affected;
    }

    static GlobalException stale() {
        return GlobalException.of(
                ApiCode.PHONE_CHANGE_REQUEST_STALE,
                "Hồ sơ hoặc liên kết đã thay đổi. Vui lòng tải lại trước khi gửi yêu cầu mới.");
    }
}
