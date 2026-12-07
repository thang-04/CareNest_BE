package com.carenest.service.child.impl;

import com.carenest.dto.child.*;
import com.carenest.dto.common.FieldErrorResponse;
import com.carenest.dto.common.ImageContent;
import com.carenest.exception.GlobalException;
import com.carenest.security.CurrentUser;
import com.carenest.service.child.ChildEnrollmentImportService;
import com.carenest.service.child.ChildIntakeService;
import com.carenest.service.child.ChildPhotoService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.DuplicateChildKind;
import java.text.Normalizer;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Slf4j
@RequiredArgsConstructor
public class ChildEnrollmentImportServiceImpl implements ChildEnrollmentImportService {
    private static final String LOG_PREFIX = "[ChildEnrollmentImportServiceImpl]";
    private final ChildIntakeService childIntakeService;
    private final Clock clock;
    private final ChildPhotoService photoService;

    private static final String MEAL_INVALID = "Báo ăn ghi Có hoặc Không";
    private static final String ZEROS_NOTE =
            "Đã thêm số 0 đầu cho SĐT/CCCD (Excel bỏ mất). Kiểm tra lại trước khi nhập.";

    private record Column(String key, String label, boolean required) {}

    private static final List<Column> COLUMNS = List.of(
            new Column("fullName", "Họ tên trẻ", true),
            new Column("dateOfBirth", "Ngày sinh (dd/mm/yyyy)", true),
            new Column("gender", "Giới tính (Nam/Nữ)", true),
            new Column("guardianName", "Họ tên phụ huynh", true),
            new Column("relation", "Quan hệ (Bố, Mẹ, Ông, Bà, Anh/chị, Người giám hộ)", true),
            new Column("phone", "Số điện thoại", true),
            new Column("guardianIdNumber", "Số CCCD phụ huynh", true),
            new Column("email", "Email", false),
            new Column("mealRegistered", "Báo ăn (Có/Không, để trống = Có)", false),
            new Column("allergies", "Dị ứng (để trống = chưa cung cấp, \"Không\" = không có)", false),
            new Column("diet", "Chế độ ăn (để trống = chưa cung cấp, \"Không\" = không có)", false),
            new Column("idNumber", "Số CCCD/mã định danh của trẻ", false),
            new Column("premature", "Sinh non (Có/Không)", true),
            new Column("gestationWeeks", "Tuần thai khi sinh (20–42)", true),
            new Column("ethnicity", "Dân tộc", true),
            new Column("beneficiary", "Đối tượng", true),
            new Column("bloodType", "Nhóm máu", false),
            new Column("province", "Nơi ở - Tỉnh/thành", true),
            new Column("ward", "Nơi ở - Phường/xã", true),
            new Column("street", "Nơi ở - Số nhà/thôn/xóm", true),
            new Column("selfHistory", "Tiền sử bản thân (\"Không\" hoặc tên bệnh)", true),
            new Column("familyHistory", "Tiền sử gia đình (\"Không\" hoặc tên bệnh)", true),
            new Column("tbContact", "Tiếp xúc người bệnh lao (Có/Không)", true),
            new Column("tbContactDate", "Ngày tiếp xúc người bệnh lao gần nhất (dd/mm/yyyy)", false),
            new Column("accountRecipientIdNumber", "CCCD phụ huynh nhận tài khoản", false),
            new Column("guardianName2", "Họ tên phụ huynh 2", false),
            new Column("relation2", "Quan hệ phụ huynh 2", false),
            new Column("phone2", "Số điện thoại phụ huynh 2", false),
            new Column("guardianIdNumber2", "Số CCCD phụ huynh 2", false),
            new Column("email2", "Email phụ huynh 2", false),
            new Column("guardianName3", "Họ tên phụ huynh 3", false),
            new Column("relation3", "Quan hệ phụ huynh 3", false),
            new Column("phone3", "Số điện thoại phụ huynh 3", false),
            new Column("guardianIdNumber3", "Số CCCD phụ huynh 3", false),
            new Column("email3", "Email phụ huynh 3", false),
            new Column("childPhoto", "Ảnh trẻ", false),
            new Column("photo1", "Ảnh phụ huynh 1", false),
            new Column("photo2", "Ảnh phụ huynh 2", false),
            new Column("photo3", "Ảnh phụ huynh 3", false));

