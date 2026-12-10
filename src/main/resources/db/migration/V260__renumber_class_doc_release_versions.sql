-- Phiên bản của gói học kỳ / hồ sơ chủ đề = lần ban hành thứ n (1, 2, 3...), không còn là bộ đếm khóa lạc quan.
-- Hai bước để không vướng unique (owner, dossier_version) giữa chừng.
UPDATE edu_class_doc_releases SET dossier_version = -id;

UPDATE edu_class_doc_releases r
SET dossier_version = n.rn
FROM (SELECT id,
             ROW_NUMBER() OVER (PARTITION BY semester_package_id, day_dossier_id ORDER BY released_at, id) AS rn
      FROM edu_class_doc_releases) n
WHERE n.id = r.id;
