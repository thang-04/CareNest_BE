# Bổ sung NUT-07: dự trù cả trường

CONFIRMED — user chốt và duyệt ngày 30/11/2026.

PHT phụ trách dinh dưỡng có MENU_MANAGE được lập dự trù cho cả trường, với phân công BGH còn hiệu lực. STOCK_MANAGE tiếp tục cho phép thao tác dự trù ở cơ sở trong phạm vi được giao. Quyền nhập kho và kiểm nhận không mở rộng theo MENU_MANAGE.

Dự trù vẫn lưu riêng từng cơ sở. Từ ngày cân đối, BE chọn bản mới nhất có kỳ chứa ngày theo cùng tiêu chí findCovering của kiểm nhận. Không có thì xem trước kỳ tuần đang chọn. Lập bổ sung phải kiểm tra lại trong transaction và giữ bản có sẵn; mỗi cơ sở độc lập để có thể báo thành công một phần.

Tổng cả trường là lượng hàng tươi của các bản được chọn, chỉ cộng các ngày nằm trong kỳ đang xem. Không cộng hàng khô của các kỳ khác nhau; hàng khô hiển thị theo từng bản gốc. Bản xem trước được ghi rõ chưa lưu, không coi là đã có dự trù. Các điều kiện cân đối lần 1, không lập kỳ quá khứ của NUT-07/NUT-12 giữ nguyên.
