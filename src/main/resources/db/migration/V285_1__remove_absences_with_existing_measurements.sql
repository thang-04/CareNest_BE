-- HLT-13: Khi đóng đợt, phiếu đã ghi (kể cả nháp) được ưu tiên hơn dấu vắng cũ.
-- V286 chuyển các dấu vắng còn lại sang health_measurements, mỗi trẻ một dòng trong từng đợt.
DELETE FROM health_check_absences a
USING health_measurements m
WHERE m.child_id = a.child_id
  AND m.campaign_id = a.campaign_id;
