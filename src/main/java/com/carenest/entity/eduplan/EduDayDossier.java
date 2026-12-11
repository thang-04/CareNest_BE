package com.carenest.entity.eduplan;

import jakarta.persistence.Entity;

/** Hồ sơ giáo án ngày của một chủ đề: gói gửi duyệt giáo án ngày (EDU-75, EDU-79). */
@Entity
@jakarta.persistence.DiscriminatorValue("DOSSIER")
public class EduDayDossier extends EduThemeScopedClassDoc {
    protected EduDayDossier() {}

    EduDayDossier(Long themeId) {
        super(themeId);
    }

    @Override
    public String getKind() {
        return DOSSIER;
    }
}
