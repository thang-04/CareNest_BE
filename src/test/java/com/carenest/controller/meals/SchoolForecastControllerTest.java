package com.carenest.controller.meals;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.carenest.config.SecurityConfig;
import com.carenest.config.WebMvcConfig;
import com.carenest.dto.meals.SchoolForecastRequest;
import com.carenest.dto.meals.SchoolForecastResponse;
import com.carenest.security.CurrentUser;
import com.carenest.security.CurrentUserService;
import com.carenest.security.RestAccessDeniedHandler;
import com.carenest.security.RestAuthenticationEntryPoint;
import com.carenest.service.meals.FreshGoodsService;
import com.carenest.service.meals.SchoolForecastService;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Permission;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(FreshGoodsController.class)
@Import({WebMvcConfig.class, SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class})
class SchoolForecastControllerTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);
    private static final String BODY = """
            {"campusId":2,"date":"2026-11-30","periodFrom":"2026-11-30","periodTo":"2026-12-04"}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private FreshGoodsService freshGoods;

    @MockitoBean
    private SchoolForecastService school;

    @MockitoBean
    private CurrentUserService users;

    private CurrentUser nutritionVp(Set<Permission> permissions) {
        CurrentUser user =
                new CurrentUser(7L, "vp", "vp", "PHT", null, Set.of(CareNestRole.VICE_PRINCIPAL), permissions);
        given(users.getCurrentUser()).willReturn(user);
        return user;
    }

    @Test
    void schoolReadReturnsEnvelopeAndDate() throws Exception {
        nutritionVp(Set.of(Permission.MENU_MANAGE));
        given(school.getSchoolForecast(any(), any(), any(), any()))
                .willReturn(new SchoolForecastResponse(DAY, DAY, DAY.plusDays(4), List.of(), List.of(), List.of()));
        mvc.perform(get("/api/nutrition/fresh-forecasts/school")
                        .param("date", "2026-11-30")
                        .param("periodFrom", "2026-11-30")
                        .param("periodTo", "2026-12-04")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VICE_PRINCIPAL"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.date").value("2026-11-30"));
    }

    @Test
    void nutritionPermissionReachesEnsureWithoutStockPermission() throws Exception {
        CurrentUser user = nutritionVp(Set.of(Permission.MENU_MANAGE));
        mvc.perform(post("/api/nutrition/fresh-forecasts/school/ensure")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VICE_PRINCIPAL"))))
                .andExpect(status().isOk());
        verify(school).ensureForecast(user, new SchoolForecastRequest(2L, DAY, DAY, DAY.plusDays(4)));
    }

    @Test
    void missingPermissionCannotEnsure() throws Exception {
        nutritionVp(Set.of());
        mvc.perform(post("/api/nutrition/fresh-forecasts/school/ensure")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VICE_PRINCIPAL"))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(school);
    }

    @Test
    void missingDateRejectedBeforeService() throws Exception {
        nutritionVp(Set.of(Permission.MENU_MANAGE));
        mvc.perform(post("/api/nutrition/fresh-forecasts/school/ensure")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"campusId\":2}")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_VICE_PRINCIPAL"))))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(school);
    }
}
