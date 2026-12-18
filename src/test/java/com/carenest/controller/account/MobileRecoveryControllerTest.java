package com.carenest.controller.account;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.carenest.dto.account.AuthResponses;
import com.carenest.service.account.MobileRecoveryService;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

class MobileRecoveryControllerTest {
    private final MobileRecoveryService service = mock(MobileRecoveryService.class);
    private final org.springframework.test.web.servlet.MockMvc mvc = MockMvcBuilders.standaloneSetup(
                    new MobileRecoveryController(service))
            .build();

    private ResultActions submit(String action, Map<String, String> data) throws Exception {
        return mvc.perform(post("/mobile/auth/password/" + action)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JsonMapper.builder().build().writeValueAsString(data)));
    }

    @Test
    void publicJsonContract() throws Exception {
        String id = "a".repeat(43);
        String proof = "b".repeat(43);
        Instant now = Instant.now();
        var result = AuthResponses.OtpRequest.of(id, now.plusSeconds(300), now.plusSeconds(60), now);
        when(service.forgot(eq("user@example.invalid"), anyString())).thenReturn(result);
        when(service.resend(eq(id), anyString())).thenReturn(result);
        when(service.verify(id, "000000")).thenReturn(new AuthResponses.ResetToken(proof, now.plusSeconds(600)));
        submit("forgot", Map.of("identifier", "user@example.invalid"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(jsonPath("$.data.requestId").value(id))
                .andExpect(jsonPath("$.data.otp").doesNotExist());
        submit("resend", Map.of("requestId", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resendInSeconds").value(60));
        submit("verify", Map.of("requestId", id, "otp", "000000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.resetToken").value(proof));
        String next = java.util.UUID.randomUUID().toString();
        submit("reset", Map.of("token", proof, "newPassword", next, "confirmPassword", next))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(header().doesNotExist("Set-Cookie"));
        verify(service).reset(any());
    }

    @Test
    void malformedInputNeverReachesService() throws Exception {
        submit("verify", Map.of("requestId", "a".repeat(43), "otp", "abc")).andExpect(status().isBadRequest());
        submit("forgot", Map.of("identifier", " ")).andExpect(status().isBadRequest());
        submit("reset", Map.of()).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
