# Module — education-plan

- Tiền chốt 19/12/2026 (EDU-20, EDU-95, EDU-113, AI-04) — Giáo viên tự soạn tuần và chọn mục tiêu. Khi soạn ngày, tự lấy hoạt động và mục tiêu từ tuần thay nút Lấy từ kế hoạch tuần, giữ nội dung đã nhập, bỏ qua ngày nghỉ. AI soạn giáo án chỉ cho ngày đang mở, chọn cả ngày hoặc từng hoạt động, có chế độ bổ sung ô thiếu. Dùng nhóm tuổi, chủ đề, nhánh, hoạt động và mục tiêu đã chọn, nội dung giáo dục, hoạt động các ngày khác và tài liệu mẫu. Chọn mức chi tiết, tình hình chung của trẻ và yêu cầu thêm tùy chọn, không ghi thông tin nhận dạng trẻ. Chỉ người soạn của lớp được gọi, che tên trẻ trước khi gửi AI. Xem tiến độ, hủy, xem trước mục đích, chuẩn bị, tên bước, hoạt động của cô và trẻ. Giữ/bỏ từng phần hoặc tất cả, viết lại từng hoạt động. Không tự ghi đè nội dung giáo viên, không tự lưu hoặc gửi duyệt. Giữ Dùng lại bài đã soạn và soạn tay khi AI lỗi.

## Tên lĩnh vực và lịch lấy từ kế hoạch có sẵn (14/12/2026)

- EDU-11 — **Tiền chốt 14/12/2026.** Màn xem và bản in của hồ sơ đã ban hành phải dùng tên lĩnh vực tại thời điểm ban hành của từng phiên bản. Đổi tên trong cấu hình sau đó không được đổi tên trên các bản đã ban hành. **Bổ sung (Tiền 14/12/2026, CF-05).** Tên hiển thị của lĩnh vực chỉ đổi được trong thời gian chuẩn bị năm học (có năm học chưa mở và đã tới ngày mở chuẩn bị, CFG-YR-05). Ngoài thời gian đó BE từ chối (HTTP 409, mã 7421), kể cả khôi phục mặc định. Hồ sơ đã ban hành vẫn giữ tên tại thời điểm ban hành.
- EDU-43 — **Tiền chốt 14/12/2026.** Khi lấy chủ đề hoặc đợt nghỉ khác năm từ kế hoạch có sẵn, giữ ngày gốc. Đánh dấu ngày lệch và gợi ý dời lịch để người dùng chọn áp dụng hoặc tự sửa. Với chủ đề, gợi ý theo tuần từ thứ Hai đến thứ Sáu. Không tự đổi ngày khi lấy dữ liệu.
- EDU-46 — **Tiền chốt 14/12/2026.** Khi nhập file Word khác năm, giữ ngày gốc của chủ đề và đợt nghỉ. Chỉ dời theo chênh lệch năm khi người dùng áp dụng gợi ý, không tự căn thứ.

> **Tiền chốt 23/11/2026 (EDU-107):** Các trang Kế hoạch giáo dục dùng chung bộ chọn năm trên Web và lọc dữ liệu theo ID năm học, gồm cả Kho học liệu. Cấu hình kế hoạch và Nguồn chương trình của Bộ dùng dữ liệu chung. Các thao tác chủ động lấy nguồn năm khác áp dụng điều kiện đã chốt của từng nghiệp vụ.

> **Quyết định mới user 10/11/2026 — EDU-72:** Bỏ thao tác lập kế hoạch tổ lần đầu. Khi kế hoạch năm được ban hành, hệ thống tự tạo một TEAM DRAFT cùng năm học/nhóm tuổi, gắn phiên bản năm đã ban hành mới nhất và giao tổ trưởng duy nhất đang phụ trách tuổi đó soạn. User làm rõ “chỉ có một tổ trưởng của một nhóm tuổi, gửi cho người đó soạn”. Quyết định này thay phần “không tự lập tổ/giữ nút lập tổ/chọn nguồn thủ công” ở EDU-62 và tài liệu09/11; các quy tắc giữ nội dung đang soạn, rà soát và giữ tổ ban hành cũ làm nguồn lớp vẫn áp dụng. Đây là chỉ đạo user, không suy là xác nhận mới từ giáo viên trường.


> **Quyết định user10/11/2026 — duyệt hồ sơ lớp:** Theo chuỗi HT cấu hình, không bắt buộc có bước TT; chỉ PHT duyệt cũng hợp lệ. Giữ cấp trên duyệt cấp dưới, chống tự duyệt, phạm vi phân công và REVIEW cấm sửa. Quyết định này thay yêu cầu TT bắt buộc trước PHT/HT trong tài liệu09/11; chưa phải bằng chứng triển khai/nghiệm thu.

## Mốc nghiệp vụ hiện hành — ghi nhận09/11/2026

[12 câu trả lời đã chốt](../business/education-plan-confirmation-2026-11-09.md): user xác nhận đã được giáo viên phía trường xác nhận; chưa cung cấp tên/ngày xác nhận trực tiếp. Tài liệu mô tả nghiệp vụ đích, không dùng mức CONFIRMED để suy delivery. Ưu tiên phần này và [flow hiện hành](../business/flows/education-plan.md) khi đọc các delta/lịch sử cũ bên dưới.

- Năm → tổ → nhánh lớp → kế hoạch chủ đề → tuần/ngày → đánh giá. Tổ theo nhóm tuổi, dùng chung hai điểm trường; mỗi loại/năm/tuổi một chuỗi, tối đa một bản nháp/chờ.
- Năm biên soạn cây; tổ chọn một annual APPROVED hiện hành cùng năm/tuổi và tick từng nội dung. Theo EDU-65 PROPOSED (user trực tiếp 09/11), tổ trưởng được thêm/sửa nội dung riêng của tổ, không sửa nguồn năm; GV thấy nội dung tổ theo phạm vi và trạng thái hiện hành. Lập tổ vào form trực tiếp, nhập tên riêng; không tự lập tổ lần đầu.
- EDU-66 CONFIRMED + EDU-52 (Tiền 10/11/2026): khi gửi năm mọi chủ đề và mẫu nhánh đã khai báo phải đủ ngày bắt đầu/kết thúc; nháp vẫn có thể thiếu ngày. Mọi điều kiện bắt buộc khi ban hành chặn ngay từ bước gửi: `EduYearPlanServiceImpl.requireReadyToIssue` (= `validateForPublication` + `requireReadyForReview` + `requireThemeDates`) chạy ở cả `submitYearPlan` và `issueYearPlan`.
- Theo EDU-67/68 PROPOSED (user trực tiếp 09/11), xung đột sửa nội dung năm/tổ giữ bản tổ và báo rà soát; phiên bản năm điều chỉnh chụp cấu hình thời lượng hiện tại, snapshot mất chỉ khôi phục khi có bằng chứng và giữ trạng thái.
- EDU-62 (Tiền 28–29/11/2026): Web tô đỏ từ ô Nội dung qua các ô Chủ đề. Nút ✓ trên dòng đỏ hoặc đổi tick ở dòng/cột cần rà soát gọi ngay `PUT /education-plans/goals/{id}` với bản đã lưu, thay riêng ô tick vừa đổi (nếu có) và gửi `reviewedSourceItemIds`. BE kiểm tra phiên bản, quyền và liên kết với nguồn hiện hành trong giao dịch lưu, chỉ bỏ đánh dấu mục hợp lệ. Mục chưa thao tác hoặc còn liên kết không hợp lệ vẫn hiện đỏ và chặn gửi. Chỉnh sửa khác tiếp tục lưu tay theo EDU-22. Giữ endpoint xác nhận riêng cho client cũ.
- Theo EDU-69/70 PROPOSED (user trực tiếp 09/11), kiểm 9 chủ đề/nội dung/tick khi gửi; duyệt theo thứ bậc cố định, một người được chỉ định soạn, bỏ hẳn trạng thái/nhãn Đang sửa, lease 90 giây và heartbeat 20 giây khỏi luồng nghiệp vụ và UI; vẫn giữ revision/chống ghi đè. Các mô tả lease cũ bên dưới phản ánh lịch sử hoặc source hiện tại, không phải nghiệp vụ đích; chưa chứng minh đã gỡ khỏi code.
- EDU-120 (CONFIRMED, Tiền 30/11/2026). Kiểm tra khi gửi hoặc ban hành bổ sung nhóm kết quả mong đợi thiếu mục tiêu ở kế hoạch năm học và chủ đề chưa có nội dung được tích ở kế hoạch tổ. Chỉ tính mục tiêu và nội dung có chữ. Lỗi nêu nhóm hoặc chủ đề cần sửa. Lưu nháp vẫn được.
- Theo EDU-71 PROPOSED (user trực tiếp 09/11), hồ sơ mất giới hạn hoặc chưa phân biệt được legacy thật phải bị chặn gửi và báo kiểm tra; chỉ khôi phục khi có bằng chứng, giữ trạng thái. Legacy thật được xác nhận giữ ngoại lệ thời lượng cũ và vẫn kiểm đủ ngày.
- Theo EDU-70, PHT soạn năm → chỉ HT duyệt; TT soạn năm hoặc tổ → PHT hoặc HT duyệt; GV soạn kế hoạch giáo dục ngày lớp → chuỗi theo cấu hình HT, không bắt buộc bước TT; chỉ PHT duyệt cũng hợp lệ (user10/11). HT phân công một người soạn theo phạm vi; không tự duyệt hoặc cấp dưới duyệt cấp trên. REVIEW cấm sửa, cuối chuỗi ban hành; không dùng lease. Phần HT cấu hình chuỗi tùy ý và TT duyệt năm/tổ trong quyết định lịch sử đã được EDU-70 thay thế.
- Năm mới ban hành tự chuyển nguồn tổ nháp/chờ (giữ phần nhập, chờ về nháp); tổ đã ban hành có bản cập nhật nháp, giữ bản ban hành cũ cho lớp tới khi cập nhật duyệt. Đỏ phần đổi/xóa/liên kết ảnh hưởng; mục mới riêng để phân bổ, chủ đề kết thúc không đỏ; baseline là nguồn tổ dùng trước chuyển.
- Theo EDU-116 (Tiền 28–29/11/2026), chỉ người tạo phiên bản điều chỉnh kế hoạch tổ được xóa phiên bản đó khi đang Nháp hoặc Trả lại. Bản nháp đầu tiên và bản điều chỉnh do hệ thống tự mở theo EDU-62 không được xóa. Bản điều chỉnh do tổ trưởng tự tạo cũng bị khóa xóa ngay khi nhận nguồn năm học mới. Bản đã ban hành trước đó vẫn có hiệu lực. Chỉ kế hoạch năm học hiển thị bảng phiên bản, kế hoạch tổ lưu lịch sử nội bộ.
- Mẫu nhánh tùy chọn nhưng gửi phải phủ mọi tuần học bằng nhánh có tên; nhánh nhiều tuần có đủ giáo án từng tuần. Năm nhập file luôn thay toàn bộ, cảnh báo khi đang có nội dung (Tiền 16/12/2026), preview/xác nhận nháp/lưu tay; tổ không nhập file sửa cây.

## Trạng thái triển khai tách khỏi mức xác nhận

| Phần | Source hiện thấy | Phần chưa kiểm chứng/còn thiếu |
|---|---|---|
| Hai cấp SCHOOL_YEAR/TEAM, kế thừa readonly/tick, policy ba trạng thái, lease/revision | Có BE/FE | Không suy toàn feature012 đã nghiệm thu; còn gap nguồn lớp/quyền preview/cổng duyệt |
| Mẫu nhánh, duration snapshot, lịch lớp v2 | Có source | Chi tiết nghiệm thu xem quickstart012, không dùng mô tả “chưa code” lịch sử để phủ nhận source |
| Giáo án duyệt → đánh giá trẻ/lineage | Có EduLessonQueryService và consumer observation | Chưa smoke runtime trong lượt tài liệu |
| Nhãn chờ duyệt đúng loại/tên và ẩn phiên bản tổ | Còn gap FE | Theo EDU-62/spec015 |
| Tự chuyển nguồn/tạo bản cập nhật/rà soát tổ | Chưa đủ luồng | Theo EDU-62/spec015, giữ bản cũ cho lớp |
| Hai bảng vật lý năm/tổ | Entity còn chung edu_year_plans, V96 local chuẩn bị | Chưa cutover/V97; không chạy migration lượt này |
| TT duyệt năm/tổ; nguồn hồ sơ lớp TEAM; preview annual; bất biến JSON nội dung lớp | Có gap tĩnh ở controller/service | Cần sửa/test BE theo biên bản, không đổi rule theo code |
| AI backend | Chưa hoàn tất | Mock/proposed không phải tích hợp thật |

## Delta và chi tiết kỹ thuật theo thời điểm

Lịch sử đặc tả trước bộ xác nhận09/11 — EDU-62, [feature015](../../specs/015-separate-year-team-plans/spec.md): chờ duyệt phải đúng tên/loại năm và tổ; chỉ năm hiện phiên bản, tổ giữ lịch sử nội bộ. Năm mới ban hành mới rà soát tổ, giữ bản tổ cũ cho lớp tới khi cập nhật được duyệt. Chỉ đạo cuối giữ nút lập tổ, vào trang soạn trực tiếp không modal, chọn một nguồn năm đã ban hành hiện hành cùng năm/tuổi và nhập tên riêng; list có tên tổ/nhóm tuổi/ngày gửi/người soạn/trạng thái. User yêu cầu tách bảng nghiệp vụ năm/tổ; source hiện vẫn chung `edu_year_plans`, xem [DB hiện tại/đích](../../specs/015-separate-year-team-plans/database-context.md). Đây là delta chưa hoàn tất source/cutover; V96 local chuẩn bị không là bằng chứng đã migrate; user09/11 đã chốt hai ca: tổ đang làm chuyển nguồn mới nhất giữ phần nhập, bản chờ về nháp/gửi lại; chủ đề đã kết thúc không đỏ. Spec sẵn sàng plan làn L, chưa có plan được duyệt. Không dùng phương án modal hoặc tự lập tổ đã bị user thay thế. Lỗi nhãn user báo được ghi [incident](../knowledge/incidents/BUG-261109-year-team-approval-identity.md), chưa xác minh nguyên nhân.

User 08/11/2026 yêu cầu cảnh báo thời lượng chủ đề và nhánh ngay khi nhập lịch, trước khi gửi duyệt; dùng giới hạn snapshot và giữ lưu nháp. [Incident](../knowledge/incidents/BUG-261108-duration-feedback-late.md).

Hiển thị trạng thái EDU-54 theo yêu cầu user 08/11/2026: hồ sơ đã gửi duyệt hiển thị “Chờ duyệt”; `REVIEW` và các mã chờ cũ được tính vào số chờ. Mã API và bước xử lý không đổi. [Incident](../knowledge/incidents/BUG-261108-education-review-label.md).

Audit nguồn Bộ 08/11/2026: [BUG-261108-ministry-source-split](../knowledge/incidents/BUG-261108-ministry-source-split.md) open — catalog cũ tách sai một câu có khoảng “5 - 7” và bỏ33 dấu hai chấm; [delta migration draft](../../specs/014-curriculum-cascade-suggestions/source-correction-plan.md) chờ duyệt. Chưa sửa dữ liệu runtime.

