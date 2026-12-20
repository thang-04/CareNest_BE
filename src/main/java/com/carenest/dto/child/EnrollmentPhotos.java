package com.carenest.dto.child;

import com.carenest.dto.common.ImageContent;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/** Tệp đã kiểm, index chỉ có nghĩa trong cùng một request tiếp nhận. */
public record EnrollmentPhotos(ImageContent child, Map<Integer, ImageContent> guardians) {
    public EnrollmentPhotos {
        guardians = Map.copyOf(guardians);
    }

    public Map<String, String> previews() {
        Map<String, String> images = new HashMap<>();
        if (child != null) images.put("child", thumbnail(child));
        guardians.forEach((index, image) -> images.put("guardian" + index, thumbnail(image)));
        return images;
    }

    private static String thumbnail(ImageContent image) {
        byte[] bytes = image.content();
        String type = image.contentType();
        // WEBP đã được kiểm nội dung, trình duyệt thu nhỏ vì JDK không có bộ giải mã.
        if (!type.equals("image/webp")) {
            try {
                BufferedImage original = ImageIO.read(new ByteArrayInputStream(bytes));
                double scale = Math.min(1, 96.0 / Math.max(original.getWidth(), original.getHeight()));
                int width = Math.max(1, (int) (original.getWidth() * scale));
                int height = Math.max(1, (int) (original.getHeight() * scale));
                var small = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                var graphics = small.createGraphics();
                try {
                    graphics.setRenderingHint(
                            RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(original, 0, 0, width, height, null);
                } finally {
                    graphics.dispose();
                }
                var output = new ByteArrayOutputStream();
                ImageIO.write(small, "png", output);
                type = "image/png";
                bytes = output.toByteArray();
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }
        return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }
}
