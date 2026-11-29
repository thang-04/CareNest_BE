package com.carenest.config;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("carenest.recovery")
public record ParentRecoveryProperties(String secret) {
    public boolean enabled() {
        return secret != null && secret.length() >= 32;
    }

    public boolean accepts(String supplied) {
        return enabled()
                && supplied != null
                && MessageDigest.isEqual(
                        secret.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }

    public String bucketHash(String bucket, int slot) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String key = "parent-recovery:" + bucket + ":" + slot;
            return HexFormat.of().formatHex(mac.doFinal(key.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Cannot protect recovery rate limits", ex);
        }
    }

    @Override
    public String toString() {
        return "ParentRecoveryProperties[enabled=" + enabled() + "]";
    }
}
