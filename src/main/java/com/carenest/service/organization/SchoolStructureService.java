package com.carenest.service.organization;

import com.carenest.dto.organization.AgeGroupResponse;
import com.carenest.dto.organization.CampusOptionResponse;
import com.carenest.dto.organization.ClassroomResponse;
import com.carenest.dto.organization.SchoolYearResponse;
import com.carenest.security.CurrentUser;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Danh mục năm học, nhóm tuổi cho module khác (education-plan) đọc qua service, không qua repository; danh sách
 * campus/lớp cho form phân công lọc theo phạm vi người xem (AUTH-01, AUTH-02).
 */
public interface SchoolStructureService {

    List<SchoolYearResponse> findSchoolYears();

    /** Có năm học đang trong thời gian chuẩn bị (CFG-YR-05). */
    boolean hasPreparingSchoolYear(java.time.LocalDate today);

    Optional<SchoolYearResponse> findSchoolYear(Long schoolYearId);

    List<AgeGroupResponse> findAgeGroups();

    Optional<AgeGroupResponse> findAgeGroup(Long ageGroupId);

    /** campusId → tên điểm trường; không kiểm phạm vi (nơi gọi đã kiểm). */
    Map<Long, String> findCampusNames(Collection<Long> campusIds);

    /** Tên ngắn các điểm trường của một năm học, chưa đặt thì tên đầy đủ. */
    Map<Long, String> findCampusShortNames(Long schoolYearId);

    List<CampusOptionResponse> listCampuses(CurrentUser actor);

    /** Danh mục nội bộ; nơi gọi phải kiểm phạm vi đọc trước. */
    List<CampusOptionResponse> findCampusOptions();

    /** Lớp của năm học đang diễn ra tại campus. */
    List<ClassroomResponse> listCurrentClassrooms(CurrentUser actor, Long campusId);
}
