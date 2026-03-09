package com.barezen.saas.common.web.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.api.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new ProbeController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @Test
    void wrapsSuccessfulResponse() throws Exception {
        mockMvc.perform(get("/probe/ok"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ok"));
    }

    @Test
    void mapsBusinessExceptionToHttpStatusAndKeepsDetails() throws Exception {
        mockMvc.perform(get("/probe/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COMMON_CONFLICT"))
                .andExpect(jsonPath("$.error.message").value("状态冲突"))
                .andExpect(jsonPath("$.error.details.status").value("ACTIVE"));
    }

    @Test
    void hidesInternalDetailsForUnknownException() throws Exception {
        mockMvc.perform(get("/probe/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("COMMON_INTERNAL_ERROR"))
                .andExpect(jsonPath("$.error.message").value("服务器内部错误"))
                .andExpect(content().string(not(containsString("jdbc"))))
                .andExpect(content().string(not(containsString("DatabaseSecret"))));
    }

    @Test
    void returnsNotFoundForMissingStaticResource() throws Exception {
        mockMvc.perform(get("/probe/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"))
                .andExpect(content().string(not(containsString("No static resource"))));
    }

    @Test
    void returnsMethodNotAllowedInsteadOfInternalError() throws Exception {
        mockMvc.perform(get("/probe/validate"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.error.code").value("COMMON_METHOD_NOT_ALLOWED"));
    }

    @Test
    void returnsUnsupportedMediaTypeInsteadOfInternalError() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.error.code").value("COMMON_UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void returnsBadRequestForMalformedJson() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_INVALID_ARGUMENT"));
    }

    @Test
    void returnsFieldDetailsForInvalidBody() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_INVALID_ARGUMENT"))
                .andExpect(jsonPath("$.error.details.name").exists());
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/ok")
        ApiResponse<Map<String, String>> ok() {
            return ApiResponse.ok(Map.of("status", "ok"));
        }

        @GetMapping("/probe/conflict")
        ApiResponse<Void> conflict() {
            throw new BareZenException(CommonErrorCode.CONFLICT, "状态冲突", Map.of("status", "ACTIVE"));
        }

        @GetMapping("/probe/boom")
        ApiResponse<Void> boom() {
            throw new IllegalStateException("jdbc:postgresql://DatabaseSecret");
        }

        @GetMapping("/probe/missing")
        ApiResponse<Void> missing() throws NoResourceFoundException {
            throw new NoResourceFoundException(
                    org.springframework.http.HttpMethod.GET, "/missing", "missing");
        }

        @PostMapping("/probe/validate")
        ApiResponse<Void> validate(@Valid @RequestBody ProbeRequest request) {
            return ApiResponse.ok();
        }
    }

    record ProbeRequest(@NotBlank(message = "名称不能为空") String name) {
    }
}
