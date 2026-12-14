package com.carenest.entity.eduplan;

import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;

/** Loại không có dòng nào: lọc theo loại rỗng (type(d) in :types không nhận danh sách rỗng). */
@Entity
@DiscriminatorValue("NONE")
public class EduNoClassDoc extends EduClassDoc {
    protected EduNoClassDoc() {}

    @Override
    public String getKind() {
        return "none";
    }
}
