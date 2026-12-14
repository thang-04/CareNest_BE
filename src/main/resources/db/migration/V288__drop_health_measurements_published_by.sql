-- Thiết kế 16 bảng (Giáp, 14/12/2026): lưu/kết luận kết quả là công bố cho phụ huynh, không cần lưu người công bố;
-- published_at giữ để biết phiếu đã công bố hay còn nháp.
ALTER TABLE health_measurements DROP COLUMN published_by;
