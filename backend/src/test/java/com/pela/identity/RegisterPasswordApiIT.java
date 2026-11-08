package com.pela.identity;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pela.identity.application.port.out.SupabaseAuthPort;
import com.pela.support.PostgresIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** POST /v1/auth/register với các biên mật khẩu (Auth.Register.Validate); chỉ Supabase Auth được mock. */
@AutoConfigureMockMvc
class RegisterPasswordApiIT extends PostgresIntegrationTest {

    private static final String VALID_PASSWORD = "Abcdef12";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    SupabaseAuthPort supabase;

    private ResultActions register(String password) throws Exception {
        String email = "pwd-" + UUID.randomUUID() + "@example.test";
        when(supabase.signUp(anyString(), anyString(), anyString())).thenReturn(UUID.randomUUID());
        return mvc.perform(post("/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"fullName":"Lan","email":"%s","password":"%s","confirmPassword":"%s"}
                """.formatted(email, password, password)));
    }

    @Test
    @DisplayName("[TC-AUTH-01] valid password creates account")
    void validPasswordCreatesAccount() throws Exception {
        register(VALID_PASSWORD).andExpect(status().isCreated());
    }

    /**
     * Cột expectedHttp là kết quả của cả API: dòng 73 ký tự bị 422 bởi @Size(max = 72) trên RegisterRequest
     * (ngoài SRS), dù PasswordPolicy không có vi phạm nào.
     */
    @ParameterizedTest(name = "[{0}] {1}")
    @CsvFileSource(resources = "/se113/uyen/password_cases.csv", numLinesToSkip = 1)
    void registersPasswordsFromCsv(String id, String password, String expectedViolations, int expectedHttp)
            throws Exception {
        ResultActions result = register(password).andExpect(status().is(expectedHttp));

        if (expectedHttp == 422 && expectedViolations != null && !expectedViolations.isBlank()) {
            result.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.error.details[*].field").value(org.hamcrest.Matchers.hasItem("password")));
        }
        if (expectedHttp == 201) {
            result.andExpect(jsonPath("$.status").value("unverified"));
        }
    }
}
