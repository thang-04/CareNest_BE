package com.carenest.controller.account;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.carenest.config.SecurityConfig;
import com.carenest.config.WebMvcConfig;
import com.carenest.dto.account.RolePermissionResponse;
import com.carenest.security.CurrentUser;
import com.carenest.security.CurrentUserService;
import com.carenest.security.RestAccessDeniedHandler;
import com.carenest.security.RestAuthenticationEntryPoint;
import com.carenest.security.TestPermissions;
import com.carenest.service.account.PermissionService;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.Permission;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(PermissionController.class)
@Import({WebMvcConfig.class, SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class})
class PermissionControllerTest {

    private static final String UPDATE_TEACHER_JSON = """
            {"permissions":["CHILD_PROFILE_VIEW"],"reason":"Cho phép xem hồ sơ trẻ"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CurrentUserService currentUserService;

    @MockitoBean
    private PermissionService permissionService;

    @ParameterizedTest
    @EnumSource(
            value = CareNestRole.class,
            names = {"VICE_PRINCIPAL", "TEACHER", "ADMIN", "KITCHEN_STAFF", "PARENT"})
    @DisplayName("AUTH-11: chỉ PRINCIPAL vào được các endpoint quản lý quyền")
    void nonPrincipalRolesAreRejectedOnEveryEndpoint(CareNestRole role) throws Exception {
        authenticateAs(role);

        for (MockHttpServletRequestBuilder request : List.of(
                get("/api/permissions"),
                get("/api/role-permissions"),
                get("/api/role-permissions/TEACHER"),
                get("/api/role-permissions/edu-workflow-issues"),
                put("/api/role-permissions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"x\",\"roles\":[{\"role\":\"TEACHER\",\"permissions\":[]}]}"),
                put("/api/role-permissions/TEACHER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_TEACHER_JSON),
                get("/api/accounts/20/permission-overrides"),
                put("/api/accounts/20/permission-overrides")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"overrides\":[],\"reason\":\"x\"}"),
                post("/api/accounts/20/permission-overrides/carry-over")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"x\"}"),
                get("/api/permission-change-logs"))) {
            mockMvc.perform(withRole(request, role))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403));
        }
        verifyNoInteractions(permissionService);
    }

    @Test
    @DisplayName("AUTH-30: PRINCIPAL giữ việc giao riêng sang năm mới; thiếu lý do ⇒ 400")
    void principalCarriesOverOverrides() throws Exception {
        CurrentUser principal = authenticateAs(CareNestRole.PRINCIPAL);
        given(permissionService.carryOverPermissionOverrides(eq(principal), eq(20L), any()))
                .willReturn(new com.carenest.dto.account.UserPermissionOverridesResponse(
                        20L, List.of(CareNestRole.VICE_PRINCIPAL), List.of(), List.of(), List.of()));

        mockMvc.perform(withRole(
                        post("/api/accounts/20/permission-overrides/carry-over")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"Giữ cho năm mới\"}"),
                        CareNestRole.PRINCIPAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.userId").value(20));
        mockMvc.perform(withRole(
                        post("/api/accounts/20/permission-overrides/carry-over")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\" \"}"),
                        CareNestRole.PRINCIPAL))
                .andExpect(status().isBadRequest());
    }

    @Test
    void principalUpdatesTeacherMatrix() throws Exception {
        CurrentUser principal = authenticateAs(CareNestRole.PRINCIPAL);
        given(permissionService.updateRolePermissions(eq(principal), eq(CareNestRole.TEACHER), any()))
                .willReturn(new RolePermissionResponse(
                        CareNestRole.TEACHER,
                        true,
                        List.of(Permission.CHILD_PROFILE_VIEW),
                        List.of(Permission.CHILD_PROFILE_VIEW)));

        mockMvc.perform(withRole(
                        put("/api/role-permissions/TEACHER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(UPDATE_TEACHER_JSON),
                        CareNestRole.PRINCIPAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.role").value("TEACHER"))
                .andExpect(jsonPath("$.data.permissions[0]").value("CHILD_PROFILE_VIEW"));
    }

    @Test
    @DisplayName("EDU-110: PUT /role-permissions lưu hàng loạt; thiếu lý do hoặc roles rỗng ⇒ 400")
    void bulkSaveRoute() throws Exception {
        CurrentUser principal = authenticateAs(CareNestRole.PRINCIPAL);
        given(permissionService.updateRolePermissionsBulk(eq(principal), any()))
                .willReturn(List.of(new RolePermissionResponse(
                        CareNestRole.PRINCIPAL,
                        true,
                        List.copyOf(Permission.EDU_WORKFLOW),
                        List.of(Permission.EDU_THEME_PLAN_APPROVE))));

        mockMvc.perform(withRole(
                        put("/api/role-permissions")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"EDU-110\",\"roles\":[{\"role\":\"PRINCIPAL\","
                                        + "\"permissions\":[\"EDU_THEME_PLAN_APPROVE\"]}]}"),
                        CareNestRole.PRINCIPAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].role").value("PRINCIPAL"));
        mockMvc.perform(withRole(
                        put("/api/role-permissions")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"roles\":[]}"),
                        CareNestRole.PRINCIPAL))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("EDU-110: 7202 trả issues trong data")
    void bulkSaveViolationReturnsIssues() throws Exception {
        CurrentUser principal = authenticateAs(CareNestRole.PRINCIPAL);
        given(permissionService.updateRolePermissionsBulk(eq(principal), any()))
                .willThrow(com.carenest.exception.GlobalException.withData(
                        com.carenest.utils.ApiCode.SIGNERS_INVALID,
                        new com.carenest.dto.account.EduWorkflowIssuesResponse(
                                List.of(new com.carenest.dto.account.EduWorkflowIssuesResponse.Issue(
                                        "THEME_PLAN", "NO_REVIEWER", List.of())))));

        mockMvc.perform(withRole(
                        put("/api/role-permissions")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"reason\":\"x\",\"roles\":[{\"role\":\"TEAM_LEADER\",\"permissions\":[]}]}"),
                        CareNestRole.PRINCIPAL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(7202))
                .andExpect(jsonPath("$.data.issues[0].rule").value("NO_REVIEWER"));
    }

    @Test
    @DisplayName("EDU-110: /role-permissions/edu-workflow-issues không nhầm với {role}")
    void issuesRouteIsNotRole() throws Exception {
        authenticateAs(CareNestRole.PRINCIPAL);
        given(permissionService.getEduWorkflowIssues())
                .willReturn(new com.carenest.dto.account.EduWorkflowIssuesResponse(List.of()));

        mockMvc.perform(withRole(get("/api/role-permissions/edu-workflow-issues"), CareNestRole.PRINCIPAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.issues").isEmpty());
    }

    @Test
    void missingReasonOrUnknownCodeIsRejectedWith400() throws Exception {
        authenticateAs(CareNestRole.PRINCIPAL);

        mockMvc.perform(withRole(
                        put("/api/role-permissions/TEACHER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"permissions\":[]}"),
                        CareNestRole.PRINCIPAL))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withRole(
                        put("/api/role-permissions/TEACHER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"permissions\":[\"child.view\"],\"reason\":\"x\"}"),
                        CareNestRole.PRINCIPAL))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withRole(get("/api/role-permissions/HEADMASTER"), CareNestRole.PRINCIPAL))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withRole(get("/api/permission-change-logs?size=500"), CareNestRole.PRINCIPAL))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(permissionService);
    }

    @Test
    void shouldReturn401WithoutToken() throws Exception {
        mockMvc.perform(get("/api/permissions")).andExpect(status().isUnauthorized());
    }

    private CurrentUser authenticateAs(CareNestRole role) {
        CurrentUser user = TestPermissions.userWithDefaults(1L, role);
        given(currentUserService.getCurrentUser()).willReturn(user);
        return user;
    }

    private static RequestBuilder withRole(MockHttpServletRequestBuilder request, CareNestRole role) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority(role.authority())));
    }
}
