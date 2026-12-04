package com.carenest.dto.meals;

/**
 * Chốt biên bản (INS-03): {@code signerName} là tên in ở ô người ký; bỏ trống ⇒ bản in chừa chỗ để trường ký tay. Độ dài
 * kiểm ở service để trả mã lỗi riêng.
 */
public record InspectionSignRequest(String signerName) {}
