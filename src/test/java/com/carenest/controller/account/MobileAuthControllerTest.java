package com.carenest.controller.account;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.carenest.dto.account.MobileAuthResponses;
import com.carenest.service.account.MobileAuthService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class MobileAuthControllerTest {
    private final MobileAuthService service = mock(MobileAuthService.class);
    private final org.springframework.test.web.servlet.MockMvc mvc =
            MockMvcBuilders.standaloneSetup(new MobileAuthController(service)).build();

    @Test
    void loginReturnsBearerTokensWithoutWebSessionCookie() throws Exception {
        when(service.login(any()))
                .thenReturn(new MobileAuthResponses.Session(
                        "access", "refresh", Instant.parse("2026-11-29T00:05:00Z"), false, null, null));
        mvc.perform(post("/mobile/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"0912345678\",\"password\":\"example\"}"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.accessToken").value("access"))
                .andExpect(jsonPath("$.data.refreshToken").value("refresh"));
    }

    @Test
    void firstLoginNeedsPasswordSetupBeforeIssuingTokens() throws Exception {
        when(service.login(any()))
                .thenReturn(new MobileAuthResponses.Session(
                        null, null, Instant.parse("2026-11-29T00:10:00Z"), true, "setup", null));
        mvc.perform(post("/mobile/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"0912345678\",\"password\":\"temporary\"}"))
                .andExpect(status().isPreconditionRequired())
                .andExpect(jsonPath("$.data.passwordChangeRequired").value(true))
                .andExpect(jsonPath("$.data.accessToken").doesNotExist())
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist());
    }
}
