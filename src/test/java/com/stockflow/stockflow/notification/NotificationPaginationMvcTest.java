package com.stockflow.stockflow.notification;

import com.stockflow.stockflow._core.error.ApiExceptionHandler;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.notification.controller.NotificationApiController;
import com.stockflow.stockflow.notification.dto.NotificationResponse;
import com.stockflow.stockflow.notification.service.NotificationService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationPaginationMvcTest {
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        NotificationService service = mock(NotificationService.class);
        when(service.list(nullable(AccountPrincipal.class), any())).thenAnswer(invocation -> {
            com.stockflow.stockflow._core.pagination.PaginationRequest page = invocation.getArgument(1);
            return new NotificationResponse.Page(List.of(), page.page(), page.size(), 0, 0);
        });
        mvc = MockMvcBuilders.standaloneSetup(new NotificationApiController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @Test
    void distinguishesIntegerFormatFromRangeErrors() throws Exception {
        for (String field : List.of("page", "size")) {
            for (String value : List.of("abc", "1 2")) {
                mvc.perform(get("/api/notifications").param(field, value))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                        .andExpect(jsonPath("$.errors").isEmpty());
            }
            for (String value : List.of("9223372036854775807", "9223372036854775808")) {
                mvc.perform(get("/api/notifications").param(field, value))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                        .andExpect(jsonPath("$.errors[0].field").value(field))
                        .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
            }
        }
        mvc.perform(get("/api/notifications").param("page", "21474836"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(21474836));
        mvc.perform(get("/api/notifications").param("page", "21474837"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
    }
}
