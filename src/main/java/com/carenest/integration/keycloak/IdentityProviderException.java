package com.carenest.integration.keycloak;

import com.carenest.utils.enums.IdentityProviderErrorReason;
import lombok.Getter;

@Getter
public class IdentityProviderException extends RuntimeException {

    private final IdentityProviderErrorReason reason;
    /** REJECTED: dữ liệu bị từ chối (NAME = họ tên, PASSWORD = mật khẩu); null = không xác định được. */
    private final RejectedField rejectedField;

    public IdentityProviderException(IdentityProviderErrorReason reason, String message, Throwable cause) {
        this(reason, null, message, cause);
    }

    public IdentityProviderException(
            IdentityProviderErrorReason reason, RejectedField rejectedField, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.rejectedField = rejectedField;
    }

    public enum RejectedField {
        NAME,
        PASSWORD
    }
}
