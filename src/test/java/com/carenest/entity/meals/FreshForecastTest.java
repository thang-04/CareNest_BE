package com.carenest.entity.meals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.carenest.utils.enums.FreshForecastStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class FreshForecastTest {

    private static final LocalDate FROM = LocalDate.of(2026, 12, 14);
    private static final LocalDate TO = LocalDate.of(2026, 12, 18);

    private static FreshForecast draft() {
        return FreshForecast.draft(1L, FROM, TO, "ghi chú", 7L);
    }

    private static FreshForecastDryOrder dry(long foodId) {
        return new FreshForecastDryOrder(foodId, BigDecimal.TEN);
    }

    @Test
    void draftStartsEmptyAndUnedited() {
        FreshForecast forecast = draft();

        assertThat(forecast.isDraft()).isTrue();
        assertThat(forecast.getStatus()).isEqualTo(FreshForecastStatus.DRAFT);
        assertThat(forecast.getLines()).isEmpty();
        assertThat(forecast.getDryOrder()).isEmpty();
        assertThat(forecast.isDryOrderEdited()).isFalse();
    }

    @Test
    void editDraftFlagsDryOrderEditedOnlyWhenListGiven() {
        FreshForecast forecast = draft();

        forecast.editDraft("mới", List.of(dry(5L)));
        assertThat(forecast.getNote()).isEqualTo("mới");
        assertThat(forecast.getDryOrder()).hasSize(1);
        assertThat(forecast.isDryOrderEdited()).isTrue();

        forecast.editDraft("mới", null);
        assertThat(forecast.getDryOrder()).isEmpty();
        assertThat(forecast.isDryOrderEdited()).isFalse();
    }

    @Test
    void editDraftUpdatesRowOfSameFoodInPlace() {
        FreshForecast forecast = draft();
        forecast.editDraft("mới", List.of(dry(5L), dry(6L)));
        FreshForecastDryOrder kept = forecast.getDryOrder().getFirst();

        forecast.editDraft("mới", List.of(new FreshForecastDryOrder(5L, BigDecimal.ONE)));

        assertThat(forecast.getDryOrder()).singleElement().isSameAs(kept);
        assertThat(kept.quantity()).isEqualByComparingTo("1");
    }

    @Test
    void confirmFreezesWithLinesAndAudit() {
        FreshForecast forecast = draft();
        Instant now = Instant.parse("2026-12-10T01:00:00Z");

        forecast.confirm(List.of(FreshForecastLine.of(FROM, 3L, BigDecimal.ONE)), List.of(dry(5L)), 9L, now);

        assertThat(forecast.getStatus()).isEqualTo(FreshForecastStatus.CONFIRMED);
        assertThat(forecast.getConfirmedBy()).isEqualTo(9L);
        assertThat(forecast.getConfirmedAt()).isEqualTo(now);
        assertThat(forecast.getLines()).hasSize(1);
        assertThat(forecast.getDryOrder()).hasSize(1);
    }

    @Test
    void confirmedForecastRejectsEditAndSecondConfirm() {
        FreshForecast forecast = draft();
        forecast.confirm(List.of(), List.of(), 9L, Instant.now());

        assertThatThrownBy(() -> forecast.editDraft("x", null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> forecast.confirm(List.of(), List.of(), 9L, Instant.now()))
                .isInstanceOf(IllegalStateException.class);
    }
}
