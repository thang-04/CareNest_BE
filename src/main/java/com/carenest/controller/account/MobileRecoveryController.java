package com.carenest.controller.account;

import com.carenest.dto.account.AuthRequests;
import com.carenest.dto.account.AuthResponses;
import com.carenest.dto.account.MobileRecoveryRequests.*;
import com.carenest.service.account.MobileRecoveryService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.ResponseJson;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/mobile/auth/password")
@PreAuthorize("permitAll()")
@SecurityRequirements
@RequiredArgsConstructor
@Slf4j
public class MobileRecoveryController {
    private static final String LOG_PREFIX = "[MobileRecoveryController]";
    private final MobileRecoveryService service;

    @PostMapping("/forgot")
    @Operation(operationId = "mobileRecoveryForgot")
    public ResponseEntity<ResponseJson<AuthResponses.OtpRequest>> forgot(
            @Valid @RequestBody MobileForgot body, HttpServletRequest http) {
        String logPrefix = LOG_PREFIX + "|forgot";
        log.info("{}|START", logPrefix);
        var result = service.forgot(body.identifier(), http.getRemoteAddr());
        log.info("{}|END", logPrefix);
        return success(result);
    }

    @PostMapping("/resend")
    @Operation(operationId = "mobileRecoveryResend")
    public ResponseEntity<ResponseJson<AuthResponses.OtpRequest>> resend(
            @Valid @RequestBody MobileResend body, HttpServletRequest http) {
        String logPrefix = LOG_PREFIX + "|resend";
        log.info("{}|START", logPrefix);
        var result = service.resend(body.requestId(), http.getRemoteAddr());
        log.info("{}|END", logPrefix);
        return success(result);
    }

    @PostMapping("/verify")
    @Operation(operationId = "mobileRecoveryVerify")
    public ResponseEntity<ResponseJson<AuthResponses.ResetToken>> verify(@Valid @RequestBody MobileVerify body) {
        String logPrefix = LOG_PREFIX + "|verify";
        log.info("{}|START", logPrefix);
        var result = service.verify(body.requestId(), body.otp());
        log.info("{}|END", logPrefix);
        return success(result);
    }

    @PostMapping("/reset")
    @Operation(operationId = "mobileRecoveryReset")
    public ResponseEntity<ResponseJson<Void>> reset(@Valid @RequestBody AuthRequests.Reset body) {
        String logPrefix = LOG_PREFIX + "|reset";
        log.info("{}|START", logPrefix);
        service.reset(body);
        log.info("{}|END", logPrefix);
        return success(null);
    }

    private static <T> ResponseEntity<ResponseJson<T>> success(T data) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ResponseJson.of(ApiCode.SUCCESSFUL, ApiCode.SUCCESSFUL.getDefaultDesc(), data));
    }
}