Thiết kế014 ngày08/11: [plan](../../specs/014-curriculum-cascade-suggestions/plan.md) draft dự kiến FE-only, BE catalog/provenance đủ dữ liệu, không migration/API/dependency;3increment modal→inline→E2E. Bug filter đã có bằng chứng lỗ hổng source Web (xem incident), chưa runtime/fixed. User đã cấp quyền sửa giáo dục FE014 ngày08/11/2026; user đã duyệt vòng implement→converge plan014; delta sửa catalog bằng migration có plan riêng chờ duyệt, không xin lại quyền FE.

Delta đặc tả 08/11/2026 — EDU-61: lọc cả nguồn/đích theo lĩnh vực → lĩnh vực con → kết quả mong đợi → mục tiêu; bỏ lựa chọn sai, giữ dữ liệu đã thêm; bấm ô mở gợi ý rồi gõ lọc; nội dung theo nhóm lấy từ mục tiêu mục D. Xem [feature014](../../specs/014-curriculum-cascade-suggestions/spec.md). Known pitfall user báo: [mục tiêu đích còn sau đổi bộ lọc](../knowledge/incidents/BUG-261108-curriculum-target-filter.md), chưa tái hiện/fix. Chỉ đặc tả, chưa sửa source.

Delta đặc tả08/11/2026 — EDU-60: năm chỉ xem từ quyền lập tổ khi đã ban hành; HT/PHT có phân công hiệu lực mọi nhóm tuổi, tổ trưởng/GV chỉ tuổi được giao (user làm rõ sau analyze). Giữ Q1=A về quyền soạn/duyệt năm độc lập, scope tuổi không mở trạng thái; source TEAM vẫn cùng năm/tuổi đích. Mục tiêu nguồn trong tổ hiển thị đủ, không cuộn riêng card; giữ nguồn readonly/tick. Xem [feature013](../../specs/013-published-year-plan-visibility/spec.md) và [plan013](../../specs/013-published-year-plan-visibility/plan.md). Đã triển khai source và nativeverify theo [quickstart013](../../specs/013-published-year-plan-visibility/quickstart.md); chưa restart/deploy API user hoặc live Keycloak E2E.

Feature: `eduplan` (`docs/architecture/PACKAGE_STRUCTURE.md`) · Status: đang code (mục tiêu năm học, cấu hình, tài liệu lớp xong BE, G94-226; AI chưa làm)

## Mục đích
Soạn/duyệt kế hoạch giáo dục theo chuỗi năm→tổ→lớp và nối nguồn giáo án đã duyệt với đánh giá trẻ. Năm biên soạn mục tiêu/nội dung và dự kiến chủ đề; tổ phân bổ từng nội dung bằng tick trên cây kế thừa; lớp triển khai lịch, hoạt động, tuần/ngày. Policy và trạng thái theo mốc hiện hành ở đầu card, không dùng luồng TT/PHT đồng soạn cũ.