    @Override
    public Preview preview(CurrentUser actor, MultipartFile file) {
        return preview(actor, file, Map.of());
    }

    @Override
    public Preview preview(CurrentUser actor, MultipartFile file, Map<Integer, String> recipients) {
        String logPrefix = LOG_PREFIX + "|preview|userId=" + actor.userId();
        log.info("{}|START", logPrefix);
        try {
            List<EnrollmentTableReader.SheetRow> table;
            try {
                table = EnrollmentTableReader.readRows(file);
            } catch (Exception ex) {
                throw invalid(
                        "file",
                        "Không đọc được file. Dùng CSV UTF-8, XLS hoặc XLSX theo mẫu, tối đa 10 MB và 500 trẻ.");
            }
            if (table.size() < 2) throw invalid("file", "File không có dữ liệu");
            List<String> keys = table.getFirst().cells().stream()
                    .map(ChildEnrollmentImportServiceImpl::headerKey)
                    .toList();
            List<String> missing = COLUMNS.stream()
                    .filter(c -> c.required() && !keys.contains(c.key()))
                    .map(Column::label)
                    .toList();
            if (!missing.isEmpty()) throw invalid("file", "Thiếu cột: " + String.join(", ", missing));
            List<PreviewRow> result = new ArrayList<>();
            EnrollmentBatchValidator batch = new EnrollmentBatchValidator();
            for (int i = 1; i < table.size(); i++) {
                var row = table.get(i);
                Map<String, String> raw = new HashMap<>();
                for (int c = 0; c < keys.size(); c++)
                    if (keys.get(c) != null)
                        raw.put(
                                keys.get(c),
                                c < row.cells().size() ? row.cells().get(c).trim() : "");
                boolean zerosAdded = restoreZeros(raw);
                if (recipients.containsKey(row.number()))
                    raw.put("accountRecipientIdNumber", recipients.get(row.number()));
                EnrollChildRequest payload = payload(raw);
                var validation = EnrollmentFormValidator.validate(payload, LocalDate.now(clock));
                List<String> errors = new ArrayList<>();
                var portraits = pictures(row, keys, raw, errors);
                String selectionError = null;
                for (var error : validation.errors()) {
                    if ("accountRecipient".equals(error.field())) selectionError = error.message();
                    else errors.add(error.message());
                }
                // CHD-13: ô Báo ăn chỉ nhận Có/Không (hoặc để trống)
                if (invalidMeal(raw.get("mealRegistered"))) errors.add(MEAL_INVALID);
                batch.collectErrors(payload, errors);
                var duplicate = childIntakeService.checkDuplicate(
                        actor,
                        payload.child().fullName(),
                        payload.child().dateOfBirth(),
                        payload.child().guardians().stream()
                                .map(GuardianInput::idNumber)
                                .toList(),
                        null);
                // CP-13: trùng hồ sơ ở mọi trạng thái đều là dòng lỗi; trẻ đã nghỉ phải mở lại hồ sơ cũ.
                List<String> notes = new ArrayList<>();
                if (zerosAdded) notes.add(ZEROS_NOTE);
                // CHD-13: trẻ không báo ăn thì bỏ qua dị ứng và chế độ ăn trong file
                if (Boolean.FALSE.equals(mealFlag(raw.get("mealRegistered")))
                        && (!raw.getOrDefault("allergies", "").isBlank()
                                || !raw.getOrDefault("diet", "").isBlank()))
                    notes.add("Không báo ăn: bỏ qua cột Dị ứng, Chế độ ăn");
                if (duplicate != null && duplicate.kind() == DuplicateChildKind.LEFT) {
                    errors.add("Trẻ từng học ở trường ("
                            + (duplicate.code() == null ? "" : "hồ sơ cũ " + duplicate.code() + ", ")
                            + "đã nghỉ học): mở lại hồ sơ cũ ở Tiếp nhận trẻ, không nhập mới.");
                } else if (duplicate != null) {
                    errors.add("Trẻ đã có hồ sơ trong hệ thống (trùng họ tên, ngày sinh và phụ huynh)");
                }
                result.add(new PreviewRow(
                        row.number(),
                        raw,
                        payload,
                        errors.stream().distinct().toList(),
                        selectionError,
                        List.copyOf(notes),
                        portraits));
            }
            log.info("{}|rows={}|END", logPrefix, result.size());
            return new Preview(true, file.getOriginalFilename(), result);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    @Override
    @Transactional
    public ImportResult importRows(CurrentUser actor, ImportRequest request) {
        return importPrepared(actor, request, List.of());
    }

    @Override
    @Transactional
    public ImportResult importPrepared(CurrentUser actor, ImportRequest request, List<EnrollmentPhotos> portraits) {
        String logPrefix = LOG_PREFIX + "|importRows|userId=" + actor.userId();
        log.info("{}|START", logPrefix);
        try {
            if (request == null
                    || request.rows() == null
                    || request.rows().isEmpty()
                    || request.rows().size() > 500) throw invalid("file", "Mỗi lần nhập từ 1 đến 500 trẻ");
            List<EnrollChildRequest> scopedRows = new ArrayList<>();
            for (EnrollChildRequest row : request.rows()) {
                if (row == null) {
                    scopedRows.add(null);
                    continue;
                }
                // CHD-11: chuyển năm đích + ngày vào học; năm sau chưa tới ngày chuẩn bị ⇒ 2412 cả lô
                EnrollChildRequest scoped = new EnrollChildRequest(
                        row.child(),
                        row.declaration(),
                        null,
                        request.campusId(),
                        request.schoolYearId(),
                        request.startDate());
                scopedRows.add(scoped);
            }
            List<EnrollmentDraft> drafts = childIntakeService.prepareEnrollments(actor, scopedRows);
            List<Long> idsCreated = new ArrayList<>(drafts.size());
            for (var draft : drafts) {
                Long id = childIntakeService.createEnrolledChild(actor, draft, Map.of());
                if (!portraits.isEmpty()) {
                    var photos = portraits.get(idsCreated.size());
                    if (photos.child() != null || !photos.guardians().isEmpty())
                        photoService.attachToEnrollment(id, photos);
                }
                idsCreated.add(id);
            }
            log.info("{}|created={}|END", logPrefix, idsCreated.size());
            return new ImportResult(idsCreated.size(), idsCreated);
        } catch (RuntimeException ex) {
            log.warn("{}|ERROR|type={}", logPrefix, ex.getClass().getSimpleName());
            throw ex;
        }
    }

    private EnrollmentPhotos pictures(
            EnrollmentTableReader.SheetRow row, List<String> keys, Map<String, String> raw, List<String> errors) {
        ImageContent child = null;
        Map<Integer, ImageContent> guardians = new HashMap<>();
        for (var entry : row.pictures().entrySet()) {
            int col = entry.getKey();
            if (col >= keys.size() || !photoColumn(keys.get(col)))
                errors.add("Ảnh ở cột " + (col + 1) + " cần đặt vào cột ảnh của đúng người");
        }
        for (int slot = 0; slot <= 3; slot++) {
            String suffix = slot <= 1 ? "" : String.valueOf(slot);
            if (slot > 1 && !hasGuardian(raw, suffix)) continue;
            String key = slot == 0 ? "childPhoto" : "photo" + slot;
            int column = keys.indexOf(key);
            if (!row.pictures().containsKey(column) && raw.getOrDefault(key, "").isBlank()) {
                errors.add(slot == 0 ? "Thiếu ảnh trẻ" : "Thiếu ảnh phụ huynh " + slot);
            }
        }
        for (int col = 0; col < keys.size(); col++) {
            String key = keys.get(col);
            if (!photoColumn(key)) continue;
            boolean isChild = key.equals("childPhoto");
            int slot = isChild ? 0 : Integer.parseInt(key.substring(5));
            String label = isChild ? "Ảnh trẻ" : "Ảnh phụ huynh " + slot;
            if (col < row.cells().size() && !row.cells().get(col).isBlank())
                errors.add(label + ": chèn ảnh từ thiết bị vào ô thay cho đường dẫn hoặc văn bản");
            var images = row.pictures().getOrDefault(col, List.of());
            if (images.isEmpty()) continue;
            if (images.size() != 1 || Collections.frequency(keys, key) != 1) {
                errors.add(label + ": mỗi người chỉ có một ô và một ảnh");
                continue;
            }
            String suffix = slot <= 1 ? "" : String.valueOf(slot);
            if (!isChild && raw.getOrDefault("guardianName" + suffix, "").isBlank()) {
                errors.add(label + ": thiếu thông tin phụ huynh tương ứng");
                continue;
            }
            try {
                var photo = photoService.validatePortrait(images.getFirst(), key);
                if (isChild) child = photo;
                else {
                    // Phụ huynh 3 có thể xuất hiện khi nhóm cột phụ huynh 2 để trống.
                    int index = slot - 1;
                    if (slot == 3 && !hasGuardian(raw, "2")) index--;
                    guardians.put(index, photo);
                }
            } catch (GlobalException ex) {
                ex.getFieldErrors().forEach(err -> errors.add(label + ": " + err.message()));
            }
        }
        return new EnrollmentPhotos(child, guardians);
    }

    private static boolean photoColumn(String key) {
        return "childPhoto".equals(key) || (key != null && key.matches("photo[1-3]"));
    }

    private static boolean hasGuardian(Map<String, String> raw, String suffix) {
        return List.of("guardianName", "relation", "phone", "guardianIdNumber", "email").stream()
                .anyMatch(k -> !raw.getOrDefault(k + suffix, "").isBlank());
    }

    private static GlobalException invalid(String field, String message) {
        return GlobalException.withFieldErrors(
                ApiCode.INVALID_REQUEST_DATA, List.of(new FieldErrorResponse(field, message)));
    }

    private static String normalized(String value) {
        return Normalizer.normalize(Objects.toString(value, ""), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    private static String headerKey(String value) {
        String header = normalized(value);
        return COLUMNS.stream()
                .filter(c -> header.equals(normalized(c.label()))
                        || header.equals(normalized(c.label().split(" \\(")[0]))
                        || header.startsWith(normalized(c.label().split(" \\(")[0]) + " ("))
                .map(Column::key)
                .findFirst()
                .orElse(null);
    }

    private static String date(String value) {
        if (value == null || value.isBlank()) return "";
        if (value.matches("[0-9]{5}(\\.[0-9]+)?"))
            return LocalDate.of(1899, 12, 30)
                    .plusDays((long) Double.parseDouble(value))
                    .toString();
        try {
            return LocalDate.parse(value, DateTimeFormatter.ofPattern("d/M/uuuu"))
                    .toString();
        } catch (RuntimeException ex) {
            return value;
        }
    }

    private static String yesNo(String value) {
        return switch (normalized(value)) {
            case "co", "yes", "x" -> "YES";
            case "khong", "khong co", "no", "none" -> "NO";
            default -> Objects.toString(value, "");
        };
    }

    // CHD-13: Có ⇒ true, Không ⇒ false, trống hoặc giá trị lạ ⇒ null (coi như có báo ăn)
    private static Boolean mealFlag(String value) {
        return switch (yesNo(value)) {
            case "YES" -> Boolean.TRUE;
            case "NO" -> Boolean.FALSE;
            default -> null;
        };
    }

    private static boolean invalidMeal(String value) {
        return value != null && !value.isBlank() && mealFlag(value) == null;
    }

    private static DeclarationAnswerInput answer(String value) {
        String state = value == null || value.isBlank()
                ? "NOT_PROVIDED"
                : "NO".equals(yesNo(value)) ? "NONE_REPORTED" : "REPORTED";
        return new DeclarationAnswerInput(state, "REPORTED".equals(state) && !"YES".equals(yesNo(value)) ? value : "");
    }

    private static String relation(String value) {
        return switch (normalized(value).replaceAll("[^a-z]", "")) {
            case "bo" -> "FATHER";
            case "me" -> "MOTHER";
            case "ong" -> "GRANDFATHER";
            case "ba" -> "GRANDMOTHER";
            case "anhchi" -> "SIBLING";
            case "nguoigiamho" -> "GUARDIAN";
            default -> value;
        };
    }

    // CHD-01: Excel bỏ số 0 đầu của SĐT/CCCD lưu dạng số; bù lại trên giá trị thô, trả true nếu có đổi
    private static boolean restoreZeros(Map<String, String> raw) {
        boolean changed = false;
        for (String key : List.of(
                "phone",
                "phone2",
                "phone3",
                "guardianIdNumber",
                "guardianIdNumber2",
                "guardianIdNumber3",
                "idNumber",
                "accountRecipientIdNumber")) {
            String value = raw.get(key);
            if (value == null) continue;
            String compact = value.replaceAll("\\s", "");
            var fixed = key.startsWith("phone") ? ExcelZeroFix.phone(compact) : ExcelZeroFix.citizenId(compact);
            if (fixed.isPresent()) {
                raw.put(key, fixed.get());
                changed = true;
            }
        }
        return changed;
    }

    private static EnrollChildRequest payload(Map<String, String> raw) {
        List<GuardianInput> guardians = new ArrayList<>();
        String selected = raw.getOrDefault("accountRecipientIdNumber", "").replaceAll("\\s", "");
        for (String suffix : List.of("", "2", "3")) {
            if (!suffix.isEmpty() && !hasGuardian(raw, suffix)) continue;
            String id = raw.getOrDefault("guardianIdNumber" + suffix, "");
            guardians.add(new GuardianInput(
                    raw.getOrDefault("guardianName" + suffix, ""),
                    relation(raw.getOrDefault("relation" + suffix, "")),
                    raw.getOrDefault("phone" + suffix, ""),
                    id,
                    raw.getOrDefault("email" + suffix, ""),
                    !selected.isBlank() && selected.equals(id.replaceAll("\\s", ""))));
        }
        Integer weeks = null;
        try {
            weeks = Integer.valueOf(raw.getOrDefault("gestationWeeks", ""));
        } catch (NumberFormatException ignored) {
        }
        ChildProfileInput profile = new ChildProfileInput(
                raw.get("idNumber"),
                yesNo(raw.get("premature")),
                weeks,
                raw.get("ethnicity"),
                raw.get("beneficiary"),
                raw.get("bloodType"),
                new ChildAddressInput(raw.get("province"), raw.get("ward"), raw.get("street")));
        // Trống ⇒ true; giá trị lạ ⇒ null (đã báo lỗi ở preview, các trường khác vẫn kiểm như thường)
        String mealCell = raw.get("mealRegistered");
        Boolean meal = mealCell == null || mealCell.isBlank() ? Boolean.TRUE : mealFlag(mealCell);
        boolean noMeal = Boolean.FALSE.equals(meal);
        DeclarationAnswerInput allergy = answer(noMeal ? null : raw.get("allergies"));
        DeclarationAnswerInput tb = answer(raw.get("tbContact"));
        HealthDeclarationInput declaration = new HealthDeclarationInput(
                new AllergiesInput(
                        allergy.state(),
                        "REPORTED".equals(allergy.state())
                                ? Arrays.stream(allergy.text().split("[;,/]"))
                                        .map(String::trim)
                                        .filter(s -> !s.isBlank())
                                        .toList()
                                : List.of()),
                answer(noMeal ? null : raw.get("diet")),
                answer(null),
                new MedicalHistoryInput(
                        answer(raw.get("selfHistory")),
                        answer(raw.get("familyHistory")),
                        new TbContactInput(tb.state(), date(raw.get("tbContactDate")))),
                meal);
        String gender =
                switch (normalized(raw.get("gender"))) {
                    case "nam", "m", "male" -> "MALE";
                    case "nu", "f", "female" -> "FEMALE";
                    default -> raw.get("gender");
                };
        return new EnrollChildRequest(
                new EnrollmentChildInput(raw.get("fullName"), date(raw.get("dateOfBirth")), gender, guardians, profile),
                declaration,
                null,
                null);
    }
}
