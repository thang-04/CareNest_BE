package com.carenest.controller.account;

import com.carenest.dto.account.GuardianPhoneChangeResponse;
import com.carenest.dto.account.ParentPhoneChangeInput;
import com.carenest.dto.account.ParentPhoneOption;
import com.carenest.security.CurrentUser;
import com.carenest.service.account.GuardianPhoneChangeService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.ResponseJson;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/parent/phone-change-requests")
@PreAuthorize("hasRole('PARENT')")
@RequiredArgsConstructor
public class ParentPhoneChangeController {
    private static final String LOG_PREFIX = "[ParentPhoneChangeController]";
    private final GuardianPhoneChangeService service;

    @GetMapping("/options")
    public ResponseEntity<ResponseJson<List<ParentPhoneOption>>> phoneChangeOptions(CurrentUser parent) {
        log.info("{}|phoneChangeOptions|userId={}|START", LOG_PREFIX, parent.userId());
        var options = service.parentOptions(parent);
        log.info("{}|phoneChangeOptions|userId={}|END", LOG_PREFIX, parent.userId());
        return ResponseJson.toJsonWithData(ApiCode.SUCCESSFUL, "Get phone change options success", options);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<ResponseJson<GuardianPhoneChangeResponse>> submitParentPhoneChange(
            CurrentUser parent, @Valid @RequestBody ParentPhoneChangeInput input) {
        log.info("{}|submitParentPhoneChange|userId={}|START", LOG_PREFIX, parent.userId());
        var request = service.requestFromParent(parent, input);
        log.info("{}|submitParentPhoneChange|requestId={}|END", LOG_PREFIX, request.id());
        return ResponseJson.toJsonWithData(ApiCode.CREATED, "Request guardian phone change success", request);
    }
}