Lập kế hoạch năm học lấy nhóm tuổi qua `GET /age-groups?schoolYearId=…`. API tạo kiểm tra nhóm tuổi theo cùng cấu hình. Kiểm tra lịch chủ đề lớn và đợt nghỉ theo EDU-23, EDU-39–41 và EDU-56 trong [BUSINESS_RULES](../business/BUSINESS_RULES.md#edu--kế-hoạch-giáo-dục-module-education-plan).

## Owns
- Kế hoạch năm: `EduYearPlan` (kèm khóa Đang sửa), `EduPlanSubDomain`, `EduPlanExpectedResult`, `EduPlanGoal`, `EduGoalContent`, `EduTheme`, `EduBreak`, `EduContentThemeTick`, lịch sử `EduPlanEvent`.
- Danh mục và cấu hình: `EduDomain`, `EduSettings` (chuỗi người ký, dòng hoạt động tuần).
- Tài liệu của lớp: `EduClassDoc`, một bảng cho chủ đề nhánh, kế hoạch chủ đề, giáo án tuần + 5 kế hoạch ngày. Khóa, trạng thái là cột thường có ràng buộc; nội dung, người duyệt, lịch sử là JSONB (bảng tuần đổi theo cấu hình dòng, luôn đọc cả tài liệu).

## KHÔNG owns
Năm học, nhóm tuổi, lớp, phân công (school-structure); tài khoản/role (identity-access); kết quả đánh giá trẻ theo MT (learning-observation — chỉ đọc giáo án đã duyệt của module này).

## Rules (ID)
EDU-01..28, EDU-39..43, EDU-46..64 (các ID có trong BUSINESS_RULES; lịch chủ đề, lấy chủ đề, nhập file mục tiêu/nhánh; `docs/business/BUSINESS_RULES.md`); EDU-29..38 (khảo sát team 27/10 từ `dev`, đổi số khi merge; EDU-31/32/35/38 SUPERSEDED theo code — xem flow); OBS-07, PAR-01 (EDU-37), AI-07, AUTH-03, AUTH-23. ADR-0020 (số cũ ADR-0017), ADR-0021, ADR-0018, ADR-0006, ADR-0003; phân quyền động: ADR-0017. ADR-0019 của `dev` (làm lại trên `dev`) lệch với việc đã merge nhánh này — chờ user chốt.

## Flows
`docs/business/flows/education-plan.md`. Sequence mục tiêu năm học SD-01..SD-10: `huong_dan_nghiep_vu/sequence/muc_tieu_nam_hoc_sequence.drawio` (ngoài repo).

## Phụ thuộc
- Dùng: school-structure (`SchoolStructureService`, `StaffAssignmentService`), identity-access (`AccountService.findFullNames`), `security/authorization`; AI qua `integration/` (khi làm gợi ý chủ đề nhánh, tiến trình giờ học). Không đọc repository của module khác.
- Được dùng bởi: learning-observation (đọc MT, hoạt động của giáo án đã duyệt — EDU-19).

## API & bảng
- EDU-117 (29/11/2026): `GET /classes/{classId}/teaching-activities?weekStart=` trả năm ngày từ thứ Hai cho giáo viên đang được phân công lớp. Dùng dữ liệu từ kế hoạch tuần và giáo án ngày đã ban hành (EDU-19), gồm hoạt động gõ tay không gắn mục tiêu.
- EDU-108 (23/11/2026): quyền theo mã trong enum `Permission` (module `education-plan`): `EDU_SCHOOL_YEAR_PLAN_EDIT/APPROVE`, `EDU_TEAM_PLAN_EDIT/APPROVE`, `EDU_SEMESTER_PACKAGE_EDIT/APPROVE`, `EDU_THEME_PLAN_EDIT/APPROVE`, `EDU_PLAN_CONFIG`; seed V190 vào `permission_grants`. `EduPlanAccessPolicy` bỏ map cứng `goals.*`/`plans.config`: soạn/duyệt cần đúng vai trò theo policy EDU-54 **và** mã của loại hồ sơ (khóa `schoolYear`/`year`/`branch`/`theme`); PHT có mã duyệt hồ sơ lớp duyệt mọi điểm trường; PHT không mã nào chỉ xem bản `APPROVED`. Tab HT `GET/PUT /permissions/edu-workflow` của EDU-108 **đã gỡ** (EDU-110 BR7.1, U2 24/11/2026): cấu hình soạn/duyệt chỉ ở ma trận vai trò. Đã bỏ `PUT /education-plans/workflow-policy` (APP không gọi); `GET` giữ nguyên.
- EDU-110 (24/11/2026, U1 BE): chuỗi soạn/duyệt **suy từ ma trận quyền**. HT (`PRINCIPAL`) có ô cho đúng 8 mã `EDU_*_EDIT/APPROVE` (dòng `permission_grants`, V193 nới CHECK), mã khác của HT vẫn cố định; 8 mã không có ngoại lệ theo người (ghi ⇒ 1120, ngoại lệ cũ bị bỏ qua). `PUT /role-permissions` (lưu nhiều vai trò, một transaction) và `PUT /role-permissions/{role}` cùng đường: đổi mã EDU ⇒ chỉ HT có phân công (7201), khóa `edu_settings`, kiểm BR1.1–1.5 trên ma trận sau khi áp (`EduWorkflowPolicyDeriver`; vi phạm ⇒ 7202 + `data.issues[{docType,rule,roles}]`), ghi ô tick + lịch sử rồi `EduWorkflowService.applyPolicy` (ghi policy khi khác, revision +1, `reconcilePending`). `GET /role-permissions/edu-workflow-issues` trả vi phạm hiện tại. Khởi động: `EduRoleMatrixMigrationRunner` (sau `EduWorkflowActivationConfig`) chuyển policy đang chạy sang ô tick một lần, dấu = lịch sử lý do `EDU-110 chuyển cấu hình`, không có HT hiệu lực ⇒ bỏ qua, lỗi chỉ log. Nối account ↔ eduplan qua interface `RoleMatrixWorkflowSync` (khai ở account, cài ở eduplan) để tránh vòng slice. HT soạn ⇒ chuỗi rỗng: `evaluate` không có bước chờ, `reconcilePending` không đụng hồ sơ đang chờ; HT ban hành thẳng bằng `POST /education-plans/goals/{planId}/principal-publish` (năm học/tổ) hoặc action `principal_publish` ở `/class-docs/{kind}/{docKey}/actions`, từ Nháp (qua kiểm tra gửi) hoặc hồ sơ đang Chờ duyệt theo chuỗi cũ (EDU-110 (10)); ghi lượt duyệt vai trò PRINCIPAL, bản chụp có ô Hiệu trưởng. API cũ `/permissions/edu-workflow` (controller, service, DTO, test) đã gỡ ở U2 (BR7.1); Web bỏ tab Soạn / duyệt và chuyển link cũ về `/school/roles`.
- Có: `GET/POST /education-plans/goals`, `GET/PUT/DELETE /education-plans/goals/{planId}`, `POST /education-plans/goals/{planId}/submit|issue|return|start-editing|finish-editing|editing-heartbeat`, `GET/PUT /education-plans/config` (cấu hình: lĩnh vực, người ký, dòng tuần, `lateReturnGraceDays` EDU-94 — hiện trạng trước spec 903: PUT cho HT, PHT, quyền `plans.config`; hạn tài liệu lớp trả thêm `graceTo` = ngày đầu quá hạn của lần gửi lại sau trả lại trễ) (`docs/api/openapi.yaml`).
- Có: `GET /education-plans/class-docs?schoolYearId=` (tài liệu + lớp + giáo viên/tổ trưởng trong phạm vi người xem), `PUT /education-plans/class-docs/{kind}/{docKey}` (giáo viên của lớp lưu; tạo mới nếu chưa có), `POST /education-plans/class-docs/{kind}/{docKey}/actions` (`submit|approve|reject` + `note`). `kind` = `branch|theme|week`; `docKey` do Web đặt theo lớp: `bp_<lớp>_<kế hoạch năm>`, `tp_<lớp>_<chủ đề>`, `wp_<lớp>_<thứ Hai>`, BE kiểm khớp.
- Có: `GET /education-plans/class-docs?view=OVERDUE&classId=&schoolYearId=` (Hiệu trưởng có phân công hiệu lực): mọi hồ sơ của một lớp, kể cả chưa ban hành đang quá hạn, **chỉ đọc** (`permissions` rỗng, không `creationCapabilities`); thiếu `classId` ⇒ 400. Web mở từ Kế hoạch quá hạn bằng `?overdue=1` (Tiền 26/11/2026). Kế hoạch năm/tổ dùng `GET /goals/{id}?view=OVERDUE`.
- Có: `POST /education-plans/goals/file-preview` (multipart `file`, EDU-46): đọc file bảng mục tiêu thành bản xem trước, không lưu — `EduGoalFileService(Impl)`, `GoalFileGrid` (.doc nhị phân qua POI HWPF; .docx/.xlsx/.doc HTML/CSV giữ bộ đọc JDK), `GoalFileTable` (diễn giải). .doc mã hóa/hỏng bị từ chối; fixture tổng hợp kiểm tương đương .docx, ô gộp, giới hạn file/dòng.
- ~~AI tên chủ đề nhánh (`/ai/branch-names`, `/ai/branch-names/rewrite`)~~ — **bỏ 25/11/2026** (Tiền: trang Dự kiến chủ đề - chủ đề nhánh không dùng AI). `/ai/lesson-steps` đã cài.
- Có: `POST /education-plans/class-docs/branch/file-preview` (EDU-47): giáo viên lớp preview file, kiểm kế hoạch đã ban hành/hiện hành và tài liệu sửa được; ghép tên vào teachingWeeks ở server, trả matches/warnings, không lưu. `BranchFileTable` dùng cùng `GoalFileGrid` (POI cho .doc); không nhận lịch/người ký file. Web chỉ áp key khớp sau xác nhận, giữ ghi chú/key khác và bỏ pending AI ở key thay; hai nút luôn hiện, khóa kèm lý do theo quyền/trạng thái, giữ chuỗi EDU-18.
- AI (EDU-95; EDU-96 khung Kiểm tra đã bỏ 07/12/2026, `EduAiController` + `EduAiService(Impl)`, qua `AiGateway` tác vụ `EDU_PLAN` — chuỗi groq → gemini (Tiền 08/12/2026: Groq lỗi/hết lượt 429 thì chuyển Gemini), cả `EDU_MATCH`, `PUBLIC_CATALOG`, deadline `AI_EDU_PLAN_DEADLINE` mặc định 30s; không ghi DB): `POST /education-plans/ai/branch-names`, `/ai/branch-names/rewrite`, `/ai/lesson-steps`, `/ai/activities` (GVCN); (Sửa theo yêu cầu ở giáo án ngày đã bỏ 08/12/2026); `/ai/lesson-steps` nhận `classId` + `request` tùy chọn (che tên trẻ). Server loại MT, loại giờ, tuần, ô không có trong yêu cầu. Gửi hồ sơ còn ngày có `aiSteps` ⇒ 7411 `AI_DRAFT_PENDING`. AI tắt/lỗi ⇒ 8001/8002.
- AI gom nội dung vào chủ đề (EDU-103, đã làm 22/11/2026): `POST /education-plans/ai/team-plans/{planId}/theme-content-map` — body `{themes:[{themeId, request≤500}]}`, BE tự đọc chủ đề/tên nhánh/nội dung qua `getYearPlan`; chỉ kế hoạch TEAM và `canAssignContents` (khác ⇒ 7005, không gọi AI). Tác vụ `EDU_MATCH` (gemini → groq, `PUBLIC_CATALOG`, deadline `AI_EDU_MATCH_DEADLINE` mặc định 60s, 0 vòng sửa), mỗi lĩnh vực một lần gọi song song (virtual threads); lọc chống bịa (`contentId` đúng lĩnh vực, `themeId` của kế hoạch, bỏ trùng, `from` có nguyên văn trong yêu cầu/tên chủ đề/lễ hội/tên nhánh của chính chủ đề đó, cắt 120 ký tự). Trả `{matches:[{themeId, contentId, from}], failedDomains:[{domainId, name}]}`; mọi lĩnh vực lỗi ⇒ 8001/8002 như nút AI khác. `POST /education-plans/ai/feedback` (`{kind: TEAM|SCHOOL_YEAR, suggested, kept, failedDomains, waitMs}`) chỉ ghi log tỉ lệ giữ. Provider gemini đọc `CARENEST_AI_*` (tên `AI_*` cũ làm dự phòng), read-timeout 60s, model mặc định `gemini-2.5-flash`. Không đổi DB.
- EDU-104 (lấy tick từ năm trước) đã gỡ 28/11/2026. `EduPreviousYearContentService.previousYearContents` chỉ còn cấp nguồn "năm trước" cho EDU-106/115 (kế hoạch năm học APPROVED năm liền trước).
- ~~EDU-105: `EduAiExampleServiceImpl` (ví dụ từ kế hoạch tổ cũ trong prompt gom nội dung)~~ — **bỏ 25/11/2026** (Tiền); tham khảo cho AI chuyển sang kho RAG `edu_rag_chunks`.
- EDU-106 (đổi 28/11/2026): `POST /education-plans/ai/year-plans/{planId}/goal-content-map`, body tùy chọn `{goalId}` (null ⇒ mọi mục tiêu chưa có nội dung; có ⇒ đúng mục tiêu đó, bỏ câu đang có; mục tiêu lạ ⇒ 400). Chỉ SCHOOL_YEAR + `canEditCurriculum`. Luồng chung `service/eduplan/impl/match/`: `EduGoalContentMatcher` gom ứng viên mục C, gạch đầu dòng mục D, nội dung kế hoạch năm học APPROVED năm liền trước (`EduPreviousYearContentService.previousYearContents`), dòng "Nội dung:" của đoạn RAG `mt` (trùng chữ giữ C > D > năm trước > RAG); `EduCandidateRanker` lấy top 12 mỗi mục tiêu bằng BM25 + cosine trộn RRF (vector cache trong bộ nhớ; AI tắt ⇒ chỉ BM25, thiếu thì điền đủ 12); AI (EDU_MATCH, tối đa 15 mục tiêu một lần gọi, song song theo lĩnh vực) chấm điểm 0–3, server giữ key thuộc options của đúng mục tiêu, điểm ≥ 2, `from` có trong câu mục tiêu sau chuẩn hóa dấu cách/gạch, không trùng câu đang có; câu AI tự viết (tối đa 3) chỉ nhận cho mục tiêu không chọn được ứng viên. Trả `matches[{goalId,text,source,ref,from}]` (`source` CURRICULUM_C|CURRICULUM_D|PREVIOUS_YEAR|RAG|AI, `ref` chỉ RAG) + `failedDomains`. Đo bước tìm: `EduTextMatchEvalTest` (482 đoạn MT, recall@15 từ khóa cũ 0,315 → BM25 0,421). Không ghi DB. Từ 28/11 (chiều): server giữ tối đa 3 câu mỗi mục tiêu, ưu tiên điểm cao; body nhận thêm `exclude` (map goalId → các câu Web đã gợi ý) để lần sau không lặp.
- EDU-115 (28/11/2026): `POST /education-plans/ai/class-contents` `{classId, yearPlanId, situation?, goals:[{id, lines, lineIndex?}]}` trả cùng shape `matches` + `failedDomains` như EDU-106, không ghi DB. Quyền: `EduClassDocService.requireThemeAuthor` (người soạn kế hoạch chủ đề của lớp, năm học còn sửa được). Có tình hình lớp thì AI viết lại (một dòng thay đúng một câu); trống thì chọn lại theo luồng ghép. Tên trẻ của lớp bị thay bằng "trẻ" (`ChildNameMask`) trước khi gửi AI; tên lấy qua `ClassChildNameLookup` (school-structure, module child cài đặt). Từ 08/12/2026: có `lineIndex` (dù có hay không `situation`) ⇒ không nạp ứng viên (options rỗng), dùng prompt viết lại, AI tự viết từ dòng cũ; mọi lần gọi gửi thêm `others` = các dòng giữ nguyên của mục tiêu. `situation` là yêu cầu tự do của giáo viên (ô "Yêu cầu cho AI"), vào prompt với khóa `teacherRequest`.
- EDU-114 (28/11/2026): `POST /education-plans/ai/activities` lấy dòng `lines` của từng mục tiêu làm căn cứ chính (mục tiêu không có dòng thì bỏ qua), tìm RAG `activity`/`lesson` theo từng dòng (2 mẩu mỗi dòng, tối đa 20 mẩu, 30 lượt tìm); AI được gộp nhiều dòng của một mục tiêu, mỗi dòng chỉ nhận một hoạt động; trả thêm `lines` (chỉ số dòng trong danh sách gửi lên). Web gắn thẻ đúng các dòng đó. 06/12/2026: mỗi `goals[]` nhận thêm `existing` (tên hoạt động đã có, tối đa 40) đưa vào prompt để tránh trùng; server bỏ gợi ý trùng tên (không phân biệt hoa thường, khoảng trắng). Từ 08/12/2026: thêm `classId?`, `request?` (≤500, ô "Yêu cầu cho AI"); có `request` thì bắt buộc `classId` (400), kiểm `requireThemeAuthor`, che tên trẻ (`ChildNameMask`) rồi đưa vào prompt. FE gọi theo dòng (gửi đúng một dòng) hoặc theo MT/chung.
- Code: `EduYearPlanController`, `EduYearPlanService(Impl)`, `EduConfigService(Impl)`, `EduClassDocController`, `EduClassDocService(Impl)`, quyền ở `security/authorization/EduPlanAccessPolicy` (EDU-06, EDU-08), job nhả khóa `EduPlanLockCleanupConfig`.
- PUT kế hoạch năm gửi cả cây: dòng/nội dung/chủ đề có id thì cập nhật, không id thì thêm, vắng thì xóa; nội dung tích chủ đề qua `themeKeys` trỏ `themes[].key` (chủ đề mới chưa có id).
- Bảng `edu_*`: `docs/database/DATA_DICTIONARY.md`.

- Đã xong: EDU-54 (06/11/2026): Cấu hình người tạo/duyệt theo loại hồ sơ cho giáo dục (`GET/PUT /education-plans/workflow-policy`), chỉ Hiệu trưởng cấu hình; tách soạn/duyệt theo loại; 3 trạng thái duy nhất `DRAFT` → `REVIEW` → `APPROVED`; `REVIEW` cấm sửa/cấm lease; duyệt bước cuối tự Ban hành và đóng băng `print_snapshot` (ô ký, vai trò, tên người); Flyway V87 expand và V88 contract siết trạng thái. Đã kiểm chứng toàn diện 1,104 test BE PASS, 199 test FE PASS, Spotless GREEN, 0 lỗi AI layer.

## PENDING — triển khai, không phải câu hỏi nghiệp vụ đã trả lời

- EDU-62/spec015: nhãn loại/tên, ẩn phiên bản tổ; tự cập nhật nguồn/rà soát theo quyết định09/11, tách bảng vật lý và bảo toàn liên kết lớp chưa hoàn tất.
- Các gap controller/service trong bảng trạng thái đầu card cần regression trực tiếp. EDU-19 đã có source đọc giáo án duyệt, không còn ghi pending “chỉ mock”. AI BE EDU-20 vẫn chưa hoàn tất.
- Các ghi nhận feature012 draft07/11 là lịch sử thiết kế; source đã có hai cấp, guard, duration, templates và lịch v2. Chỉ phần chưa đáp ứng/kiểm chứng mới ghi pending; xem quickstart012 và biên bản09/11. Không suy CONFIRMED là đã deploy.
- Nhập nhánh EDU-47 đã có source/evidence feature008; không hỏi lại các lựa chọn đã chốt.

## Nhập đầy đủ kế hoạch năm — mở rộng EDU-46 (02/11/2026)
User đã duyệt [feature009](../../specs/009-full-year-plan-file-import/spec.md). Quyết định mới nhất02/11 thay luồng chỉ bổ sung bằng hai chế độ Web: thay toàn bộ (phần thiếu trống) hoặc chỉ thay nguyên phần file có (phần thiếu giữ). Giữ năm/khoảng ngày hệ thống, field cố định, tuổi, quyền/lease và manual save; remap tick khi chủ đề thay. Backend preview/parser/API/DB không đổi trong delta này; hai chế độ FE đã implement/verify phase2 sau user duyệt tài liệu, đang chờ review trước convergence; E2E BE thật chưa chạy do thiếu credential kiểm thử. Parser YearPlanFileTable phối hợp metadata ngoài bảng với GoalFileTable.

## Known pitfalls

- EDU-89 (13/11/2026): mọi lệnh ghi kế hoạch (năm/tổ qua `loadPlanForUpdate` + `createYearPlan`, lớp qua `saveClassDoc`/`actOnClassDoc`, học liệu qua `requireDayAccess(write)`) gọi `SchoolYearService#checkPlanYearWritable` (CLOSED ⇒ 2003, PLANNED chưa tới ngày mở chuẩn bị ⇒ 2040). Thêm điểm ghi mới phải gọi hàm này; cờ quyền trả FE dùng `isPlanYearWritable` / `year.preparing()`.
- Hiệu năng (12/11/2026): kiểm quyền kế hoạch năm/tổ gọi lại tra phân công, cấu hình duyệt hàng trăm lần mỗi request. Tra cứu đọc mới qua `utils/RequestMemo` (chỉ request GET); thêm hàm tra cứu phân công/cấu hình mới thì bọc tương tự. Danh sách `GET /goals` đủ cho Web (bản tóm tắt); Web chỉ gọi chi tiết khi mở đúng kế hoạch (FE-BUG-261111-dashboard-reload-burst).
- Khoảng ngày chủ đề/nhánh phải wrap theo cột ở cả năm/tổ; không ép nowrap cho range hoặc trigger. Xem [lỗi tràn ngày](../knowledge/incidents/BUG-261108-theme-date-column-overflow.md).
- Lịch sử EDU-48 trước cập nhật05/11 (không dùng làm mặc định hiện hành): thao tác xóa lĩnh vực con ở Web phải bỏ toàn bộ nhánh sau xác nhận số lượng; không chỉ bỏ heading rồi normalize vì con có thể đổi cha. Contract PUT vẫn cho phép giữ/chuyển các dòng client cố ý gửi; xem delta feature006, chưa coi là đã implement khi plan mới draft.

- Tên lĩnh vực trong .doc có thể dùng kĩ/kỹ, mĩ/mỹ; chuẩn hóa khóa so tên, không đổi nội dung người dùng. [Regression feature009](../knowledge/incidents/BUG-261102-year-plan-sample-incomplete-preview.md).

- ID hàng mục tiêu và nội dung không chung miền; test/ghép dữ liệu phải so cùng loại thực thể, không cấm mọi trùng số giữa hai bảng identity. [Regression](../knowledge/incidents/BUG-261101-e2e-goal-id-domains.md).

- File nhỏ có thể khai tọa độ/span rất lớn; kiểm dòng/cột trước cấp phát trong decoder, không chờ interpreter. [Regression](../knowledge/incidents/BUG-261101-file-grid-allocation-limits.md).

- Mock CSV nhập nhánh phải bỏ nhãn Nhánh n/dòng nghỉ trước khi chiếm tuần như parser BE; không dùng fixture chỉ có tên sạch. [Regression](../knowledge/incidents/BUG-261101-branch-csv-demo-slots.md).

- V35 backfill với FK deferred phải SET CONSTRAINTS ALL IMMEDIATE trước DDL; [incident](../knowledge/incidents/BUG-261029-hierarchy-deferred-ddl.md). Lưu chuyển cha phải flush trước khi xóa tiêu đề cũ để CASCADE không xóa MT còn giữ.

- Thiết kế ba bảng cha–con (user, 29/10/2026): yêu cầu tách lĩnh vực con, nhóm kết quả mong đợi, mục tiêu thành ba bảng vật lý có FK; user chọn giữ cấp cha tùy chọn để bảo toàn dữ liệu đang có. Source dùng ba entity/repository và V35 chuyển dữ liệu từ `edu_goal_rows`; `EduGoalRow` chỉ là mapped superclass. Migration giữ ID/lineage, API giữ rows/kind. Xem phần bổ sung DB trong [plan mục tiêu năm](../plans/active/2026-10-22-muc-tieu-nam-hoc.md).
- Status do BE quyết định. Không nhận status từ client.
- Approval JSON legacy có thể chứa `at` dạng giờ trường `yyyy-MM-dd HH:mm`; giữ parser tương thích với `Instant` ISO mới và mốc giờ `Asia/Ho_Chi_Minh` cũ ([BUG-261106-edu-legacy-approval-time](../knowledge/incidents/BUG-261106-edu-legacy-approval-time.md)).
- Khóa Đang sửa (EDU-10): mọi thao tác ghi đọc kế hoạch bằng `findForUpdateById` (khóa dòng) để hai người bấm sửa cùng lúc không cùng lấy được khóa; khóa quá hạn coi như trống ngay cả khi job (1 phút/lần) chưa chạy.
- Tài liệu lớp: lịch tuần (`teachingWeeks`) phải tính giống Web (`yearWeeks` trong `CareNest_FE/src/models/education-plan/classPlan.js`): bỏ tuần trùng đợt nghỉ, chủ đề bắt đầu T7/CN thì từ Thứ Hai kế tiếp; lệch thì giáo án tuần bị từ chối hoặc gửi bị chặn.
- Gửi / duyệt kế hoạch giáo dục ngày đổi trạng thái cả kế hoạch chủ đề và giáo án các tuần nhánh trong cùng giao dịch (khóa dòng tài liệu chính).
- MT đánh số lại khi xóa hoặc chèn dòng; module khác tham chiếu MT qua id dòng, không qua số.
- Kế hoạch đã ban hành bị khóa sửa, vì lớp dùng chủ đề, đợt nghỉ và MT của nó; sửa = tạo phiên bản mới (EDU-25), không sửa dòng của bản đã ban hành.
- Seed dev: bản REVIEW mẫu bị bỏ qua vì có bản đang mở khác phải được bỏ khỏi tập dựng cây/lịch sử, tránh owner NULL ([incident](../knowledge/incidents/BUG-261116-education-seed-missing-plan-owner.md)).
- So sánh phiên bản dùng lineage hiệu dụng `COALESCE(lineage_id, id)`; MT đánh lại số không phải là đổi. Tra "hiện hành" bằng truy vấn chuỗi, không lưu cờ.
- Thứ tự chủ đề, đợt nghỉ = thứ tự mảng trong PUT (`sort_order`); dấu tích lưu theo chênh lệch, không xóa JPQL rồi ghi lại ([BUG-261023-edu-theme-tick-lost-on-resave](../knowledge/incidents/BUG-261023-edu-theme-tick-lost-on-resave.md)).
- Kế hoạch chủ đề lưu luôn MT, nội dung lấy từ kế hoạch năm để bản đã duyệt không đổi theo (EDU-15).
- Lịch sử EDU-18 trước EDU-54 (không áp dụng như policy hiện hành): chuỗi duyệt hồ sơ lớp chụp lúc gửi vào `edu_class_docs.sign_chain` (V41); duyệt/trả lại đi theo chuỗi đã chụp, đổi cấu hình giữa chừng không làm hồ sơ tự APPROVED. Hồ sơ cũ `sign_chain` NULL: dùng cấu hình; cấu hình đã bỏ bước đang chờ thì giữ bước đó + các bước cấu hình chưa duyệt. Đang chờ Tổ trưởng mà nhóm tuổi hết Tổ trưởng (hoặc Tổ trưởng dạy chính lớp) ⇒ `getClassDocs` hiện và `actOnClassDoc` duyệt ở bước kế (DB chỉ đổi khi có người thao tác); chuỗi chỉ còn bước Tổ trưởng thì vẫn chờ tới khi HT phân công Tổ trưởng mới.
- Hai chỗ comment FE lệch code, làm BE theo code: mock ghi chủ đề nhánh "Phó HT duyệt" nhưng chuỗi mặc định là Tổ trưởng → Phó HT; gợi ý người ký `week` ghi "mỗi tuần duyệt riêng" nhưng code duyệt cả kế hoạch giáo dục ngày một lần (EDU-17).
- Mã YCCĐ (TC1.1…) trong `educationPlanConstants.js` của FE chỉ còn để đọc dữ liệu cũ; không dùng cho dữ liệu mới (EDU-09).

- Lấy mục tiêu giữ context cả sau normalize/mở lại: thêm sub đầu tiên vào lĩnh vực đích vốn không-sub có thể đổi cha goal cũ; xem [case](../knowledge/incidents/CASE-261028-year-plan-import-first-sub-reparent.md). Helper import mới đã có guard và regression round-trip.
- Khóa chống gửi trùng nhận ở header `Idempotency-Key` (UUID), không dùng `X-Request-Id`: proxy hosting VPS luôn đặt `X-Request-Id` thành ULID ⇒ 9002 cho mọi thao tác ghi; local/test không có proxy nên không lộ ([BUG-261102-proxy-overrides-x-request-id](../knowledge/incidents/BUG-261102-proxy-overrides-x-request-id.md)).

## Related issues
- [CASE-261027-activity-media-positional-identity](../knowledge/incidents/CASE-261027-activity-media-positional-identity.md): không ghép học liệu theo ID vị trí đơn lẻ.
- [BUG-261023-edu-theme-tick-lost-on-resave](../knowledge/incidents/BUG-261023-edu-theme-tick-lost-on-resave.md)
- [BUG-261102-proxy-overrides-x-request-id](../knowledge/incidents/BUG-261102-proxy-overrides-x-request-id.md): 9002 trên VPS do proxy ghi đè X-Request-Id.

## Đọc thêm khi
Đổi quyền hoặc phân công Tổ trưởng ⇒ `docs/business/USER_ROLES.md`, ADR-0003. Đụng đánh giá theo MT ⇒ card learning-observation, ADR-0006.

## Lưu mục tiêu năm (Tiền duyệt 27/10/2026)

EDU-10/22/23: phiên sửa riêng từng tab, TTL 90s và heartbeat 20s; cùng tài khoản gọi start-editing bằng phiên mới thì nhận quyền ngay (`EduYearPlan.acquireSession`), phiên cũ nhận 409 ở heartbeat/lưu, người khác vẫn 409 tới khi hết hạn; FE chỉ ghi khi bấm Lưu/Ctrl+S hoặc gửi/ban hành (bỏ tự lưu 2s/15s, Tiền chốt 27/10), kiểm revision và request ID chống lưu trùng. DRAFT giữ trạng thái khi giữ lease; REVIEW cấm lease/sửa theo EDU-54; draft giữ nội dung chưa hoàn chỉnh, gửi/ban hành mới kiểm tra đầy đủ. V30 bổ sung phiên/revision; contract hiện hành cần X-Edit-Session, X-Plan-Revision, Idempotency-Key. Bản phục hồi Web riêng theo user/kế hoạch/slot; không trộn hay ghi đè khi xung đột. Chi tiết: [đặc tả](../../specs/001-year-plan-autosave/spec.md).

## Học liệu hoạt động (Tiền yêu cầu, 27/10/2026; EDU-81 12/11/2026)
EDU-81: học liệu chỉ thuộc **kế hoạch giáo dục ngày** (`dd_…`), gắn theo ngày + mục hoạt động (`activityKey` = `yyyy-MM-dd#hoc|ngoai_troi|goc|chieu`, ngày trong tuần của kế hoạch ngày); API `/education-plans/class-docs/day/{docKey}/learning-resources` (+ `upload-url`, `confirm` nhận `title` tùy chọn — trống thì lấy tên tệp bỏ đuôi, `{id}/url`); ghi khi kế hoạch giáo dục ngày chứa ngày còn Nháp. Học liệu cũ gắn kế hoạch chủ đề đã xóa (V124), bỏ `activitySignature`. Mọi binary ảnh/video/slide/tệp lưu S3 private thư mục `hoclieu/` (spec 017), metadata trong kho `edu_resource_items` + dòng gắn `edu_resource_attachments` (spec 900/901); backend scope check, không public bucket/URL. Không đổi MT/chuỗi duyệt EDU-12..18. Chi tiết [feature002](../../specs/002-class-plan-teaching-media/spec.md), [S3](../system/EDUCATION_MEDIA_S3.md), ADR-0018. Tích hợp S3 thật cần cấu hình và smoke riêng.

Spec 900 (EDU-82…88, CONFIRMED 13/11/2026): học liệu lưu một lần trong **kho** `edu_resource_items` (FILE: khóa S3 `hoclieu/`; LINK: YouTube chuẩn hóa `watch?v=<id>` hoặc Google Drive/Docs), nhãn `edu_resource_item_tags` (THEME/GOAL + mã mục tiêu Bộ), giáo án ngày chỉ giữ dòng gắn `edu_resource_attachments` (UNIQUE doc+mục+học liệu, tối đa 20/mục, thứ tự `sort_order` đổi bằng `PUT /order`, lệch ⇒ 7136). API giáo án ngày giữ đường dẫn cũ (`id` = id dòng gắn, thêm `/links`, `/attach`, bỏ `PATCH /{id}/activity`); API kho `/education-plans/resources` (list có gợi ý Cùng MT → Cùng chủ đề, upload, links, patch, share, withdraw, review, delete, usages, url). Phạm vi MINE/CLASS/SCHOOL; đề nghị lên trường do tổ trưởng nhóm tuổi (không tự duyệt) hoặc PHT duyệt; kết quả duyệt/trả lại báo người tạo (`EDU_RESOURCE_APPROVED`/`EDU_RESOURCE_RETURNED`). Xem bất kể phạm vi khi học liệu đã gắn vào giáo án người đó xem được (EDU-86). Migration V126 (chuyển dữ liệu cũ, bảng `edu_learning_resources` giữ lại không dùng), V127 (`sort_order`, 2 loại thông báo). Mã lỗi 7127–7136. Spec: `UI-giaoan/specs/900-learning-resource-library/`. **Spec 901 (Tiền 13–14/11/2026, đã cài đặt; `UI-giaoan/specs/901-personal-resource-library/`)**: kho chỉ cá nhân — bỏ MINE/CLASS/SCHOOL, share/withdraw/review, upload/links ở kho, Ẩn, `EDU_RESOURCE_APPROVED/RETURNED` (V128). `/education-plans/resources` chỉ `hasRole(TEACHER)` và chủ sở hữu (`requireOwned`, khác ⇒ 7128); còn `GET` (lọc thêm `teachThemeName`, `schoolYearId`; trả `taughtThemes`, `tags[].id/auto/schoolYearId`), `PATCH` (đổi tên; nhãn tay `themes`/`goals`/`removeTagIds`), `DELETE` (xóa vĩnh viễn, gỡ khỏi mọi giáo án), `GET /usages` (`{rows[status, locked], locked, deletableFrom}`), `GET /url`. Khóa đổi tên + xóa ⇒ 7137 khi gắn giáo án ngày Chờ duyệt hoặc đã ban hành mà ngày dạy ≥ hôm nay (`EduClassDocService#dayStatus`). Nhãn tự thêm lưu theo dòng gắn (`attachment_id`, cascade) khi upload/links/attach (`attach` nhận `tags`, chỉ học liệu của mình). Mã 7129, 7133–7135 bỏ.

## Mã lỗi (chuẩn ERROR_CONTRACT, merge daily-attendance 28/10/2026)
Mọi lỗi của module ném `GlobalException.of(ApiCode.X)`; response có `errorCode` 4 số, Web/App phân biệt bằng mã, không so `desc`. Dải: 70xx kế hoạch năm (7006 `Đang được {0} sửa`, 7020 mất phiên sửa, 7021 revision cũ, 7022 chờ duyệt chỉ Phó HT sửa…), 71xx tài liệu lớp + học liệu (7115–7120, kho học liệu 7127–7136), 72xx cấu hình; tệp/S3 dùng 80xx (8003 kho lỗi, 8004 loại tệp, 8005 quá cỡ, 8006–8013). Thiếu part multipart/header ⇒ 9003. Danh sách đầy đủ: `ApiCode.java`, `docs/contracts/ERROR_CONTRACT.md`.

## Phiên bản kế hoạch năm, kế hoạch điều chỉnh (Tiền chốt 28/10/2026)

EDU-25/26/27: mỗi phiên bản là một dòng `edu_year_plans` (`version_no`, `source_plan_id`); dòng con chép giữ `lineage_id` (NULL = chính id). `POST /goals/{id}/versions` tạo phiên bản n+1, `GET /goals/{id}/changes?fromPlanId=` so sánh theo lineage (`YearPlanVersionDiff`). Tài liệu lớp tách theo `year_plan_id`; khóa tuần phiên bản ≥2 `wp_<lớp>_<thứ Hai>_<id kế hoạch>`; bản chép nhớ `source_doc_id`, chặn gửi 7121 khi còn ô đỏ, ghi trên phiên bản cũ 7122. Ô "Kế hoạch điều chỉnh và bổ sung" (cột `adjustments`, V32) đã bỏ hẳn ở spec 005 (V106). Chi tiết: [feature004](../../specs/004-year-plan-versioning/spec.md).

## Lấy mục tiêu từ kế hoạch có sẵn (user chốt 28/10/2026)

EDU-24 (Tiền 30/11/2026): mọi vai trò chỉ lấy mục tiêu từ kế hoạch năm có cùng hai mốc tháng theo cấu hình năm nguồn và năm đích. Hộp thoại khóa nhóm tuổi sau khi chọn nhóm ở kế hoạch đích và vẫn cho đổi năm nguồn. Quyền đọc nguồn vẫn theo phạm vi hiện hành (Tổ trưởng chỉ đọc nhóm của mình theo Tiền 25/11/2026). Tích từng mục tiêu hoặc tất cả trong một nguồn và chỉ chép mục tiêu/nội dung. Khi lưu, BE đối chiếu liên kết Chương trình Bộ với khoảng tháng của nhóm trong năm đích (EDU-28). Giữ dữ liệu đích, bản nguồn và lưu tay.

## Lấy mục tiêu từ Chương trình của Bộ (Tiền chốt 28/10/2026)

EDU-28: danh mục chỉ đọc nạp bằng V33/V34 (`edu_curriculum_*`) từ VBHN 01/VBHN-BGDĐT: 327 mục tiêu (nhà trẻ 41, 3–4 tuổi 84, 4–5 tuổi 99, 5–6 tuổi 103) kèm nội dung, 423 gợi ý nội dung (mục C). API `GET /education-plans/curriculum/{sources,goals,contents}`; kế hoạch năm gửi/trả `curriculumGoalId` (+ `curriculumGoalText`, `curriculumSectionRef`), sai nhóm tuổi ⇒ 7030. V37: danh mục 3 tầng (`edu_curriculum_sub_domains` > `edu_curriculum_expected_results` > `edu_curriculum_goals`); `/curriculum/goals` thêm `subDomainId`, `expectedResultId`, `/curriculum/contents` thêm `subDomainId`; dòng sub/group gửi `curriculumSubDomainId`/`curriculumExpectedResultId`, trả thêm `curriculumText` (câu gốc), cùng kiểm 7030. Lấy vào kế hoạch làm ở Web như EDU-24 rồi lưu tay. Công cụ tách và kiểm: specs/005-ministry-goal-catalog/research.md.

## Nhập file bảng mục tiêu (Tiền duyệt 01/11/2026)

EDU-46, spec `specs/007-year-plan-goal-file-import/`. Nhận Word .docx bảng mẫu Thái Dương (STT | Mục tiêu | Nội dung | cột chủ đề viết tắt), Word .doc do CareNest xuất (HTML), Excel .xlsx, CSV mẫu cũ; ≤ 2 MB, ≤ 2.000 dòng; mã lỗi 7033–7035. BE chỉ đọc (không lưu, không đổi DB, không thêm thư viện; XML chặn DOCTYPE, giới hạn giải nén). Đó là luồng lịch sử spec007/EDU-46 trước quyết định mới02/11; Web đã có hai chế độ thay nội dung spec009 ở source; trạng thái review/nghiệm thu xem bằng chứng bên trên, giữ lưu tay EDU-22. Nút lấy từ kế hoạch khác vẫn theo EDU-24, không bị đổi theo nhập file.
Lịch sử parser cũ: .doc nhị phân chưa đọc được; source hiện đã dùng POI HWPF cho .doc theo phần API bên trên, giữ kiểm giới hạn/tệp hỏng; Word mở file mẫu .doc rồi lưu lại có thể giữ dạng HTML — vẫn đọc được.

## Delta nhãn mục tiêu — 07/11/2026

EDU-58 theo yêu cầu user đã duyệt: domains[].rows[].displayLabel cho goal, max100; null/omitted giữ nhãn, blank clear về MTn. Giữ goalNo/ID; V93 additive; clone/version/annual→TEAM giữ nhãn và server chặn đổi nhãn TEAM. Web annual nhập/kéo tăng số, tổ chỉ xem và tick nội dung; in/export giữ nhãn. Native BE64/64/FE248/248, runtime V93/healthUP; chi tiết VERIFICATION. Schema Domain/Row/Content OpenAPI dùng tên riêng, xem incident BUG-261107-year-plan-openapi-row-collision.

EDU-59/FR021 (user07/11/2026): mẫu nhánh có khoảng ngày đầy đủ phải Thứ Hai–Thứ Sáu và không overlap inclusive sibling cùng themeId. Server kiểm chung submit/publication bằng EDUCATION_CALENDAR_INVALID; draft/name-only và bounds/duration giữ nguyên. Web luôn hai DatePickerCell compact dd/mm/yy - dd/mm/yy, taken/warnings, bỏ nhãn và thu gọn. BE71/71, FE254/254; xem VERIFICATION.


## Đối chiếu luồng năm học → tổ — user 08/11/2026

User tái nêu: kế hoạch năm học tạo mục tiêu/nội dung, kế hoạch tổ lấy nguồn đó để tick. Đây là tái xác nhận luồng EDU-55 đã chốt, không tự coi là quyết định mới đổi từ tick nội dung sang tick cả mục tiêu; quyết định làm rõ07/11 vẫn là tick từng nội dung, mục tiêu tương ứng đi theo.

Đối chiếu source08/11: Web GoalFormPage dùng GoalTable chung, annual truyền themes=[] và cho biên soạn; TEAM chọn annual APPROVED cùng năm/tuổi, inheritAnnual giữ cây nguồn, bỏ tick khi lấy lần đầu; readOnly/fixedCells khóa cây nhưng canAssignContents bật tick từng nội dung. BE InheritedCurriculumGuard kiểm ID/kind/text/nhãn/liên kết nguồn và cây content, không cấm themeKeys thay đổi. Thiết kế dùng chung UI với hai chế độ là đúng luồng; đánh giá UI không đề xuất mở biên soạn tại TEAM hay tách hai giao diện chỉ vì các thao tác khóa. Nguồn user trực tiếp, giữ mức nguồn của EDU-55; không sửa code/contract trong lượt đối chiếu.

Feature013 delivery08/11/2026 (EDU-60): đã có scope annual theo policy/status/assignment, riêng TEAM giữ hành vi cũ. UI readonly gồm header xám, phần3 nhánh+select Xem mục tiêu/nội dung từ tick, đầy đủ cây không inner scroll. Xem evidence/giới hạn ở [quickstart013](../../specs/013-published-year-plan-visibility/quickstart.md). Đổi schema name tài liệu để chống collision không đổi JSON; chưa restart/deploy API user hoặc chạy live Keycloak E2E.

## Quyền xem, hàng chờ, bản đã ban hành (spec 002 — 10/11/2026, EDU-73)

- Quyền ở `EduYearPlanServiceImpl`: `isAuthor` (đủ điều kiện soạn, không xét trạng thái) dùng cho xem; `isEditor` (= isAuthor, kế hoạch năm thêm điều kiện người soạn) + DRAFT dùng cho sửa; `isCurrentApprover` (vai trò đang chờ, loại người đã soạn). `canView` = isAuthor ∨ (APPROVED ∧ trong phạm vi) ∨ (REVIEW ∧ (isCurrentApprover ∨ isChainReviewer)); `isChainReviewer` = người thuộc một vai trò duyệt bất kỳ của chuỗi, đúng phạm vi (EDU-93: chỉ xem, không có `canApprove`). Danh sách dùng `listScope` (người phụ trách mọi trạng thái nhóm tuổi mình; HT/PHT toàn trường APPROVED; GV/Tổ trưởng APPROVED nhóm tuổi được phân công).
- `GET /education-plans/goals/review-queue` → `List<YearPlanSummaryResponse>` kế hoạch năm/tổ REVIEW mà người gọi là người duyệt đúng lượt hoặc người duyệt bước khác của chuỗi (EDU-93; `permissions.canApprove` phân biệt, Tiền 19/12/2026, FE chỉ hiện menu ⋯ Duyệt/Ban hành và Trả lại cho người đúng lượt, bấm dòng để xem). Hồ sơ lớp: danh sách `class-docs` chỉ trả DRAFT/REVIEW cho GV chủ nhiệm và người duyệt của lớp.
- Chi tiết: `history`/`lastReturnNote` rỗng với người chỉ xem; `versions` lọc theo `canView` (cả TEAM). Hồ sơ lớp có `releases[] {id, version, releasedAt, approvedBy}`; `GET /education-plans/class-docs/releases/{id}` trả nội dung bản cũ.
- Mã lỗi 7384 `EDU_PLAN_NOT_RELEASED`.
- Trạng thái trống của danh sách cho người chỉ xem (EDU-73, Tiền 28/11/2026): “Kế hoạch năm học chưa được ban hành” ở trang năm học và “Kế hoạch giáo dục tổ chưa được ban hành” ở trang tổ.
- `EduClassDocFutureEdit.validateBranch/validateWeek` nhận tập chủ đề đã ban hành (`releasedThemes`: theme APPROVED hoặc có sự kiện `revise_future`); chủ đề chưa ban hành không bị khóa phần đã qua — sửa lỗi lưu chủ đề nhánh lần đầu bị 409 7117.
- Kiểm chứng: Playwright `CareNest_FE/tests/e2e/integration/edu-approval-visibility-api.spec.mjs` (4) và `system/edu-approval-visibility-ui.spec.mjs` (5) trên BE thật; JUnit `EduClassDocBranchReleaseLockTest`.

## Chủ đề nhánh của lớp và kế hoạch tổ (EDU-100, EDU-102 — Tiền 20/11/2026; khóa/xem cập nhật EDU-111 — 25/11/2026)

- Lưu lịch nhánh lớp (`PUT /class-docs/branch/{key}`, schema 2): `EduClassDocServiceImpl.requireBranchesEditable` thay `requireRootsEditable` cho kind `branch`. Theo từng chủ đề có nhánh đổi (EDU-111 (1)): hồ sơ chủ đề (`ds_`) REVIEW hoặc APPROVED ⇒ 7214 "nhánh của chủ đề này không sửa được" (mọi thay đổi). Theo học kỳ (`sp_`): REVIEW ⇒ 7117; APPROVED hoặc Nháp áp dụng EDU-111 (2), Tiền 19/12/2026. Từ ngày bắt đầu đã lưu của từng nhánh (tính cả ngày đó theo giờ Việt Nam), khóa tên, ngày bắt đầu và ngày kết thúc trên mọi tuần của nhánh, kể cả khi gói học kỳ đã ban hành. Giao diện và máy chủ cùng kiểm tra. Từ cùng ngày đó, ẩn nút Xóa và chặn xóa nhánh khi lưu. Quyền sửa ghi chú và thêm nhánh giữ nguyên. Vẫn áp dụng khóa theo trạng thái học kỳ và hồ sơ ngày. Nếu đổi tên, ngày hoặc xóa nhánh khi đã khóa, trả 7214.
- Xóa nhánh (EDU-111 (3)) ⇒ `deleteDraftWeekDocs` xóa tài liệu `week` (`wp_`) và `day` (`dd_`) **ở Nháp** của các tuần thuộc nhánh đó (kể cả khi nhánh khác kéo dài phủ lại tuần); bản REVIEW/APPROVED giữ nguyên trong DB (tuần không còn nhánh nên FE không hiện; thêm lại nhánh thì hiện lại, EDU-111 (7)); tài liệu Nháp đã có `daily_activity_results` ⇒ 7214, không xóa (`EduClassDocRepository.hasActivityResults`).
- Bản đã ban hành bất biến (EDU-102, EDU-111 (8)): người xem đọc bản chụp `edu_class_doc_releases` (`releasedNode`); GVCN xem gói `sp_` APPROVED cũng lấy `branchNames`/`effectiveCalendar` từ bản chụp (`applyReleasedBranches`). Bản chụp cũ không có lịch nhánh (`members[kind=branch].content`) ⇒ chỉ có tên nhánh, không dùng lịch hiện hành.
- Xem lịch nhánh (EDU-111 (5)): `publishedOrFrame` trả tài liệu `branch` hiện tại (chỉ xem, `publishedMetadata`) cho mọi người xem được lớp; FE `PublishedBranches` đọc `branchPlans` thay vì ghép từ gói đã ban hành.
- Trang Dự kiến lấy `GET /education-plans/class-docs?view=BRANCH` theo năm, kèm `classId` nếu đang mở lớp. API trả danh sách lớp theo EDU-111 (5), mã nhóm tuổi cố định của Tổ trưởng trong `fixedBranchAgeGroups` và lịch của lớp đang mở.
- EDU-109: khi mở hạn, BE trả mốc kết thúc độc quyền qua `timeLock.extensionBefore` (năm/tổ) hoặc `extensionBefore` (gói học kỳ/hồ sơ chủ đề). Các đường mở hạn cũ và mới đều kiểm tra mốc này.
- Ghi chú tuần (EDU-111 (9)): `branches[].weekNotes` của lịch nhánh, FE hiện chỉ đọc ở `WeekPlanPage` (không vào bản in). **Từ V268 (10/12/2026): ghi chú theo chủ đề nhánh thay vì theo tuần (EDU-111 (9)), trường `branches[].note`.**
- Kế hoạch tổ: bỏ chặn 7213 khi Tổ trưởng xóa nhánh kế thừa (`EduYearPlanServiceImpl` lưu `branchTemplates`); mẫu nhánh của kế hoạch năm học không đổi.
- Kiểm chứng: JUnit `EduBranchRangeIntegrationTest.classBranchEditFollowsSemesterAndDossierStatus`; FE `school-year-team.test.mjs` (removeBranch); e2e `system/edu-approval-visibility-ui.spec.mjs` ST-002-06.

## Mốc duyệt theo thời gian dạy (spec 003 — 10/11/2026, EDU-74)

- **V256 (FEAT-185, 09/12/2026):** `edu_class_docs` tách thành 6 bảng (`edu_branch_calendars`, `edu_semester_packages`, `edu_theme_plans`, `edu_day_dossiers`, `edu_week_plans`, `edu_day_plans`); `kind` còn ở API/Java, không còn là cột. Java giữ lớp cha `EduClassDoc` (TABLE_PER_CLASS); truy vấn qua lớp cha là UNION nên không `@Lock` được — khóa dòng dùng `EduClassDocLocking` (đọc rồi `refresh(PESSIMISTIC_WRITE)` từng dòng theo id). SQL tay trong test dùng `support/ClassDocTables`.
- **V267 (10/12/2026):** JSON lịch nhánh lớp tách thành `edu_branches` (gộp mẫu + nhánh lớp, phân biệt `calendar_id`) và `edu_branch_week_notes`; `edu_branch_calendars.content` = `{}`; API giữ nguyên JSON; trigger đọc lịch JSON bị bỏ, ngày chủ đề lớp lấy từ `edu_themes`. Kế hoạch: `docs/plans/active/2026-12-10-branch-calendar-tables.md`.
- **V257 (EDU-98, EDU-118, 09/12/2026).** PostgreSQL tính lại `edu_theme_plans.semester_package_id` khi tạo kế hoạch chủ đề, tạo gói hoặc đổi lịch lớp, ngày bắt đầu chủ đề, ngày học kỳ. Entity không ánh xạ cột này. Việc xếp lại học kỳ giữ nguyên revision của kế hoạch chủ đề. Năm chưa cấu hình học kỳ hoặc chủ đề ngoài kỳ thì cột này là NULL.
- Khi ban hành học kỳ, BE tạo hồ sơ còn thiếu cho những kế hoạch chủ đề trong gói. Năm khóa ngoại ghép kiểm lúc commit. Fixture tạo tuần hoặc hồ sơ cần có kế hoạch chủ đề. Giáo án ngày cần cả ba bản ghi cha trong cùng lớp, kế hoạch tổ, chủ đề và đúng tuần.
- **V258 (EDU-22, EDU-79, EDU-98).** Dòng thứ Hai giữ ID tuần cũ và phần chung, kể cả khi giáo viên chưa soạn thứ Hai. Khi tính tiến độ cần xét nội dung của ngày. `EduDayPlan` đọc và ghi qua view `edu_day_plan_weeks`. PostgreSQL tách/gộp JSON, đồng bộ phần tuần và trạng thái khi ghi. Ngày chỉ có học liệu vẫn giữ dòng để bảo toàn FK. `EduResourceAttachment` dùng view `edu_week_resource_attachments` để API nhận khóa tuần, còn bảng lưu FK của ngày trong activity_key.
- Gốc gửi/duyệt mới trong `edu_class_docs` (V103): `semester` (kế hoạch giáo dục chủ đề, `sp_<lớp>_<kế hoạch tổ>_<1|2>`, chuỗi duyệt policy `branch`) và `dossier` (kế hoạch giáo dục ngày, `ds_<lớp>_<chủ đề>`, policy `theme`); `EduClassDoc.policyType/isRoot`. Thành viên (`theme`, `week`, `day`) mang cùng trạng thái gốc. Lịch nhánh (`branch`) không mang trạng thái duyệt; bản ban hành kế hoạch giáo dục chủ đề chụp tên nhánh các tuần của kỳ.
- Giáo án ngày tách khỏi giáo án tuần: kind `day` (`dd_` + hậu tố của `wp_`) giữ `days`, `dayGoals`; `week` từ chối `days`/`dayGoals`. ~~`PUT /class-docs/{day,week}/{key}/adjustments` (EDU-27)~~ — bỏ ở spec 005.
- ~~Cách gửi của chủ đề `theme.content.submitMode`~~ — bỏ ở spec 004 (EDU-75), BE bỏ qua nếu nhận được.
- Hạn tính khi đọc (`EduDeadline`, `EduSemesters`): gói = `semesterN_start`, hồ sơ = ngày bắt đầu chủ đề (lịch lớp, không có thì kế hoạch tổ); mở hạn = sự kiện `extend` trong `history`. `deadlineState`: NORMAL/NEAR (≤7 ngày)/OVERDUE/ON_TIME/LATE; hạn trước ngày mở lớp (`ClassroomService.findOpenedDates`) không quá hạn.
- `actOnClassDoc`: chỉ nhận `semester`/`dossier`; `submit` quá hạn ⇒ 7385 `CLASS_DOC_DEADLINE_PASSED`; hồ sơ khi kế hoạch giáo dục chủ đề chưa từng ban hành ⇒ 7386 `SEMESTER_PACKAGE_NOT_RELEASED`; `extend` (spec 005: chỉ HT, `note` + `deadline` > hôm nay, chỉ gốc chưa ban hành đã quá hạn). `ClassDocActionRequest.deadline`.
- `GET /class-docs` thêm `semesterPackages`, `themeDossiers`, `dayPlans`, `semesterConfigMissing`; gốc có `deadline, extendedTo, daysLeft, deadlineState, everReleased, themeIds, semesterNo, branchNames, blockedReason, canExtend`; thành viên có `containerKey`, `containerStatus`. Người không soạn: `branch.names` ghép từ bản ban hành gói từng kỳ + `branchUnreleasedSemesters`.
- Thông báo (V104, `notifications.link`): `EDU_SUBMITTED`, `EDU_STEP_APPROVED` (người duyệt bước đang chờ), `EDU_RELEASED`, `EDU_RETURNED`, `EDU_DEADLINE_EXTENDED` (GVCN / người gửi kế hoạch năm, tổ), `EDU_DEADLINE_NEAR` (job `remindNearDeadlines` 06:00, một lần mỗi người + đường dẫn). Email (G94-386, V158): mỗi thông báo trên kèm một email riêng cho người nhận qua hàng chờ `notification_email_deliveries` (gửi sau commit, thiết kế `CareNestEmailLayout`, nút "Mở hồ sơ"); phạm vi năm học/nhóm tuổi/lớp truyền qua tham số `scope` của `notifyUsers`. Nhắc gần hạn email chỉ kế hoạch giáo dục chủ đề + kế hoạch giáo dục ngày, một lần.
- Known pitfalls: kế hoạch giáo dục chủ đề đang Chờ duyệt khóa sửa/nhập lịch nhánh; gói đã ban hành: `releasedNode` phải trả cả gốc `sp_` dù bản chụp chỉ chứa tài liệu con (lỗi 25/11: gốc không có trong `members` ⇒ người xem thấy khung chưa ban hành); thêm gói/hồ sơ mới được tạo khi lưu tài liệu của lớp (`ensureRoots`), không tạo khi chỉ đọc.

## Cách duyệt cố định, phiên bản và khóa theo thời gian (spec 004 — Tiền 11/11/2026, EDU-75/76/77)

- Thành phần cố định: `semester` (`sp_…`) = tên nhánh kỳ + **mọi** `theme`, `week` của chủ đề thuộc kỳ; `dossier` (`ds_…`) = chỉ `day`.
  `classThemePlans[]`/`weekPlans[]` có `containerKey` = khóa kế hoạch giáo dục chủ đề; `dayPlans[]` = khóa kế hoạch giáo dục ngày. Bỏ `submitMode`.
- `GET /class-docs`: `semesterPackages[]` thêm `missing: [{kind: theme|branch|week, themeId, weekStart}]` (rỗng ⇒ đủ gửi),
  `timeLocked`, `canRevise`; `themeDossiers[]` thêm `timeLocked`, `canRevise`; `canExtend` (spec 005) chỉ đúng với HT trên gốc chưa ban hành, không Chờ duyệt, đã `timeLocked`.
- `POST /class-docs/{kind}/{docKey}/actions`:
  - `submit` gói thiếu phần ⇒ 400 **7387** `SEMESTER_PACKAGE_INCOMPLETE`, `data.details` = danh sách mục thiếu (cùng dạng `missing`).
  - `revise` (**mới**, GVCN, `semester`/`dossier` APPROVED, trước hạn hiệu lực, chưa có phiên bản dở): ghi sự kiện `revise`
    (kèm `previousApprovals`, `previousPrintSnapshot`), thành viên về DRAFT, bản ban hành cũ vẫn hiệu lực tới khi bản mới ban hành.
    Qua hạn ⇒ 409 **7388** `CLASS_DOC_TIME_LOCKED`; không APPROVED / đã có phiên bản dở ⇒ 409 `CLASS_DOC_LOCKED`.
  - `extend`: xem spec 005 bên dưới (chỉ HT, chỉ gốc chưa ban hành).
- `PUT /class-docs/{kind}/{docKey}`: thành viên của gốc APPROVED chưa `revise` ⇒ 409 `CLASS_DOC_LOCKED` (bỏ tự mở lại khi lưu);
  qua hạn hiệu lực ⇒ 409 7388. Hạn hiệu lực = `max(mốc, extendedTo)`; mốc gói = `semesterN_start`, hồ sơ = ngày bắt đầu chủ đề.
  `day` lưu được khi gói chưa ban hành (Q1), chỉ `submit` hồ sơ bị chặn (7386).
- Q7: kế hoạch giáo dục chủ đề phiên bản mới ban hành ⇒ so `week` với `print_snapshot` bản trước (spec 005: chỉ các khóa `grid`, `picks`, `unlinked`, `corners`); tuần đổi ⇒ `day` cùng `weekStart` (nếu APPROVED)
  và `dossier` chứa nó về DRAFT, sự kiện `week_changed {weeks:[…]}`, thông báo GVCN.
- Kế hoạch năm/tổ (`EduPlanTimeLock`): mốc = `school_years.start_date`; hạn hiệu lực = `max(start_date, deadline` của sự kiện `unlock` mới nhất).
  Từ hạn: `submit`/`issue` bản chưa từng ban hành, `POST /goals/{id}/versions`, tạo/nhận bản cập nhật tổ (EDU-62/72) ⇒ 409 **7389**
  `PLAN_TIME_LOCKED` (bản cập nhật tổ tự động thì bỏ qua); REVIEW vẫn duyệt/trả lại. `GET /goals/{id}` có
  `timeLock {deadline, extendedTo, deadlineState, timeLocked, canUnlock}`.
