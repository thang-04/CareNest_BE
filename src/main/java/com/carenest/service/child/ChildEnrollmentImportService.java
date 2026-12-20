package com.carenest.service.child;

import com.carenest.dto.child.EnrollChildRequest;
import com.carenest.dto.child.EnrollmentPhotos;
import com.carenest.security.CurrentUser;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;

public interface ChildEnrollmentImportService {
    Preview preview(CurrentUser actor, MultipartFile file);

    Preview preview(CurrentUser actor, MultipartFile file, Map<Integer, String> recipients);

    ImportResult importPrepared(CurrentUser actor, ImportRequest request, List<EnrollmentPhotos> portraits);

    ImportResult importRows(CurrentUser actor, ImportRequest request);

    record Preview(boolean supported, String fileName, List<PreviewRow> rows) {}

    record PreviewRow(
            int rowNo,
            Map<String, String> raw,
            EnrollChildRequest payload,
            List<String> errors,
            String selectionError,
            List<String> notes,
            @JsonIgnore EnrollmentPhotos portraits) {
        public PreviewRow(
                int rowNo,
                Map<String, String> raw,
                EnrollChildRequest payload,
                List<String> errors,
                String selectionError,
                List<String> notes) {
            this(rowNo, raw, payload, errors, selectionError, notes, new EnrollmentPhotos(null, Map.of()));
        }

        @JsonProperty("photos")
        public Map<String, String> photos() {
            return portraits.previews();
        }
    }

    record WorkbookRequest(Map<Integer, String> recipients, Long campusId, Long schoolYearId, LocalDate startDate) {}

    /** CHD-11: schoolYearId/startDate để trống = nhập vào năm hiện hành như cũ. */
    record ImportRequest(List<EnrollChildRequest> rows, Long campusId, Long schoolYearId, LocalDate startDate) {
        public ImportRequest(List<EnrollChildRequest> rows, Long campusId) {
            this(rows, campusId, null, null);
        }
    }

    record ImportResult(int created, List<Long> ids) {}
}
