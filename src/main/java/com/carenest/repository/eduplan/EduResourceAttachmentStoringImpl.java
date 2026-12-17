package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduResourceAttachment;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

class EduResourceAttachmentStoringImpl implements EduResourceAttachmentStoring {
    @PersistenceContext
    private EntityManager em;

    @Override
    public <S extends EduResourceAttachment> S save(S a) {
        if (!a.placed()) a.placeOnDayRow(dayRow(a.getDayPlanId(), a.getActivityKey()));
        if (em.contains(a)) return a;
        if (a.getId() == null) {
            em.persist(a);
            return a;
        }
        return em.merge(a);
    }

    @Override
    public <S extends EduResourceAttachment> S saveAndFlush(S a) {
        S saved = save(a);
        em.flush();
        return saved;
    }

    @Override
    public <S extends EduResourceAttachment> List<S> saveAll(Iterable<S> attachments) {
        List<S> out = new ArrayList<>();
        record Activity(Long weekId, String key) {}
        var rows = new HashMap<Activity, Long>();
        for (S a : attachments) {
            if (!a.placed()) {
                Activity activity = new Activity(a.getDayPlanId(), a.getActivityKey());
                a.placeOnDayRow(rows.computeIfAbsent(activity, k -> dayRow(k.weekId(), k.key())));
            }
            out.add(save(a));
        }
        return out;
    }

    @Override
    public <S extends EduResourceAttachment> List<S> saveAllAndFlush(Iterable<S> attachments) {
        List<S> out = saveAll(attachments);
        em.flush();
        return out;
    }

    /** Dòng ngày của mục hoạt động (khóa "ngày#mục"); tuần chưa có dòng ngày đó thì tạo dòng trống cùng trạng thái. */
    private Long dayRow(Long weekId, String activityKey) {
        em.flush();
        @SuppressWarnings("unchecked")
        List<Object[]> monday = em.createNativeQuery(
                        "select m.day_dossier_id, m.week_start, d.code from edu_day_plans m"
                                + " join edu_plan_documents d on d.id = m.id where m.id = :id and m.day_date = m.week_start for update")
                .setParameter("id", weekId)
                .getResultList();
        if (monday.isEmpty()) throw new IllegalArgumentException("Không có giáo án tuần " + weekId);
        Long dossier = ((Number) monday.getFirst()[0]).longValue();
        LocalDate week = EduDayPlanStore.date(monday.getFirst()[1]);
        String code = (String) monday.getFirst()[2];
        LocalDate day = LocalDate.parse(activityKey.split("#", 2)[0]);
        if (day.isBefore(week) || day.isAfter(week.plusDays(4)))
            throw new IllegalArgumentException("Ngày gắn học liệu nằm ngoài tuần của giáo án");
        List<?> found = em.createNativeQuery(
                        "select id from edu_day_plans where day_dossier_id = :dossier and day_date = :day")
                .setParameter("dossier", dossier)
                .setParameter("day", day)
                .getResultList();
        if (!found.isEmpty()) return ((Number) found.getFirst()).longValue();
        long id = ((Number) em.createNativeQuery("select nextval('edu_class_doc_id_seq')")
                        .getSingleResult())
                .longValue();
        int offset = (int) (day.toEpochDay() - week.toEpochDay());
        em.createNativeQuery("insert into edu_plan_documents (id, doc_type, code, status, classroom_id, team_plan_id,"
                        + " theme_id, review_round, approvals, created_by, last_author_id, lock_version)"
                        + " select :id, 'DAY', left(code, -1) || :offset, status, classroom_id, team_plan_id, theme_id,"
                        + " review_round, approvals, created_by, last_author_id, lock_version"
                        + " from edu_plan_documents where id = :week")
                .setParameter("id", id)
                .setParameter("offset", String.valueOf(offset))
                .setParameter("week", weekId)
                .executeUpdate();
        em.createNativeQuery(
                        "insert into edu_day_plans (id, week_start, day_date, week_plan_id, day_dossier_id, content)"
                                + " select :id, week_start, :day, week_plan_id, day_dossier_id, '{}'::jsonb from edu_day_plans"
                                + " where id = :week")
                .setParameter("id", id)
                .setParameter("day", day)
                .setParameter("week", weekId)
                .executeUpdate();
        return id;
    }
}