- **Mới** `POST /api/v1/education-plans/goals/{planId}/unlock` body `{note, deadline}` — chỉ Hiệu trưởng; thiếu lý do ⇒ 400
  `RETURN_REASON_REQUIRED`; hạn ≤ hôm nay ⇒ 400 `INVALID_VALUE`; khác HT ⇒ 403; chuỗi đã có bản ban hành ⇒ 400 `INVALID_VALUE` (spec 005). Ghi `edu_plan_events(action='unlock', deadline)` (V105),
  thông báo người soạn `EDU_DEADLINE_EXTENDED`.
- Web: `/education/theme-plans/:classId?hk=1|2` (kế hoạch giáo dục chủ đề), `/education/day-plans/:classId?week=|theme=` (kế hoạch giáo dục ngày); đường dẫn cũ
  `/education/class/:id`, `/class/:id/semesters/:no`, `/class/:id/weeks/:ws/days` chuyển hướng.
- Dữ liệu thử tài liệu lớp trên DB dev `carenest_merge` đã xóa 11/11/2026 (Q8, không có migration V106); sao lưu
  `local-backups/carenest_merge_class_docs_20261111.sql`.
- Known pitfalls: sửa kế hoạch chủ đề/tuần đã ban hành phải `revise` kế hoạch giáo dục chủ đề trước (lưu thẳng ⇒ 409); khóa theo thời gian chặn cả
  lưu lẫn gửi, chỉ mở khóa mới làm tiếp; `missing` chỉ tính tuần học (bỏ tuần nghỉ cả tuần, EDU-41).

