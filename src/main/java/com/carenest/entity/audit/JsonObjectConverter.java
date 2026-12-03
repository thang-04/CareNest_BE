package com.carenest.entity.audit;

import jakarta.persistence.AttributeConverter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Ghi chi tiết riêng của một loại nhật ký vào cột jsonb {@code audit_events.changes}. Chuỗi rỗng hoặc null đọc thành
 * null.
 */
public abstract class JsonObjectConverter<T> implements AttributeConverter<T, String> {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final Class<T> type;

    protected JsonObjectConverter(Class<T> type) {
        this.type = type;
    }

    @Override
    public String convertToDatabaseColumn(T value) {
        return value == null ? "{}" : MAPPER.writeValueAsString(value);
    }

    @Override
    public T convertToEntityAttribute(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return MAPPER.readValue(value, type);
    }
}
