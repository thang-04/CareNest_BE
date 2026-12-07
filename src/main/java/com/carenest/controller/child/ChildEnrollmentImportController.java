package com.carenest.controller.child;

import com.carenest.dto.common.FieldErrorResponse;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.account.EnrollmentImportAccountService;
import com.carenest.service.child.ChildEnrollmentImportService.*;
import com.carenest.utils.ApiCode;
import com.carenest.utils.ResponseJson;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@Slf4j
@PreAuthorize("@permissionGuard.has('CHILD_ENROLL')")
public class ChildEnrollmentImportController {
    private static final String LOG_PREFIX = "[ChildEnrollmentImportController]";
    private final EnrollmentImportAccountService service;

    @PostMapping(value = "/children/enrollments/import/preview", consumes = "multipart/form-data")
    public ResponseEntity<ResponseJson<Preview>> preview(@RequestPart("file") MultipartFile file, CurrentUser actor) {
        String logPrefix = LOG_PREFIX + "|preview|userId=" + actor.userId();
        log.info("{}|START", logPrefix);
        Preview result = service.preview(actor, file);
        log.info("{}|END", logPrefix);
        return ResponseJson.toJsonWithData(ApiCode.SUCCESSFUL, "Enrollment import preview", result);
    }

    @PostMapping(value = "/children/enrollments/import", consumes = "multipart/form-data")
    public ResponseEntity<ResponseJson<ImportResult>> importRows(
            @RequestPart("file") MultipartFile file,
            @RequestPart("settings") WorkbookRequest settings,
            CurrentUser actor) {
        String logPrefix = LOG_PREFIX + "|importWorkbook|userId=" + actor.userId();
        log.info("{}|START", logPrefix);
        ImportResult result = service.importWorkbook(actor, file, settings);
        log.info("{}|END", logPrefix);
        return ResponseJson.toJsonWithData(ApiCode.CREATED, "Enrollment profiles imported", result);
    }

    @PostMapping(value = "/children/enrollments/import", consumes = "application/json")
    public ResponseEntity<ResponseJson<ImportResult>> importRows(
            @RequestBody ImportRequest request, CurrentUser actor) {
        throw GlobalException.withFieldErrors(
                ApiCode.INVALID_REQUEST_DATA,
                List.of(new FieldErrorResponse("file", "Gửi file .xlsx có ảnh trẻ và ảnh từng phụ huynh đã khai báo")));
    }
}
