-- NUT-21: một mẫu lưu gồm nhiều món, mỗi món có khối lượng, dụng cụ chứa, nhiệt độ (Mẫu 5) ⇒ trả lại bảng con
-- food_sample_dishes thay cho mảng food_samples.dish_ids (V83) cộng mảng JSON food_samples.dish_details (V86).
-- Ghi chú món chưa ghi lưu chuỗi rỗng như cũ.
CREATE TABLE food_sample_dishes (
    sample_id   BIGINT       NOT NULL REFERENCES food_samples (id) ON DELETE CASCADE,
    dish_id     BIGINT       NOT NULL REFERENCES dishes (id),
    weight      VARCHAR(50)  NOT NULL DEFAULT '',
    container   VARCHAR(100) NOT NULL DEFAULT '',
    temperature VARCHAR(50)  NOT NULL DEFAULT '',
    CONSTRAINT food_sample_dishes_pkey PRIMARY KEY (sample_id, dish_id)
);
CREATE INDEX idx_food_sample_dishes_dish ON food_sample_dishes (dish_id);

INSERT INTO food_sample_dishes (sample_id, dish_id, weight, container, temperature)
SELECT s.id, d.dish_id,
       left(coalesce(x.item ->> 'weight', ''), 50),
       left(coalesce(x.item ->> 'container', ''), 100),
       left(coalesce(x.item ->> 'temperature', ''), 50)
FROM food_samples s
CROSS JOIN LATERAL unnest(s.dish_ids) AS d (dish_id)
LEFT JOIN LATERAL (SELECT e AS item FROM jsonb_array_elements(s.dish_details) e
                   WHERE (e ->> 'dishId')::BIGINT = d.dish_id LIMIT 1) x ON TRUE
WHERE EXISTS (SELECT 1 FROM dishes dd WHERE dd.id = d.dish_id)
ON CONFLICT (sample_id, dish_id) DO NOTHING;

ALTER TABLE food_samples DROP COLUMN dish_ids;
ALTER TABLE food_samples DROP COLUMN dish_details;