## Mẫu chung giáo án ngày, mở hạn chỉ HT (spec 005 — Tiền 11/11/2026)

- Bỏ hẳn "Kế hoạch điều chỉnh và bổ sung" (FR-012): xóa `PUT /class-docs/{day,week}/{docKey}/adjustments`,
  `ClassDocAdjustmentsRequest`, trường `adjustments` và cờ `permissions.canAdjust`/`canEditAdjustments` trong response, mã 7123
  `CLASS_DOC_ADJUSTMENT_INVALID`; cột `edu_class_docs.adjustments` xóa ở V106 (DB-F). Client cũ còn gửi khóa `adjustments` trong
  `content` thì BE bỏ qua (META_FIELDS).
- Nội dung `day`: `content.days[i] = { date, sections: { hoc|ngoai_troi|goc|chieu: { aims, prep, rows: [{ id, title, teacher, child, note }] } }, review?, pulled?, aiSteps? }`;
  ngày bố cục cũ (`aims`, `prep`, `steps`) Web chuẩn hóa khi mở/lưu. `review` chỉ giao diện (Web API không gửi). Nội dung `week`
  thêm `prep: { teacher, child, parent }`, `corners: [{ id, name, content, aims, prep, steps }]`, `picks['goc.all'][].cornerId`.
