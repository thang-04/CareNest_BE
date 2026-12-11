package com.carenest.repository.eduplan;

import com.carenest.entity.eduplan.EduResourceAttachment;
import java.util.List;

/** D28: lưu học liệu đính kèm vào đúng dòng ngày (tìm hoặc tạo dòng ngày của tuần). */
public interface EduResourceAttachmentStoring {
    <S extends EduResourceAttachment> S save(S attachment);

    <S extends EduResourceAttachment> S saveAndFlush(S attachment);

    <S extends EduResourceAttachment> List<S> saveAll(Iterable<S> attachments);

    <S extends EduResourceAttachment> List<S> saveAllAndFlush(Iterable<S> attachments);
}
