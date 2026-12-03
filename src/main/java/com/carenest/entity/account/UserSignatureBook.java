package com.carenest.entity.account;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Converter;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sổ chữ ký của một tài khoản: chỉ map cột {@code id} và {@code signatures} của {@code user_accounts} để module chữ ký
 * ghi danh sách mà không đụng các cột tài khoản khác. Luôn có đúng một ảnh mặc định khi còn ảnh.
 */
@Getter
@Entity
@Table(name = "user_accounts")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserSignatureBook {

    /** Mặc định trước, rồi mới nhất trước. */
    private static final Comparator<UserSignature> MINE_ORDER = Comparator.comparing(UserSignature::defaultSignature)
            .reversed()
            .thenComparing(UserSignature::id, Comparator.reverseOrder());

    @Converter
    public static class SignaturesConverter implements AttributeConverter<List<UserSignature>, String> {
        private static final JsonMapper MAPPER = JsonMapper.builder().build();

        @Override
        public String convertToDatabaseColumn(List<UserSignature> values) {
            return MAPPER.writeValueAsString(values == null ? List.of() : values);
        }

        @Override
        public List<UserSignature> convertToEntityAttribute(String value) {
            if (value == null || value.isBlank()) {
                return List.of();
            }
            return List.copyOf(MAPPER.readValue(value, new TypeReference<List<UserSignature>>() {}));
        }
    }

    @Id
    private Long id;

    @Getter(AccessLevel.NONE)
    @Convert(converter = SignaturesConverter.class)
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private List<UserSignature> signatures = List.of();

    public List<UserSignature> mine() {
        return signatures.stream().sorted(MINE_ORDER).toList();
    }

    public Optional<UserSignature> find(Long signatureId) {
        return signatures.stream().filter(s -> s.id().equals(signatureId)).findFirst();
    }

    public int count() {
        return signatures.size();
    }

    /** Thêm ảnh; ảnh đầu tiên hoặc khi được yêu cầu thì thành mặc định, bỏ mặc định của ảnh cũ. */
    public UserSignature add(String storageKey, String contentType, int sizeBytes, boolean makeDefault, Instant at) {
        boolean isDefault = makeDefault || signatures.isEmpty();
        long nextId = signatures.stream().mapToLong(UserSignature::id).max().orElse(0) + 1;
        UserSignature added = UserSignature.of(nextId, storageKey, contentType, sizeBytes, isDefault, at);
        List<UserSignature> next = new ArrayList<>();
        signatures.forEach(s -> next.add(isDefault ? s.withDefault(false) : s));
        next.add(added);
        signatures = List.copyOf(next);
        return added;
    }

    public Optional<UserSignature> makeDefault(Long signatureId) {
        if (find(signatureId).isEmpty()) {
            return Optional.empty();
        }
        signatures = signatures.stream()
                .map(s -> s.withDefault(s.id().equals(signatureId)))
                .toList();
        return find(signatureId);
    }

    /** Xóa ảnh; xóa ảnh mặc định thì ảnh mới nhất còn lại thành mặc định để luôn có sẵn một ảnh để ký. */
    public Optional<UserSignature> remove(Long signatureId) {
        Optional<UserSignature> removed = find(signatureId);
        if (removed.isEmpty()) {
            return removed;
        }
        List<UserSignature> rest =
                signatures.stream().filter(s -> !s.id().equals(signatureId)).toList();
        if (removed.get().defaultSignature() && !rest.isEmpty()) {
            Long newest = rest.stream().mapToLong(UserSignature::id).max().getAsLong();
            rest = rest.stream().map(s -> s.withDefault(s.id().equals(newest))).toList();
        }
        signatures = List.copyOf(rest);
        return removed;
    }
}
