package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.dto.eduplan.EduConfigRequest;
import com.carenest.entity.eduplan.EduDomain;
import com.carenest.entity.eduplan.EduSettings;
import com.carenest.exception.GlobalException;
import com.carenest.repository.eduplan.EduDomainRepository;
import com.carenest.repository.eduplan.EduSettingsRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.authorization.EduPlanAccessPolicy;
import com.carenest.service.organization.SchoolStructureService;
import com.carenest.utils.ApiCode;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** EDU-11: ngoài thời gian chuẩn bị năm học không đổi được tên lĩnh vực. */
class EduConfigDomainRenameTest {

    @Test
    void renameOutsidePreparationIsRejected() {
        EduDomainRepository domains = mock(EduDomainRepository.class);
        EduSettingsRepository settingsRepository = mock(EduSettingsRepository.class);
        SchoolStructureService structure = mock(SchoolStructureService.class);
        EduPlanAccessPolicy access = mock(EduPlanAccessPolicy.class);
        EduSettings settings = mock(EduSettings.class);
        when(access.canEditConfig(any())).thenReturn(true);
        when(settingsRepository.findForUpdate()).thenReturn(Optional.of(settings));
        when(settings.getSigners()).thenReturn("{}");
        List<EduDomain> existing = List.of(EduDomain.createExtra("Kỹ năng sống", (short) 6));
        when(domains.findAllByOrderBySortOrderAsc()).thenReturn(existing);
        EduConfigServiceImpl service = new EduConfigServiceImpl(
                domains,
                settingsRepository,
                structure,
                access,
                null,
                new ObjectMapper(),
                Clock.systemUTC(),
                null,
                null,
                null);
        EduConfigRequest request = new EduConfigRequest(
                Map.of("Kỹ năng sống", "Kỹ năng"),
                List.of("Kỹ năng sống"),
                null,
                List.of(new EduConfigRequest.WeekRow("hoc", "Hoạt động học", false, false, null)));

        assertThatThrownBy(() -> service.updateEduConfig(mock(CurrentUser.class), request))
                .isInstanceOf(GlobalException.class)
                .hasFieldOrPropertyWithValue("apiCode", ApiCode.EDU_DOMAIN_RENAME_LOCKED);
        verify(settingsRepository, never()).freezeDomainLabels(any());
    }
}
