package com.carenest.controller.account;

import com.carenest.service.account.ParentSmsRecoveryService;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Hidden
@RestController
// SecurityConfig xác thực khóa dịch vụ trước MVC; endpoint không dùng phiên của người dùng.
@PreAuthorize("isAnonymous()")
@RequiredArgsConstructor
public class ParentRecoveryController {
    private final ParentSmsRecoveryService recovery;

    public record Request(@NotBlank @Size(max = 40) String phone) {
        @Override
        public String toString() {
            return "ParentPasswordRecoveryRequest[redacted]";
        }
    }

    @PostMapping("/internal/auth/parent-password-recovery")
    public ResponseEntity<Void> recover(
            @Valid @RequestBody Request body, @RequestHeader("X-CareNest-Client-IP") String clientIp) {
        recovery.request(body.phone(), clientIp);
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).build();
    }
}