- Gửi kế hoạch giáo dục ngày (FR-007a): mỗi ngày dạy có `sections` (bỏ ngày nghỉ trong `edu_breaks` của kế hoạch), mỗi mục phải có chữ ở
  `aims`, `prep` hoặc `teacher/child/note` của một dòng (`title` không tính) ⇒ thiếu: 400 **7390** `DAY_PLAN_SECTION_EMPTY`,
  `desc` liệt kê "Thứ n dd/MM: <tên mục>", `data.details = [{ date: 'yyyy-mm-dd', section: 'hoc'|'ngoai_troi'|'goc'|'chieu' }]`.
  Ngày chưa có `sections` (bố cục cũ chưa lưu lại) không bị chặn.
- FR-017a: phiên bản kế hoạch giáo dục chủ đề ban hành đổi `grid`/`picks`/`unlinked`/`corners` của tuần ⇒ giáo án ngày tuần đó về Nháp; đổi
  `aims`/`prep` thì giữ.
- FR-021 (Q-P2): `extend` chỉ Hiệu trưởng (PHT/GV ⇒ 403 `NOT_YOUR_REVIEW_STEP`), chỉ gốc chưa ban hành (`status != APPROVED`,
  không REVIEW, `timeLocked`); gốc APPROVED ⇒ 400 `INVALID_VALUE` "tài liệu đã ban hành không mở khóa". Sự kiện `role` = "Hiệu trưởng".
  Năm/tổ: `unlock` bị chặn khi chuỗi phiên bản đã có bản ban hành; `timeLock.canUnlock` = HT && khóa && chưa ban hành.
- FR-021a: `GET /goals` (`YearPlanSummaryResponse`) thêm `timeLock {deadline, extendedTo, deadlineState, timeLocked, canUnlock}` cho
  màn Kế hoạch quá hạn (FE/APP chỉ thêm trường).
- EDU-90 (Tiền 14/11/2026): cờ `permissions.canExport` (kế hoạch năm/tổ `YearPlanDetailResponse`/`YearPlanSummaryResponse`; mọi tài liệu lớp kể cả `sp_`/`ds_`) = người tạo (`owner_id`/`created_by`) hoặc người xem có vai trò ≥ vai trò người tạo (HT > PHT > TT > GV) tại ngày tạo; GV tạo hoặc không rõ vai trò ⇒ mọi người xem được đều xuất. Khung học kỳ chưa ban hành (`semesterFrameNode`) không có cờ. Tiền 29/11/2026: Web đặt nút Xuất file trên thanh thao tác trang chi tiết kế hoạch chủ đề, dùng quyền xuất của chính kế hoạch chủ đề.
- **Nghiệp vụ đích (EDU-73, Tiền 23/11/2026):** mọi vai trò khi chỉ có quyền xem chỉ nhận bản đã ban hành trong phạm vi được xem. Trang Dự kiến: thay bởi EDU-111 (5) — trả lịch nhánh (`branch`) hiện tại cho mọi người xem được lớp, chỉ xem. Người phụ trách soạn đọc được mọi trạng thái trong phạm vi soạn, gồm lịch nhánh dự kiến. Phạm vi quyền dựa vào phân công của từng hồ sơ. Quyền đọc và thao tác ở hàng chờ duyệt theo EDU-93.
- **Kế hoạch quá hạn (EDU-76/97):** phạm vi đọc riêng của Hiệu trưởng cho hồ sơ chưa ban hành đang quá hạn gửi, quá hạn duyệt hoặc đã mở hạn, gồm kế hoạch năm/tổ và hai loại hồ sơ lớp. Lịch sử mở hạn gồm người mở, lý do và hạn mới. Quyền mở hạn độc lập với quyền duyệt. Các ghi chú gửi và trả lại tiếp tục theo EDU-73.
- V106 xóa ràng buộc `ck_edu_class_docs_adjustments_day` (V103 đã thay `_week` bằng `_day`) cùng `ck_edu_class_docs_adjustments`.
- Lỗi có cấu trúc: `GlobalException.withData(code, data, args)` ⇒ `ResponseJson.data` = `data` (vd. `{ details }`).
- Kiểm chứng: `EduClassDocServiceIntegrationTest` (`adjustmentsRemoved`, `dossierSubmitRequiresEveryDaySection`,
  `newPackageVersionResetsOnlyChangedWeekDays`, `overdueSemesterPackageNeedsExtension`, `releasedPackageLocksAfterSemesterStartUntilUnlocked`),
  `EduYearPlanUnlockIntegrationTest`.

### Bổ sung hiển thị lịch nhánh — Tiền 11/11/2026

EDU-14 (Tiền 13/11/2026) — tạo mới kế hoạch tuần/ngày khi tuần chưa có tên chủ đề nhánh (`names[weekStart]` của hồ sơ nhánh trống) ⇒ 409 7112 `BRANCH_WEEKS_UNNAMED` trong `requireCanCreate`; bản đã tạo vẫn sửa được. Tiền 30/11/2026: tên nhánh hiệu lực lấy qua `branchNames(planId, docs)` = `names` của hồ sơ nhánh nếu lớp đã lưu, chưa lưu thì chiếu mẫu nhánh kế hoạch tổ (`EduPlanBranchTemplate` có ngày, phủ trọn tuần học); dùng chung cho `requireCanCreate`, kiểm gửi `branchNames`, `missingParts`, `semesterBranchNames` (bản chụp ban hành). FE `seedTeamBranchTemplates` chỉ chèn mẫu khi lớp chưa lưu (không có `version`).

EDU-118 (Tiền 30/11/2026) — tạo mới `day` khi gói học kỳ chứa chủ đề chưa từng ban hành ⇒ 409 **7415** `DAY_PLAN_SEMESTER_NOT_RELEASED`; chủ đề chưa xác định được học kỳ ⇒ 409 **7416** `THEME_SEMESTER_UNKNOWN`. `day` đã lưu vẫn sửa được. `themeDossiers[]` (người soạn) thêm `dayComposeBlocked` (`null` | `SEMESTER_NOT_RELEASED` | `SEMESTER_UNKNOWN`) và `themeSemesterNo` để Web khóa nút Soạn. Test: `EduClassDocDayComposeTest` (theo từng khoản EDU-118).

EDU-119 (Tiền 30/11/2026) — `EduDayTemplate.normalizeWeek` không còn dựng `grid.goc` từ `content.corners`; `corners` cũ chỉ được kiểm hình dạng và giữ nguyên (Web không hiện, không xuất). Dòng Góc soạn như các dòng `canMerge` khác.

EDU-14/39/59 — CONFIRMED (hiển thị): Bảng Dự kiến chủ đề - chủ đề nhánh hiện tất cả tháng, hàng tháng/cột Tuần 1–5, bỏ lọc tháng. Dùng đủ tuần lịch chủ đề lớn, gộp các tuần liền nhau của cùng mã nhánh (ví dụ Tuần 3 + 4), hiện ngày đầu–cuối và tên nhánh; giữ tuần trống, tách tại tháng mới. Không đổi ngày hoặc quy tắc lưu. Nguồn: Tiền chốt trực tiếp trong phiên 11/11/2026; bản chuẩn mục hai kiểu xem.
- Thuật ngữ hiển thị (Tiền 11/11/2026): thông báo/ApiCode của kế hoạch giáo dục dùng "kế hoạch giáo dục ngày" thay "giáo án ngày", "kế hoạch tuần" thay "giáo án tuần" (7107, 7113, 7390, thông báo "Cần soạn lại kế hoạch giáo dục ngày"). Mã lỗi đánh giá trẻ (7306–7309) chưa đổi.

## Thẻ hoạt động, kế hoạch tuần theo kế hoạch giáo dục ngày, kiểm đủ MT (spec 006 — Tiền 12/11/2026, EDU-78/79/80)

Không đổi DB, không thêm endpoint; chỉ đổi hình dạng `content` (JSONB) và thêm 2 `ApiCode`.

- `theme.content.activities[]` = thẻ `{ id, slot, name, goalIds[], contentRefs[], legacy?, origin? }` (EDU-78). Bản cũ chưa có
  thẻ ⇒ `EduActivityCards.normalizeTheme` dựng từ `rows[goalId].activities` khi đọc (id `goalId#i`, dòng không rõ loại giờ ⇒
  `slot=""`, `legacy=true`); lưu lại thì ghi `activities`, bỏ chữ `rows[*].activities` của MT thuộc chủ đề. Server kiểm thẻ (R8):
  tên 1–300 ký tự, `slot` thuộc dòng tuần (`""` chỉ thẻ cũ), `goalIds` thuộc MT chủ đề (`EduThemeGoals.ofTheme`, áp `customTicks`),
  `contentRefs` dạng `goalId:i` của MT đã chọn; sai ⇒ 400 `INVALID_VALUE`. MT đã rời chủ đề (vẫn là MT của năm) bị gỡ khỏi thẻ, thẻ giữ.
- `week.content.picks[cell][]` mới: `{ id, cardId, goalIds[], text, cornerId? }`; bản cũ `{ id, goalId, … }` vẫn đọc được.
  MT của lượt = MT của thẻ (`EduActivityCards.resolveGoals`: thẻ → bản chụp `goalIds` → `goalId`); gõ tay không có MT.
- `day.content.week` (EDU-79): bản kế hoạch tuần sửa theo kế hoạch giáo dục ngày `{ aims, prep, grid, picks, unlinked, corners, cards, base }`.
  Lưu `day` nhận khóa `days`, `dayGoals`, `week`; có `week` mới/đổi thì cần kế hoạch giáo dục chủ đề chứa chủ đề đã ban hành (409 7386), khóa
  theo kế hoạch giáo dục ngày (`CLASS_DOC_LOCKED` / `CLASS_DOC_TIME_LOCKED`); `week.cards` kiểm như thẻ, `origin="dossier"`.
  Response `day` có `effectiveWeek: "semester" | "dossier"`; "dossier" khi giáo án ngày đã ban hành (hoặc mở lại sửa phần tương lai)
  và có `week`. Đánh giá trẻ (`EduLessonQueryServiceImpl`) dùng bản hiệu lực này (FR-029).
