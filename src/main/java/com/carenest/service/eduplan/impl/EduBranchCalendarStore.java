package com.carenest.service.eduplan.impl;

import com.carenest.dto.eduplan.ClassCalendarPreviewRequest;
import com.carenest.entity.eduplan.EduBranchWeekNote;
import com.carenest.entity.eduplan.EduClassBranch;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduPlan;
import com.carenest.entity.eduplan.EduTheme;
import com.carenest.repository.eduplan.EduBranchWeekNoteRepository;
import com.carenest.repository.eduplan.EduBreakRepository;
import com.carenest.repository.eduplan.EduClassBranchRepository;
import com.carenest.repository.eduplan.EduPlanRepository;
import com.carenest.repository.eduplan.EduThemeRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lịch chủ đề nhánh của lớp lưu ở edu_branches (calendar_id) và edu_branch_week_notes (V261). Lớp này dựng lại và đọc
 * hình dạng JSON cũ ({schemaVersion, themeSchedules, branches, names, notes}) để API và FE không đổi:
 * themeSchedules đọc từ edu_themes (chủ đề lớn chỉ đọc với lớp), names và notes suy ra từ nhánh, không lưu.
 */
@Component
@RequiredArgsConstructor
class EduBranchCalendarStore {
    private final EduClassBranchRepository branchRepository;
    private final EduBranchWeekNoteRepository noteRepository;
    private final EduThemeRepository themeRepository;
    private final EduBreakRepository breakRepository;
    private final EduPlanRepository planRepository;
    private final ObjectMapper objectMapper;

