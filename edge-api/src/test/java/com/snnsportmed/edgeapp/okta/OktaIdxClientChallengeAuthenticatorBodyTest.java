package com.snnsportmed.edgeapp.okta;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snnsportmed.edgeapp.config.OktaProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.lang.reflect.Method;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

/**
 * Ion {@code select-authenticator} options include form fields that must override inferred ids — same as
 * {@code EDG-11_client_login}: catalog {@code id} from the form is the final challenge payload id when present.
 */
class OktaIdxClientChallengeAuthenticatorBodyTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private OktaIdxClient client;
    private Method buildChallengeAuthenticatorBody;

    @BeforeEach
    void setUp() throws Exception {
        client = new OktaIdxClient(mock(WebClient.class), new OktaProperties(), objectMapper);
        buildChallengeAuthenticatorBody =
                OktaIdxClient.class.getDeclaredMethod("buildChallengeAuthenticatorBody", JsonNode.class, JsonNode.class);
        buildChallengeAuthenticatorBody.setAccessible(true);
    }

    @Test
    void formCatalogIdWins_whenRelatesToUsesJsonPointer() throws Exception {
        JsonNode enrollments = objectMapper.readTree(
                """
                [{"type":"email","id":"eaeEnrollment","profile":{"email":"u@test.com"}}]
                """);
        JsonNode opt = objectMapper.readTree(
                """
                {"label":"Email","value":{"form":{"value":[
                  {"name":"id","value":"autCatalog"},
                  {"name":"methodType","value":"email"}
                ]}},"relatesTo":"$.authenticatorEnrollments.value[0]"}
                """);

        @SuppressWarnings("unchecked")
        Map<String, Object> auth = (Map<String, Object>) buildChallengeAuthenticatorBody.invoke(client, opt, enrollments);

        assertEquals("autCatalog", auth.get("id"));
        assertEquals("email", auth.get("methodType"));
    }

    @Test
    void formCatalogIdWins_whenRelatesToPointerNestedUnderValue() throws Exception {
        JsonNode enrollments = objectMapper.readTree(
                """
                [{"type":"email","id":"eaeEnrollment","profile":{"email":"u@test.com"}}]
                """);
        JsonNode opt = objectMapper.readTree(
                """
                {"label":"Email","value":{
                  "relatesTo":"$.authenticatorEnrollments.value[0]",
                  "form":{"value":[
                    {"name":"id","value":"autCatalog"},
                    {"name":"methodType","value":"email"}
                  ]}
                }}
                """);

        @SuppressWarnings("unchecked")
        Map<String, Object> auth = (Map<String, Object>) buildChallengeAuthenticatorBody.invoke(client, opt, enrollments);

        assertEquals("autCatalog", auth.get("id"));
        assertEquals("email", auth.get("methodType"));
    }

    @Test
    void formCatalogIdWins_whenRelatesToIsObjectWithoutPointer() throws Exception {
        JsonNode enrollments = objectMapper.readTree(
                """
                [{"type":"email","id":"eaeEnrollment","profile":{"email":"u@test.com"}}]
                """);
        JsonNode opt = objectMapper.readTree(
                """
                {"label":"Email","value":{"form":{"value":[
                  {"name":"id","value":"autCatalog"},
                  {"name":"methodType","value":"email"}
                ]}},"relatesTo":{"value":{"id":"autCatalog","type":"okta_email"}}}
                """);

        @SuppressWarnings("unchecked")
        Map<String, Object> auth = (Map<String, Object>) buildChallengeAuthenticatorBody.invoke(client, opt, enrollments);

        assertEquals("autCatalog", auth.get("id"));
    }
}
