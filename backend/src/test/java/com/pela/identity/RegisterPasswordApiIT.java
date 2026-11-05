package com.pela.identity;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pela.identity.application.port.out.SupabaseAuthPort;
import com.pela.support.PostgresIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
    void validPasswordCreatesAccount() throws Exception {
        register(VALID_PASSWORD).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Abcde12", "abcdefg1"})
    void weakPasswordIs422WithPasswordFieldDetail(String password) throws Exception {
        register(password)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.details[0].field").value("password"));
        verify(supabase, never()).signUp(anyString(), anyString(), anyString());
    }

    @Test
    void passwordOf72CharactersIsAccepted() throws Exception {
        register("Aa1" + "x".repeat(69)).andExpect(status().isCreated());
    }

    /** Ngoài SRS: giới hạn 73 ký tự đến từ @Size(max = 72) trên RegisterRequest, không phải PasswordPolicy. */
    @Test
    void passwordOf73CharactersIsRejectedByRequestSizeLimit() throws Exception {
        register("Aa1" + "x".repeat(70))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }
}
