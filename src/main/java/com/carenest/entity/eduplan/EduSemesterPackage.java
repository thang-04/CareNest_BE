package com.carenest.entity.eduplan;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Gói kế hoạch giáo dục chủ đề của một học kỳ (EDU-74, EDU-75). */
@Getter
@Entity
@Table(name = "edu_semester_packages")
public class EduSemesterPackage extends EduClassDoc {
    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "semester_no", nullable = false, updatable = false)
    Integer semesterNo;

    @Override
    public String getKind() {
        return SEMESTER;
    }
}
