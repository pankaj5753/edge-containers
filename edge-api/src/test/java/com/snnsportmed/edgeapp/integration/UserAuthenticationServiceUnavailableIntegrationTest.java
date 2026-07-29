package com.snnsportmed.edgeapp.integration;

import com.snnsportmed.edgeapp.exception.AuthServiceUnavailableException;
import com.snnsportmed.edgeapp.okta.OktaIdxClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
class UserAuthenticationServiceUnavailableIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private OktaIdxClient oktaIdxClient;

    @Test
    void oktaClientFailure_returns503TicketShape() throws Exception {
        when(oktaIdxClient.login(anyString(), anyString())).thenThrow(new AuthServiceUnavailableException());

        mockMvc.perform(post("/api/auth/login")
                        .header("X-Forwarded-For", "10.0.0.200")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"anyone@example.com\",\"password\":\"secret\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("error"))
                .andExpect(jsonPath("$.error_code").value("AUTH_SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value(AuthServiceUnavailableException.DEFAULT_MESSAGE))
                .andExpect(jsonPath("$.retry").value(true));
    }
}
