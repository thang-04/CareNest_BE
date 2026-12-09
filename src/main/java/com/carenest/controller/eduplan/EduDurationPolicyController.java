package com.carenest.controller.eduplan;

import com.carenest.dto.eduplan.EduDurationPolicyResponse;
import com.carenest.security.CurrentUser;
import com.carenest.utils.ApiCode;
import com.carenest.utils.ResponseJson;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/education-plans/duration-policy")
@Slf4j
public class EduDurationPolicyController {
    private static final String LOG_PREFIX = "[EduDurationPolicyController]";

    @GetMapping
    @PreAuthorize("hasAnyRole('PRINCIPAL', 'VICE_PRINCIPAL', 'TEACHER')")
    public ResponseEntity<ResponseJson<EduDurationPolicyResponse>> get(CurrentUser user) {
        String logPrefix = LOG_PREFIX + "|get|userId=" + user.userId();
        log.info("{}|START", logPrefix);
        var result = EduDurationPolicyResponse.fixed();
        log.info("{}|END", logPrefix);
        return ResponseJson.toJsonWithData(ApiCode.SUCCESSFUL, "Get education duration policy success", result);
    }
}
