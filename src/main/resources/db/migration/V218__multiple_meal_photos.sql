ALTER TABLE meal_photos DROP CONSTRAINT IF EXISTS uk_meal_photos;
ALTER TABLE meal_photos ADD COLUMN IF NOT EXISTS capture_id UUID;
CREATE UNIQUE INDEX IF NOT EXISTS uk_meal_photos_capture
    ON meal_photos (campus_id, photo_date, session, capture_id);
