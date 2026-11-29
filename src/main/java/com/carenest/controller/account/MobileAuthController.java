package com.carenest.controller.account;

import com.carenest.dto.account.MobileAuthRequests;
import com.carenest.dto.account.MobileAuthResponses;
import com.carenest.service.account.MobileAuthService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.ResponseJson;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/mobile/auth")
@PreAuthorize("permitAll()")
@SecurityRequirements
@RequiredArgsConstructor
@Slf4j
public class MobileAuthController {
    private static final String LOG_PREFIX = "[MobileAuthController]";
    private final MobileAuthService service;

    @PostMapping("/login")
    @Operation(operationId = "mobileAuthLogin")
    @ApiResponse(responseCode = "200", description = "Mobile session issued")
    @ApiResponse(responseCode = "428", description = "Verified temporary password requires first-login setup")
    public ResponseEntity<ResponseJson<MobileAuthResponses.Session>> login(
            @Valid @RequestBody MobileAuthRequests.Login request) {
        String logPrefix = LOG_PREFIX + "|login";
        log.info("{}|START", logPrefix);
        var result = service.login(request);
        log.info("{}|END", logPrefix);
        return response(
                result.passwordChangeRequired() ? ApiCode.PASSWORD_CHANGE_REQUIRED : ApiCode.SUCCESSFUL, result);
    }

    @PostMapping("/refresh")
    @Operation(operationId = "mobileAuthRefresh")
    public ResponseEntity<ResponseJson<MobileAuthResponses.Session>> refresh(
            @Valid @RequestBody MobileAuthRequests.Refresh request) {
        String logPrefix = LOG_PREFIX + "|refresh";
        log.info("{}|START", logPrefix);
        var result = service.refresh(request);
        log.info("{}|END", logPrefix);
        return response(ApiCode.SUCCESSFUL, result);
    }

    @PostMapping("/logout")
    @Operation(operationId = "mobileAuthLogout")
    public ResponseEntity<ResponseJson<Void>> logout(@Valid @RequestBody MobileAuthRequests.Refresh request) {
        String logPrefix = LOG_PREFIX + "|logout";
        log.info("{}|START", logPrefix);
        service.logout(request);
        log.info("{}|END", logPrefix);
        return response(ApiCode.SUCCESSFUL, null);
    }

    @PostMapping("/password/setup")
    @Operation(operationId = "mobileAuthSetupPassword")
    public ResponseEntity<ResponseJson<Void>> setup(@Valid @RequestBody MobileAuthRequests.Setup request) {
        String logPrefix = LOG_PREFIX + "|setup";
        log.info("{}|START", logPrefix);
        service.setup(request);
        log.info("{}|END", logPrefix);
        return response(ApiCode.SUCCESSFUL, null);
    }

    private static <T> ResponseEntity<ResponseJson<T>> response(ApiCode code, T data) {
        return ResponseEntity.status(code.getHttpStatus())
                .cacheControl(CacheControl.noStore())
                .body(ResponseJson.of(code, code.getDefaultDesc(), data));
    }
}
