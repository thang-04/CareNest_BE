-- "Cần cố gắng" đã bỏ (OBS-15, 04/11/2026); V74 đã chuyển dữ liệu sang goals_not_met. Chuyển lại phòng còn sót rồi xóa cột.
UPDATE daily_activity_results
SET goals_not_met = CASE
                        WHEN goals_not_met IS NULL OR goals_not_met = '' THEN goals_effort
                        ELSE goals_not_met || ',' || goals_effort
                    END,
    goals_effort = ''
WHERE goals_effort IS NOT NULL AND goals_effort <> '';

ALTER TABLE daily_activity_results DROP COLUMN goals_effort;
