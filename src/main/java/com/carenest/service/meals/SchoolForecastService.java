package com.carenest.service.meals;

import com.carenest.dto.meals.FreshForecastResponse;
import com.carenest.dto.meals.SchoolForecastRequest;
import com.carenest.dto.meals.SchoolForecastResponse;
import com.carenest.security.CurrentUser;
import java.time.LocalDate;

public interface SchoolForecastService {
    SchoolForecastResponse getSchoolForecast(CurrentUser user, LocalDate date, LocalDate from, LocalDate to);

    FreshForecastResponse ensureForecast(CurrentUser user, SchoolForecastRequest request);
}