    /** themeSchedules + branches (kèm weekNotes theo chỉ số tuần); chưa có names, notes. */
    ObjectNode rawContent(EduClassDoc calendar) {
        ObjectNode out = objectMapper.createObjectNode();
        out.put("schemaVersion", 2);
        ArrayNode schedules = out.putArray("themeSchedules");
        for (EduTheme theme : planMemo(
                "themes",
                calendar.getYearPlanId(),
                () -> themeRepository.findAllByYearPlanIdOrderBySortOrderAsc(calendar.getYearPlanId()))) {
            ObjectNode s = schedules.addObject();
            s.put("themeId", theme.getId());
            putDate(s, "startDate", theme.getStartDate());
            putDate(s, "endDate", theme.getEndDate());
        }
        ArrayNode branches = out.putArray("branches");
        if (calendar.getId() == null) return out;
        List<EduClassBranch> rows = planMemo(
                        "branches",
                        calendar.getYearPlanId(),
                        () -> branchRepository.findAllByTeamPlanIdOrderBySortOrderAscIdAsc(calendar.getYearPlanId()))
                .stream()
                .filter(b -> calendar.getId().equals(b.getCalendarId()))
                .toList();
        Map<Long, List<EduBranchWeekNote>> notes = rows.isEmpty()
                ? Map.of()
                : noteRepository
                        .findAllByBranchIdIn(
                                rows.stream().map(EduClassBranch::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(EduBranchWeekNote::getBranchId));
        for (EduClassBranch row : rows) {
            ObjectNode b = branches.addObject();
            b.put("key", row.getBranchKey().toString());
            b.put("themeId", row.getThemeId());
            if (row.getSourceTemplateId() == null) b.putNull("sourceTemplateId");
            else b.put("sourceTemplateId", row.getSourceTemplateId());
            b.put("name", row.getName());
            putDate(b, "startDate", row.getStartDate());
            putDate(b, "endDate", row.getEndDate());
            ObjectNode weekNotes = b.putObject("weekNotes");
            notes.getOrDefault(row.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(EduBranchWeekNote::getWeekOffset))
                    .forEach(n -> weekNotes.put(String.valueOf(n.getWeekOffset()), n.getNote()));
        }
        return out;
    }

    /** rawContent cộng names và notes (theo ngày thứ Hai của tuần học) suy ra từ nhánh. */
    ObjectNode contentOf(EduClassDoc calendar) {
        ObjectNode out = rawContent(calendar);
        ObjectNode names = out.putObject("names");
        ObjectNode notes = out.putObject("notes");
        try {
            var draft = draftOf(out);
            if (draft == null || out.path("branches").isEmpty()) return out;
            var breaks = this.<com.carenest.entity.eduplan.EduBreak>planMemo(
                            "breaks",
                            calendar.getYearPlanId(),
                            () -> breakRepository.findAllByYearPlanIdOrderBySortOrderAsc(calendar.getYearPlanId()))
                    .stream()
                    .map(b -> new EduTeachingCalendar.BreakRange(b.getStartDate(), b.getEndDate()))
                    .toList();
            var order = draft.themeSchedules().stream()
                    .sorted(Comparator.comparing(ClassCalendarPreviewRequest.ThemeSchedule::startDate))
                    .map(ClassCalendarPreviewRequest.ThemeSchedule::themeId)
                    .toList();
            var projected = EduTeachingCalendar.reorderThemeBlocks(draft, order, breaks, null)
                    .calendar();
            projected.names().forEach((k, v) -> names.put(k, v));
            projected.notes().forEach((k, v) -> notes.put(k, v));
        } catch (RuntimeException ex) {
            // Lịch chưa hợp lệ (nháp thiếu ngày…): chưa có tên và ghi chú theo tuần
        }
        return out;
    }

    /** Ghi lại tập nhánh và ghi chú của lịch theo JSON gửi lên; mã chủ đề và mẫu nguồn của nhánh cũ không đổi. */
    void replace(EduClassDoc calendar, ObjectNode next) {
        TransactionSynchronizationManager.unbindResourceIfPossible("branchStore:branches:" + calendar.getYearPlanId());
        EduPlan plan = planRepository.findById(calendar.getYearPlanId()).orElseThrow();
        Map<UUID, EduClassBranch> existing =
                branchRepository.findAllByCalendarIdOrderBySortOrderAscIdAsc(calendar.getId()).stream()
                        .collect(Collectors.toMap(EduClassBranch::getBranchKey, b -> b));
        Set<UUID> seen = new HashSet<>();
        List<EduClassBranch> kept = new ArrayList<>();
        Map<Long, JsonNode> notesOf = new LinkedHashMap<>();
        int order = 0;
        for (JsonNode bs : next.path("branches")) {
            UUID key = UUID.fromString(bs.path("key").asString(""));
            if (!seen.add(key)) continue;
            String name = bs.path("name").asString("");
            LocalDate start = date(bs.path("startDate"));
            LocalDate end = date(bs.path("endDate"));
            EduClassBranch row = existing.get(key);
            if (row == null)
                row = EduClassBranch.create(
                        plan,
                        calendar.getId(),
                        key,
                        bs.path("themeId").asLong(),
                        bs.hasNonNull("sourceTemplateId")
                                ? bs.path("sourceTemplateId").asLong()
                                : null,
                        name,
                        start,
                        end,
                        order);
            else row.edit(name, start, end, order);
            order++;
            row = branchRepository.save(row);
            kept.add(row);
            notesOf.put(row.getId(), bs.path("weekNotes"));
        }
        List<EduClassBranch> removed = existing.entrySet().stream()
                .filter(e -> !seen.contains(e.getKey()))
                .map(Map.Entry::getValue)
                .toList();
        if (!kept.isEmpty())
            noteRepository.deleteAllByBranchIds(
                    kept.stream().map(EduClassBranch::getId).toList());
        if (!removed.isEmpty()) branchRepository.deleteAll(removed);
        List<EduBranchWeekNote> notes = new ArrayList<>();
        notesOf.forEach((branchId, weekNotes) -> {
            if (!weekNotes.isObject()) return;
            weekNotes.properties().forEach(e -> {
                String text = e.getValue().asString("");
                if (text.isBlank() || !e.getKey().matches("\\d{1,4}")) return;
                notes.add(EduBranchWeekNote.of(branchId, Integer.parseInt(e.getKey()), text));
            });
        });
        noteRepository.saveAll(notes);
        branchRepository.flush();
    }

    /** Danh sách chủ đề/kỳ nghỉ của kế hoạch chỉ đọc một lần trong mỗi giao dịch (tránh N+1 khi liệt kê nhiều lịch). */
    @SuppressWarnings("unchecked")
    private <T> List<T> planMemo(String kind, Long planId, java.util.function.Supplier<List<T>> load) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return load.get();
        String key = "branchStore:" + kind + ":" + planId;
        Object hit = TransactionSynchronizationManager.getResource(key);
        if (hit != null) return (List<T>) hit;
        List<T> value = load.get();
        TransactionSynchronizationManager.bindResource(key, value);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                TransactionSynchronizationManager.unbindResourceIfPossible(key);
            }
        });
        return value;
    }

    private ClassCalendarPreviewRequest.CalendarDraft draftOf(ObjectNode content) {
        List<ClassCalendarPreviewRequest.ThemeSchedule> schedules = new ArrayList<>();
        for (JsonNode ts : content.path("themeSchedules")) {
            LocalDate start = date(ts.path("startDate"));
            LocalDate end = date(ts.path("endDate"));
            if (start == null || end == null) return null;
            schedules.add(new ClassCalendarPreviewRequest.ThemeSchedule(
                    ts.path("themeId").asLong(), start, end));
        }
        if (schedules.isEmpty()) return null;
        List<ClassCalendarPreviewRequest.BranchSchedule> branches = new ArrayList<>();
        for (JsonNode bs : content.path("branches")) {
            LocalDate start = date(bs.path("startDate"));
            LocalDate end = date(bs.path("endDate"));
            if (start == null || end == null) return null;
            Map<String, String> weekNotes = new HashMap<>();
            bs.path("weekNotes")
                    .properties()
                    .forEach(e -> weekNotes.put(e.getKey(), e.getValue().asString("")));
            branches.add(new ClassCalendarPreviewRequest.BranchSchedule(
                    bs.path("key").asString(""),
                    bs.path("themeId").asLong(),
                    bs.hasNonNull("sourceTemplateId")
                            ? bs.path("sourceTemplateId").asLong()
                            : null,
                    bs.path("name").asString(""),
                    start,
                    end,
                    weekNotes));
        }
        return new ClassCalendarPreviewRequest.CalendarDraft(schedules, branches);
    }

    private static LocalDate date(JsonNode node) {
        String text = node == null || node.isNull() ? "" : node.asString("");
        return text.isBlank() ? null : LocalDate.parse(text);
    }

    private static void putDate(ObjectNode node, String field, LocalDate value) {
        if (value == null) node.putNull(field);
        else node.put(field, value.toString());
    }
}