- EDU-80 trong `requireCanSubmit` (sau 7387/7390): gửi `dossier` thiếu MT chủ đề ⇒ 400 **7396** `THEME_GOALS_NOT_COVERED`; gửi
  `semester` số 2 (học kỳ cuối) hoặc `dossier` của chủ đề bắt đầu muộn nhất thiếu MT của năm ⇒ 400 **7397**
  `YEAR_GOALS_NOT_COVERED`. Cả hai `data.details = [{ goalId, goalNo }]`, message liệt kê "MTn". Bản tuần để tính: chủ đề đang gửi
  dùng `day.content.week` nếu có; chủ đề khác dùng bản hiệu lực. Bỏ ngày nghỉ; ô gộp cả tuần, `goc.all` tính mọi ngày học.
- Học liệu (R9): khóa trùng `id` một thẻ ⇒ chữ ký theo `name` của thẻ; theme chưa có thẻ giữ cách khớp ô chữ cũ.
- `docs/api/openapi.yaml` là bản sinh từ code (`OpenApiSnapshotTest`); spec 006 không đổi chữ ký/DTO nên không đổi file đó.


## Header thích ứng — EDU-92 (Tiền 17/11/2026)

Tiền điều chỉnh tiếp 17/11/2026: thanh thao tác sát dưới header dùng chung, đứng trước thẻ lọc/tab; bỏ khoảng trống do tiêu đề ẩn. Quay lại (nếu có) ở trái, chi tiết/lưu/gửi/duyệt/xuất ở phải; chip/nút phụ vẫn nhóm trái. Giữ một hàng; thiếu chiều rộng thì gom vào menu ba gạch. Giữ quyền EDU-54/90, disabled và hộp xác nhận. Áp dụng năm/tổ, nhánh, chủ đề, tuần/ngày và cấu hình; không thay API/luồng nghiệp vụ. Thứ tự này thay bộ lọc/tab trước hàng nút của quyết định 12/11.

Ngoại lệ Tiền chốt tiếp 17/11/2026: trang Mở hạn/Kế hoạch quá hạn bỏ thanh header thao tác riêng; Mở hạn hàng loạt đặt sát bảng danh sách, giữ chọn nhiều dòng, mở từng dòng, quyền và hộp xác nhận.

Tiền điều chỉnh tiếp 17/11/2026 (ảnh tên Kế hoạch năm học khi cuộn): bỏ mọi tên ngắn của tài liệu/lớp/chủ đề/tuần tự hiện trong thanh thao tác khi cuộn. Tên trang vẫn ở breadcrumb/header chung; giữ nguyên trạng thái, nút, quyền và ghim thanh thao tác. Thay hành vi hiện tên ngắn lúc dính của quyết định 12/11.

### Hạn duyệt riêng (EDU-97, Tiền 19/11/2026)

- **EDU-109 (Tiền 23/11/2026) thay phần trên:** bỏ ngày duyệt thêm và N ngày gửi lại; tới hạn khóa ngay (gửi và duyệt); nhãn chung **Quá hạn** thay nhãn trạng thái; Hiệu trưởng mở hạn nhiều lần; nhắc 7 ngày + hằng ngày (web + email) cho người soạn hoặc người duyệt đúng lượt; quá hạn báo Hiệu trưởng hằng ngày; bỏ nhãn Ban hành trễ (chỉ Đã ban hành). (9) 24/11: một hạn hiệu lực chung cho gửi và duyệt (gia hạn gần nhất ?? hạn gốc), quá hạn = hôm nay ≥ hạn đó; bỏ submissionCutoff; gộp mở hạn; bỏ ngoại lệ lớp mở giữa năm.
- Nghiệp vụ đích, chưa triển khai: thêm số ngày xử lý Chờ duyệt do Hiệu trưởng cấu hình, độc lập với số ngày gửi lại khi bị trả lại trễ (EDU-94). Chỉ Hiệu trưởng có phân công hiệu lực được vào và thay đổi cấu hình kế hoạch giáo dục, gồm hai giá trị này (EDU-11). Hết hạn, chặn duyệt, ban hành và trả lại ở mọi bước, kể cả Hiệu trưởng.
- Hiệu trưởng mở lại hạn duyệt trên màn Kế hoạch quá hạn, nhập lý do và hạn mới, lưu lịch sử. Sau khi mở, người duyệt vẫn phải đúng lượt và không được tự duyệt. Hiệu trưởng thấy và mở hạn cho mọi hồ sơ đủ điều kiện dù không thuộc chuỗi duyệt. Màn Kế hoạch quá hạn mặc định hiện Tất cả và lọc được theo Quá hạn gửi (EDU-76) hoặc Quá hạn duyệt (EDU-97). Chi tiết tại spec 903.

EDU-98 (Tiền, 20/11/2026): danh mục, cấu hình, khung giáo án và nhóm tuổi nhận diện khi nhập file do BE cung cấp. BE khởi tạo dữ liệu chuẩn còn thiếu khi chạy lần đầu.

EDU-98 (20/11/2026). Bộ lọc nhóm tuổi dùng danh mục age_groups; ở Dự kiến chủ đề – chủ đề nhánh và các trang danh sách Kế hoạch giáo dục chủ đề, Kế hoạch giáo dục ngày (trang chi tiết không có hàng lọc, Tiền 26/11/2026), ô Nhóm tuổi hiện toàn bộ danh mục. Ô Lớp chỉ hiện các lớp được phép xem và trang báo Không tìm thấy lớp nếu nhóm đang chọn không có lớp phù hợp. Các màn chọn lớp khác chỉ hiện nhóm có lớp được phép xem. Mọi bộ lọc nhóm tuổi trong kế hoạch giáo dục gộp theo cặp tháng bắt đầu và kết thúc, khớp đúng cả hai đầu mút. Ô chọn hiển thị tên ngắn của nhóm tuổi đại diện cho khoảng tháng, dùng tên đầy đủ nếu thiếu tên ngắn. Chương trình Bộ lưu khoảng tháng trên dòng danh mục và truy vấn trực tiếp theo cặp tháng này. Nhóm trường tạo lại có cùng khoảng tháng vẫn dùng được chương trình tương ứng. Bảng edu_plan_defaults lưu config_reset và day_template.

Tiền 26/11/2026 — Trang chi tiết kế hoạch giáo dục chủ đề và ngày: (1) bỏ hàng lọc nhóm tuổi, lớp, học kỳ, chủ đề, tuần ở trang chi tiết, chỉ trang danh sách có lọc; (2) từ danh sách vào thẳng chủ đề đầu của học kỳ (kế hoạch giáo dục chủ đề) hoặc tuần đầu của chủ đề (kế hoạch giáo dục ngày), không còn trang tổng quan học kỳ; (3) đầu trang có bảng tiến độ: kế hoạch giáo dục chủ đề có thẻ "Học kỳ N" (trạng thái, hạn, nút Gửi duyệt học kỳ, bảng chủ đề › nhánh/tuần với tình trạng đã có / thiếu / chưa soạn, mỗi dòng mở đúng chỗ), kế hoạch giáo dục ngày báo thiếu theo EDU-112 (Tiền chốt 19/12/2026 (EDU-112, Spec 005 FR-007a) — Chi tiết kế hoạch giáo dục ngày chỉ hiện chữ đỏ “Chưa có nội dung” tại hoạt động trống khi soạn, cập nhật ngay khi nhập hoặc xóa, bỏ qua ngày nghỉ. Không hiện số đếm hoặc viền đỏ. Gửi duyệt dùng chung bước kiểm tra và thông báo lỗi với kế hoạch chủ đề. Ở chi tiết kế hoạch chủ đề, tuần và ngày, lỗi gửi duyệt và lý do bị chặn gửi hiển thị ngay dưới các tab, trước nội dung soạn, ngoài thanh thao tác cố định. Mỗi lỗi chỉ báo một lần, không mở hộp xác nhận gửi khi phát hiện lỗi. Ở chi tiết kế hoạch ngày, bấm Gửi duyệt khi thiếu nội dung sẽ cuộn và đặt tiêu điểm vào thông báo dưới các tab, giữ nguyên tuần và tab đang xem. Chỉ khi bấm vị trí lỗi trong thông báo mới mở hoạt động tương ứng, có hỏi trước khi chuyển tuần nếu còn thay đổi chưa lưu. Giữ nguyên trang danh sách, lưu nháp và điều kiện gửi.); (4) gửi duyệt vẫn theo đơn vị ở danh sách (gói học kỳ, hồ sơ chủ đề; EDU-74, EDU-109), thiếu thì nêu rõ chủ đề, tuần, ngày, mục kèm liên kết (gói học kỳ theo `missing` của BE; hồ sơ chủ đề theo lỗi 7390 `[{ date, section }]`). Đã bỏ các câu cũ về hàng lọc chung ở trang chi tiết và trang tổng quan học kỳ (tab học kỳ 1/2).

Tiền 26/11/2026 — Kế hoạch quá hạn: bỏ bộ lọc và cột "Loại quá hạn", bỏ cột "Số ngày quá hạn"; Mở hạn vẫn một thao tác cho cả quá hạn gửi lẫn duyệt (EDU-109 (9)). Tiền 19/12/2026 — Ở cả Quá hạn và Đã mở hạn, bấm dòng hoặc nhấn Enter/Space để xem chi tiết, bỏ nút Xem. Tích chọn và menu ⋯ không mở chi tiết. Chỉ Quá hạn có cột Thao tác với mục Mở hạn. Mở trang chi tiết có sẵn ở chế độ chỉ đọc (`?overdue=1`): kế hoạch năm/tổ đọc qua `GET /education-plans/goals/{id}?view=OVERDUE`, hồ sơ lớp qua `GET /education-plans/class-docs?view=OVERDUE&classId=` (chỉ Hiệu trưởng có phân công hiệu lực).

Tiền 28/11/2026 — EDU-109: chi tiết mở từ Kế hoạch quá hạn có nút **Mở hạn** cho cả kế hoạch năm học, kế hoạch giáo dục tổ, gói học kỳ và hồ sơ chủ đề khi BE trả quyền mở hạn. Tiền chốt 19/12/2026 (EDU-76, EDU-109): Khi mở chi tiết từ Kế hoạch quá hạn, cả kế hoạch năm học, tổ, chủ đề và ngày đều chỉ có nút Mở hạn theo quyền Hiệu trưởng, nội dung chỉ đọc. Hạn mới bắt buộc, lý do tùy chọn. Tại danh sách, mở từng dòng và hàng loạt vẫn bắt buộc lý do. Giữ nguyên điều kiện về ngày, lịch sử và thông báo. API unlock và action extend nhận thêm fromDetail=true khi mở ở chi tiết, mặc định false. Các thao tác soạn và duyệt vẫn bị khóa trong chế độ này.

Tiền 30/11/2026 — EDU-76/98/109/112: kiểm hạn gửi/duyệt độc lập với quyền lưu nháp của kế hoạch năm, tổ, gói học kỳ và hồ sơ chủ đề. `permissions.canEdit` của tài liệu lớp dựa trên quyền soạn, năm học, phiên bản và trạng thái hồ sơ chứa. Hạn gửi không chặn `saveClassDoc` đối với hồ sơ Nháp/Trả lại, kể cả hồ sơ tạo sẵn. `canSubmit` vẫn tắt khi quá hạn, API gửi hoặc ban hành trực tiếp vẫn trả 7389 cho năm/tổ, 7385 cho hồ sơ lớp.

Tiền 06/12/2026 — EDU-109 (cùng EDU-26): `GET /class-docs/overdue` và `/overdue-board` bỏ gói học kỳ, hồ sơ chủ đề Nháp/Trả lại của kế hoạch tổ đã có phiên bản mới ban hành (`isSuperseded`, lọc ở `unreleasedRootsWithMembers`); hồ sơ Chờ duyệt của bản cũ vẫn trả để Hiệu trưởng mở hạn duyệt. Thư tổng hợp quá hạn hằng ngày đã bỏ mọi hồ sơ của bản cũ từ trước. Test: `overdueListSkipsDraftsOfSupersededTeamPlan`.

Tiền 19/12/2026 — EDU-109 (10): đề nghị mở hạn. Class-doc: `POST /education-plans/class-docs/{kind}/{docKey}/actions` với `action=request_extension` (kết quả ở trường `extensionRequest`: `SENT`/`ALREADY_SENT`) (ghi chú tùy chọn ≤300 ký tự; người soạn khi Nháp/Trả lại, người duyệt đang tới lượt khi Chờ duyệt; chỉ khi hồ sơ chưa ban hành đã quá hạn). Kế hoạch năm/tổ: `POST /education-plans/goals/{planId}/extension-request`. Gửi thông báo `EDU_EXTEND_REQUEST` (web + email) tới Hiệu trưởng, đường dẫn tới chi tiết ở Kế hoạch quá hạn; chống trùng một lần mỗi hồ sơ mỗi ngày bằng `existsByUserIdAndTypeAndLink` (link có `d=<ngày>`), không bảng mới. Migration V289 thêm loại vào `ck_notifications_type`. BE trả cờ `canRequestExtension` (hồ sơ lớp: trên từng gốc; kế hoạch năm/tổ: `timeLock.canRequestExtension`) để Web chỉ hiện nút cho đúng người, không phải Hiệu trưởng.

Tiền 19/12/2026 — EDU-80: gửi gói học kỳ còn MT của chủ đề chưa được xếp vào ngày nào bị chặn (cả HK1, HK2): `actOnClassDoc` `submit` ném 7396 `THEME_GOALS_NOT_COVERED` kèm `data.details` gồm một dòng cho mỗi MT thiếu (`themeId`, `themeName`, `goalId`, `goalNo`, `label`) theo tuần của gói học kỳ, chạy trước kiểm MT của năm (7397) ở HK2; Web không mở hộp gửi mà hiện danh sách theo chủ đề. Chữ "dạy" ở thông báo MT đổi thành "xếp".

EDU-99 (Tiền, 20/11/2026): thông báo lỗi và kiểm tra dữ liệu dùng đỏ. Hướng dẫn, mục mới và kết quả đã xử lý dùng xanh lá. Lý do trả lại hiện chữ đỏ, không có nền hoặc khung đỏ.

Lịch sử duyệt (EDU-73/99): dùng cùng thẻ đóng/mở với các phần nội dung. Các sự kiện hiển thị theo thứ tự thời gian, có nhãn tiếng Việt, người thực hiện và thời gian nếu có. Sự kiện tự động hiển thị tên hệ thống khi thiếu người thực hiện và không đưa dữ liệu cấu hình vào ghi chú.

## Phiên bản điều chỉnh và danh sách phiên bản (EDU-112 — Tiền 25/11/2026)

