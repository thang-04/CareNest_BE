package com.carenest.repository.eduplan;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Đáp án lấy từ edu_split_day_week / edu_merge_day_week (V258) trên cùng bản tuần mẫu: bản Java phải khớp. */
class EduDayWeekCodecTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    private static final String WEEK =
            "{\"aims\":\"Mục đích tuần\",\"prep\":\"Chuẩn bị\",\"days\":[{\"date\":\"2027-01-18\",\"title\":\"Chào cờ\",\"teacher\":\"x\"},{\"date\":\"2027-01-19\",\"act\":\"Vẽ\"},{\"date\":\"2027-01-20\",\"act\":\"\"},{\"date\":\"2027-01-21\"},{\"date\":\"2027-01-22\",\"act\":\"Hát\"}],\"dayGoals\":[[\"1\"],[],[\"2\",\"3\"],null,[]],\"grid\":{\"hoc\":{\"label\":\"Học\",\"days\":[\"A\",\"\",{\"id\":\"u1\",\"text\":\"C\"},\"D\",null]},\"an\":{\"label\":\"Ăn\"}},\"picks\":{\"hoc.0\":[{\"cardId\":\"k\",\"goalIds\":[\"7\"]}],\"hoc.3\":[],\"choi\":[1]},\"unlinked\":{\"hoc.4\":[\"z\"],\"x\":1},\"week\":{\"cards\":[]}}";
    private static final String SPLIT =
            "{\"days\": {\"0\": {\"day\": {\"date\": \"2027-01-18\", \"title\": \"Chào cờ\", \"teacher\": \"x\"}, \"grid\": {\"hoc\": \"A\"}, \"goals\": [\"1\"], \"picks\": {\"hoc.0\": [{\"cardId\": \"k\", \"goalIds\": [\"7\"]}]}}, \"1\": {\"day\": {\"act\": \"Vẽ\", \"date\": \"2027-01-19\"}}, \"2\": {\"grid\": {\"hoc\": {\"id\": \"u1\", \"text\": \"C\"}}, \"goals\": [\"2\", \"3\"]}, \"3\": {\"grid\": {\"hoc\": \"D\"}}, \"4\": {\"day\": {\"act\": \"Hát\", \"date\": \"2027-01-22\"}, \"unlinked\": {\"hoc.4\": [\"z\"]}}}, \"weekPart\": {\"aims\": \"Mục đích tuần\", \"grid\": {\"an\": {\"label\": \"Ăn\"}, \"hoc\": {\"label\": \"Học\"}}, \"prep\": \"Chuẩn bị\", \"week\": {\"cards\": []}, \"picks\": {\"choi\": [1]}, \"unlinked\": {\"x\": 1}}, \"weekShape\": {\"days\": [null, null, {\"act\": \"\", \"date\": \"2027-01-20\"}, {\"date\": \"2027-01-21\"}, null], \"grid\": {\"hoc\": [null, \"\", null, null, null]}, \"picks\": {\"hoc.0\": null, \"hoc.3\": []}, \"dayGoals\": [null, [], null, null, []], \"unlinked\": {\"hoc.4\": null}}}";
    private static final String MERGED =
            "{\"aims\": \"Mục đích tuần\", \"days\": [{\"date\": \"2027-01-18\", \"title\": \"Chào cờ\", \"teacher\": \"x\"}, {\"act\": \"Vẽ\", \"date\": \"2027-01-19\"}, {\"act\": \"\", \"date\": \"2027-01-20\"}, {\"date\": \"2027-01-21\"}, {\"act\": \"Hát\", \"date\": \"2027-01-22\"}], \"grid\": {\"an\": {\"label\": \"Ăn\"}, \"hoc\": {\"days\": [\"A\", \"\", {\"id\": \"u1\", \"text\": \"C\"}, \"D\", null], \"label\": \"Học\"}}, \"prep\": \"Chuẩn bị\", \"week\": {\"cards\": []}, \"picks\": {\"choi\": [1], \"hoc.0\": [{\"cardId\": \"k\", \"goalIds\": [\"7\"]}], \"hoc.3\": []}, \"dayGoals\": [[\"1\"], [], [\"2\", \"3\"], null, []], \"unlinked\": {\"x\": 1, \"hoc.4\": [\"z\"]}}";

    @Test
    void splitMatchesSqlFunction() {
        assertThat(EduDayWeekCodec.split(mapper.readTree(WEEK))).isEqualTo(mapper.readTree(SPLIT));
    }

    @Test
    void mergeOfSplitRestoresTheWeek() {
        ObjectNode split = EduDayWeekCodec.split(mapper.readTree(WEEK));
        ObjectNode parts = mapper.createObjectNode();
        for (int i = 0; i < 5; i++) {
            JsonNode day = split.path("days").path(String.valueOf(i));
            ObjectNode part = day.isObject() ? ((ObjectNode) day).deepCopy() : mapper.createObjectNode();
            if (i == 0) {
                part.set("weekPart", split.get("weekPart"));
                part.set("weekShape", split.get("weekShape"));
            }
            parts.set(String.valueOf(i), part);
        }
        assertThat(EduDayWeekCodec.merge(parts)).isEqualTo(mapper.readTree(MERGED));
        assertThat(EduDayWeekCodec.merge(parts)).isEqualTo(mapper.readTree(WEEK));
    }

    @Test
    void blankCellsAndTemplateTitlesAreNotInput() {
        assertThat(EduDayWeekCodec.hasInput(mapper.readTree("{\"date\":\"2027-01-18\",\"id\":\"x\"}")))
                .isFalse();
        assertThat(EduDayWeekCodec.hasInput(mapper.readTree("{\"title\":\"Mẫu\",\"note\":\"\"}")))
                .isFalse();
        assertThat(EduDayWeekCodec.hasInput(mapper.readTree("[\"  \", null]"))).isFalse();
        assertThat(EduDayWeekCodec.hasInput(mapper.readTree("{\"title\":\"Có\"}")))
                .isTrue();
        assertThat(EduDayWeekCodec.hasInput(mapper.readTree("0"))).isTrue();
    }
}
