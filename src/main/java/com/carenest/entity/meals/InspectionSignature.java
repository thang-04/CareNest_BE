package com.carenest.entity.meals;

import java.time.Instant;

/**
 * Chốt biên bản (INS-03): tài khoản bấm chốt ({@code signedBy}, {@code signedByName}), tên in ở ô người ký
 * ({@code signerName}, null ⇒ để trống cho trường ký tay trên bản in) và phiên bản biên bản được chốt.
 */
public record InspectionSignature(
        Long signedBy, String signedByName, String signerName, Instant signedAt, int documentVersion) {}