- EDU-112 (Tiền 29/11/2026): hàng Chuyển chủ đề dùng `themeIds` của gói học kỳ và các tài liệu của lớp mà BE trả. Trang chủ đề và tuần giữ ngữ cảnh phiên bản đang xem và hộp xác nhận khi còn sửa chưa lưu. Hàng Chuyển tuần ở trang Kế hoạch giáo dục ngày dùng lịch kế hoạch tổ và tài liệu ngày có quyền xem để mở đúng tuần được chọn trong chủ đề đang mở. Hai hàng chuyển dùng nút một dòng; hàng chuyển tuần hiện số tuần và trạng thái. Gửi duyệt ở thanh thao tác trang chi tiết, bảng tiến độ chỉ hiện nếu bấm gửi mà phát hiện thiếu. Kế hoạch chủ đề gửi theo học kỳ, kế hoạch ngày gửi theo hồ sơ chủ đề.

Tiền chốt 19/12/2026 (EDU-78, EDU-79, EDU-112) — Trang Kế hoạch giáo dục ngày có tab Bảng phủ MT sau tuần cuối trong hàng Chuyển tuần, kể cả chủ đề một tuần. Màn hẹp chọn Bảng phủ MT trong ô Chọn tuần. Dùng chung bảng và bộ lọc của kế hoạch chủ đề cho tất cả tuần thuộc chủ đề đang mở. Người soạn xem bản tuần lưu mới nhất, người khác xem bản có hiệu lực. Bấm vào thứ trong bảng để mở tab Kế hoạch tuần ở trang ngày, đúng tuần và cột ngày trong phạm vi được xem. Giữ phiên bản và hỏi khi còn thay đổi chưa lưu.

- Tạo phiên bản: kế hoạch năm học và kế hoạch tổ dùng chung `POST /goals/{id}/versions` (`EduYearPlanServiceImpl.createVersion`, bỏ chặn TEAM); cờ `canCreateVersion` = có quyền soạn, bản ban hành mới nhất, chuỗi không còn bản dở, chưa khóa theo năm học. Gói học kỳ, hồ sơ chủ đề giữ thao tác `revise` / cờ `canRevise` (khóa từ đầu học kỳ / đầu chủ đề, EDU-76).
- Ban hành muộn (EDU-72, EDU-112 (3)): `EduTeamUpdateGenerator.updateAfterPublication` tạo bản cập nhật tổ cả khi tổ đã khóa theo thời gian (bản mới quá hạn, HT mở hạn EDU-109 (9)); `reconcileTeamUpdates` chạy khi khởi động để đối soát bù, không tạo trùng.
- Danh sách: `GET /class-docs/summary` trả thêm `releases`, `everReleased`; tham số `currentOnly` loại hồ sơ có `yearPlanId` là kế hoạch tổ đã bị thay thế (`EduClassDocRepository.findSummaryPage`, `SUMMARY_PAGE_WHERE`; id tổ bị thay thế tính qua `findDistinctYearPlanIds` + `isSuperseded`).
- Bản ban hành cũ: `GET /class-docs/releases/{id}` cho mọi người xem được lớp (HT, PHT xem mọi bản cũ, mới — EDU-112 (5)).
- FE: `ClassDocListPage` (route `/education/theme-plans`, `/education/day-plans`), feature doc `CareNest_FE/docs/features/education-plan-version-lists.md`.

## RAG soạn kế hoạch giáo dục — bước (a): nạp kho + tìm thử (G94-467, Tiền duyệt thiết kế 25/11/2026)

- V195 (Tiền chốt 25/11/2026, EDU-98): dòng lĩnh vực con/nhóm/mục tiêu của kế hoạch trỏ danh mục Bộ khác khoảng tháng nhóm tuổi (nhà trẻ 25–36 tạo trước V176 trỏ nguồn 24–36) được gỡ liên kết, giữ chữ ⇒ thành dòng tự soạn; nhóm không có nguồn Bộ cùng khoảng tháng thì không lọc/lấy từ Bộ.
- Bảng `edu_rag_chunks` (V194): mẩu tham khảo `mt` (YCCĐ), `activity`, `lesson`; nguồn SEED (tài liệu trường), WEB (giáo án web, nhãn tham khảo), ISSUED (kế hoạch đã ban hành — chưa nạp ở bước a).
- `service/eduplan/impl/rag/EduRagSeedLoader`: khi khởi động, nguồn nào chưa có trong bảng thì nạp từ `src/main/resources/edu/rag/*.jsonl` (chỉ lưu chữ + hash, không gọi AI), rồi chạy `EduRagIndexer` ở luồng nền.
- `EduRagIndexer`: embed lười theo lô 50 bằng `EmbeddingClient` (env `AI_EMBEDDING_MODEL=gemini-embedding-001`, `AI_EMBEDDING_DIMENSIONS=768`, `AI_EMBEDDING_API_KEY`); mẩu chưa có vector, khác model hoặc hash lệch thì embed lại; AI tắt/lỗi ⇒ bỏ qua, lần sau làm tiếp. Chưa dùng taskType RETRIEVAL_* của Gemini.
- `EduRagRetriever.retrieve(query, types, k, minSim)`: embed câu hỏi, lấy 20 mẩu gần nhất (cosine pgvector), điểm = sim × 0,8 nếu WEB, cộng 0,05 khi khớp độ tuổi/mã trong câu hỏi, bỏ dưới 0,5, trả top k. Không lọc cứng theo tuổi/chủ đề/lĩnh vực. Không có vector hoặc AI tắt ⇒ tìm từ khóa (từ đơn + cặp từ) trên `content`.
- API thử: `GET /education-plans/ai/rag/search?q=&type=mt|activity|lesson&k=` (HT, PHT, GV); type lạ ⇒ 400, k kẹp 1..20.
- Dữ liệu WEB tạo bằng `rag_handoff/make_web_chunks.py` (ngoài repo): bỏ người soạn, tên trường, địa danh (gom từ cả 150 giáo án), dòng ngày ký; toàn văn ở `meta.fullText`.
- Bước b, c (EDU-113): `EduAiServiceImpl.suggestActivities` tìm RAG một lần (chủ đề + chữ MT, activity/lesson, k=8), ghép "Tham khảo [id] …" vào prompt; AI trả `from`, server bỏ gợi ý có `from` lạ, trả `Activity.ref {id,title,url}`. `suggestLessonSteps` tìm 2 bài dạy (lesson), trả `LessonSteps.refs`. RAG lỗi ⇒ gợi ý không tham khảo. FE hiện `RagRefLine` ("Tham khảo: …", link bài web). Chưa nạp kế hoạch đã ban hành (ISSUED).
- Test: `EduRagSeedLoaderTest`, `EduRagIndexerTest`, `EduRagRetrieverTest` (đơn vị); chưa có test pgvector cho `similarTo`.

**Tiền 28/11/2026:** danh sách Kế hoạch giáo dục chủ đề và Kế hoạch giáo dục ngày bỏ cột Thao tác (nút Chỉnh sửa/Xem), bấm dòng để mở như kế hoạch tổ. Trang chi tiết chủ đề, tuần và giáo án ngày mở ở chế độ xem; đầu trang có nút **Chỉnh sửa** (chưa có tài liệu: **Soạn**), bấm một lần là sửa được mọi tab của phần đó (chủ đề gồm các tuần; ngày gồm các tuần/ngày) cho tới khi Hủy hoặc về danh sách; **Hủy** về chế độ xem, còn thay đổi chưa lưu thì hỏi. Thay phần "luôn ở chế độ sửa" (13/11) và cột Thao tác (14/11) ở hai danh sách này.

- EDU-116 (28–29/11/2026): xóa phiên bản điều chỉnh. Năm/tổ: `DELETE /education-plans/goals/{id}` với `versionNo > 1` chỉ cho người có sự kiện `CREATE_VERSION` của chính bản đó, khi Nháp/Trả lại (xóa mềm; V212 cho tạo lại số phiên bản bản tổ). Bản tổ hệ thống tự mở hoặc đã nhận nguồn năm thay thế không xóa được. `permissions.canDelete` và API dùng cùng điều kiện. Chủ đề/ngày: action `discard_revision` trên gói/hồ sơ gốc, người mở `revise` lần cuối, khi gốc Nháp/Trả lại: nội dung tài liệu con về bản chụp ban hành gần nhất, trạng thái Đã ban hành, tài liệu lập mới trong lúc điều chỉnh bị xóa; cờ `canDiscardRevision`. Không hoàn tác lịch chủ đề nhánh và học liệu đính kèm.

- **Chốt 10/12/2026, đang triển khai (EDU-14, EDU-98, EDU-111):** tổ ban hành chép sẵn chủ đề nhánh cho từng lớp; ghi chú theo nhánh; bản tuần sửa trong hồ sơ ngày lưu riêng; bản điều chỉnh không chép học liệu, đánh giá trẻ. Kế hoạch: `plans/2026-12-10-thiet-ke-lai-db-khgd.md` (ngoài repo).

- **V269 (10/12/2026):** nhánh của lớp lưu thẳng `edu_branches.classroom_id`; `edu_branch_calendars` thành view chỉ đọc (không trạng thái, phiên bản riêng; khóa vẫn theo gói học kỳ/hồ sơ ngày); tổ ban hành thì `EduClassRootSeeder` chép nhánh cho lớp chưa có gì.

- **V270 (10/12/2026):** trạng thái và duyệt của hồ sơ lớp nằm ở `edu_plan_documents`; bảng `edu_semester_packages`, `edu_day_dossiers` bỏ, thay bằng view cùng tên; kế hoạch chủ đề/tuần ứng dụng đọc ghi qua `edu_theme_plan_docs`, `edu_week_plan_docs`. Nghiệp vụ không đổi.

- **V271–V272 (10/12/2026):** V271 chép lại nhánh của tổ cho lớp bị trống sau V269. V272 bỏ bảng `edu_class_doc_releases`: bản ban hành là dòng RELEASE trong `edu_plan_documents`, đọc ghi qua view cùng tên. Nghiệp vụ không đổi.

- **V273–V274 (10/12/2026):** kế hoạch năm/tổ lưu duyệt ở `edu_plan_documents` (view `edu_year_plan_docs`, `edu_team_plan_docs`); lịch sử mọi hồ sơ ở `edu_plan_events`. Nghiệp vụ không đổi. Sơ đồ DB thật: tab 21 của `ke_hoach_giao_duc_db_gop.drawio`.

- **V275–V278 (D27, D28, 11/12/2026):** bỏ hết view hồ sơ và hàm ghi qua view; entity Java (`EduClassDoc` SINGLE_TABLE, `EduYearPlan`/`EduTeamPlan` + `@SecondaryTable`, `EduClassDocRelease`, `EduResourceAttachment`) ghi thẳng `edu_plan_documents` + bảng riêng. Lịch nhánh lớp và giáo án tuần không phải entity: `EduClassDocLockingImpl` / `EduDayPlanStore` đọc ghi bằng SQL (giáo án tuần = dòng ngày + dòng tuần hồ sơ ngày, D13). Lịch sử hồ sơ lớp ghi gộp một lần trước commit (`EduClassDocHistory`). Nhãn hành động, màu, nhãn vai trò suy từ enum, không lưu DB. Nghiệp vụ không đổi.

## Mở hạn bản điều chỉnh quá hạn (EDU-112 mục 3, Tiền chốt 14/12/2026)

Hiệu trưởng được mở hạn cho phiên bản điều chỉnh chưa ban hành đã quá hạn của cả bốn loại (năm học, tổ, kế hoạch giáo dục chủ đề theo học kỳ, kế hoạch giáo dục ngày theo chủ đề), kể cả Nháp/Trả lại hoặc Chờ duyệt có bản cũ đã ban hành. Bản cũ giữ nguyên hiệu lực. Không mở lại chính bản đã ban hành. Giữ điều kiện về nguồn tổ hiện hành, năm học, lý do và hạn mới theo EDU-109. EduDeadline.Info.canExtend xét trạng thái hiện tại và nguồn tổ cho cả canExtend, reviewDeadline.canReopen và hai thao tác mở hạn của hồ sơ lớp. Bảng và thông báo quá hạn bao gồm bản điều chỉnh dù đã có lần ban hành. Nguồn tổ cũ chỉ giữ hồ sơ Chờ duyệt.

Tiền 19/12/2026 — EDU-73/109/110: Trang chủ theo quyền thực tế, tách gói học kỳ và hồ sơ ngày. Với hồ sơ ngoài quyền soạn/duyệt, Hiệu trưởng chỉ thấy số tổng hợp và lối vào Kế hoạch quá hạn, PHT không thấy nháp ngoài quyền. Trang chủ không hiển thị thông báo MT chưa xếp hoặc đã xếp đủ. Vẫn hiện trạng thái hồ sơ, hạn và các mục khác còn thiếu. Kiểm tra MT khi gửi giữ nguyên EDU-80. EDU-80: Khi gửi HK2, nếu thiếu MT năm (7397), Web hiện ngay dòng đỏ “Năm học còn mục tiêu chưa được xếp: …” trước khi mở hộp gửi, không hiện thông báo nổi. Giữ thứ tự kiểm 7396 trước 7397. Danh sách gọn trả deadlineState, daysLeft. Chi tiết semester DRAFT trả unplacedCount cho người soạn (tính từng cặp chủ đề và MT).

EDU-112 (Tiền 19/12/2026) — Dưới tên hồ sơ, ghi phiên bản nguồn và phiên bản hồ sơ trên một dòng màu xanh, ngăn cách bằng dấu chấm giữa (·) và dùng chữ viết tắt (Tiền 19/12/2026). Danh sách tổ ghi “KHNH phiên bản 1 · KHT phiên bản 2”. Danh sách chủ đề ghi “KHT phiên bản 2 · KHCD phiên bản 1”. Nếu hồ sơ tổ cũ không liên kết kế hoạch năm thì chỉ ghi phiên bản KHT. Chỉ dùng “Hiện hành” và “Bản cũ” trong bộ lọc, không ghi trên từng dòng. Trạng thái duyệt hiển thị riêng. Danh sách kế hoạch ngày ghi một dòng màu xanh “KHCD phiên bản 1 · KH ngày phiên bản 1”, không ghi nhãn Bản cũ hay Hiện hành trên dòng. Dùng bản chủ đề đã ban hành của cùng lớp, kế hoạch tổ và học kỳ tại thời điểm ban hành bản ngày, hoặc bản chủ đề đang có hiệu lực nếu bản ngày chưa ban hành. Với hồ sơ ngày cũ có gói tương ứng nhưng chưa có lần ban hành tại thời điểm đó, ghi phiên bản đầu của gói, không thêm chữ “Nháp”. Việc hiển thị không thay đổi điều kiện tạo mới theo EDU-118. API danh sách tổ trả `curriculumSourceVersion` của KHNH nguồn. API danh sách ngày trả `semesterVersion` trên hồ sơ ngày và từng phần tử `releases`. Dùng `yearPlanVersion` của nguồn và `releases` của gói. Cờ `superseded` vẫn dùng để lọc.

EDU-109 (10), Tiền 19/12/2026 — Khi bấm Đề nghị mở hạn, kiểm tra thông báo của hồ sơ trong ngày trước khi mở hộp nhập lý do. Nếu đã gửi, báo ngay “Hôm nay đã gửi đề nghị mở hạn cho kế hoạch này” và không mở hộp. Khi gửi vẫn kiểm tra trùng lần nữa. GET `/education-plans/goals/{planId}/extension-request` và `/education-plans/class-docs/{kind}/{docKey}/extension-request` trả boolean theo quyền người đề nghị. Không ghi thêm trạng thái.
