package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class EduClassDocBranchCompareTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    private ObjectNode stored() {
        // Lịch nhánh dựng từ bảng nhánh (V263): số kiểu long, ghi chú rỗng là ""
        ObjectNode b = mapper.createObjectNode();
        b.put("key", "k1");
        b.put("themeId", 829L);
        b.put("sourceTemplateId", 1621L);
        b.put("name", "Gia đình thân yêu");
        b.put("startDate", "2026-12-14");
        b.put("endDate", "2026-12-18");
        b.put("note", "");
        return b;
    }

    @Test
    void unchangedBranchSentBackIsTheSameEvenWithIntNumbers() {
        ObjectNode sent = (ObjectNode) mapper.readTree(
                "{\"note\":\"\",\"endDate\":\"2026-12-18\",\"startDate\":\"2026-12-14\",\"name\":\"Gia đình thân yêu\","
                        + "\"sourceTemplateId\":1621,\"themeId\":829,\"key\":\"k1\"}");
        assertThat(EduClassDocServiceImpl.sameBranch(stored(), sent)).isTrue();
    }

    @Test
    void renamedOrMovedBranchIsAChange() {
        assertThat(EduClassDocServiceImpl.sameBranch(stored(), stored().put("name", "Tên mới")))
                .isFalse();
        assertThat(EduClassDocServiceImpl.sameBranch(stored(), stored().put("startDate", "2026-12-21")))
                .isFalse();
        assertThat(EduClassDocServiceImpl.sameBranch(stored(), stored().put("note", "Ghi chú")))
                .isFalse();
    }

    @Test
    void addedOrRemovedBranchIsAChange() {
        assertThat(EduClassDocServiceImpl.sameBranch(stored(), null)).isFalse();
        assertThat(EduClassDocServiceImpl.sameBranch(null, stored())).isFalse();
        assertThat(EduClassDocServiceImpl.sameBranch(null, null)).isTrue();
    }
}
