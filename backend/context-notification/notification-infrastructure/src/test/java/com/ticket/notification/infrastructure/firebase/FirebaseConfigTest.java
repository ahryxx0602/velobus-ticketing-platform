package com.ticket.notification.infrastructure.firebase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("BE-CRIT-03: FirebaseConfig Credential Loading Tests")
class FirebaseConfigTest {

    @Test
    @DisplayName("Disabled FCM skips initialization safely")
    void testDisabledModeSkipsInitialization() {
        FirebaseProperties props = new FirebaseProperties();
        props.setEnabled(false);

        FirebaseConfig config = new FirebaseConfig(props);
        assertDoesNotThrow(config::init);
    }

    @Test
    @DisplayName("Invalid Base64 in FIREBASE_CREDENTIALS_BASE64 falls back safely without throwing")
    void testInvalidBase64FallsBackSafely() {
        FirebaseProperties props = new FirebaseProperties();
        props.setEnabled(true);
        props.setCredentialsBase64("!!!not-valid-base64!!!");

        FirebaseConfig config = new FirebaseConfig(props);
        assertDoesNotThrow(config::init);
    }

    @Test
    @DisplayName("Missing Base64 and non-existent path falls back safely without throwing")
    void testMissingCredentialsFallsBackSafely() {
        FirebaseProperties props = new FirebaseProperties();
        props.setEnabled(true);
        props.setCredentialsBase64("");
        props.setCredentialsPath("/non-existent/path/firebase.json");

        FirebaseConfig config = new FirebaseConfig(props);
        assertDoesNotThrow(config::init);
    }

    @Test
    @DisplayName("Multiline Base64 with LF/CRLF newlines decodes cleanly via MIME decoder")
    void testMultilineBase64WithNewlinesDecodesCleanly() {
        String sampleJson = "{\"type\":\"service_account\",\"project_id\":\"velobus-test\",\"private_key_id\":\"key-123\"}";
        String rawBase64 = Base64.getEncoder().encodeToString(sampleJson.getBytes(StandardCharsets.UTF_8));
        // Wrap with both \n and \r\n to mimic Linux base64 / CI secret wrapping
        String multilineBase64 = rawBase64.substring(0, 20) + "\n"
                + rawBase64.substring(20, 44) + "\r\n"
                + rawBase64.substring(44) + "\n";

        byte[] decoded = FirebaseConfig.decodeCredentialsBase64(multilineBase64);
        assertEquals(sampleJson, new String(decoded, StandardCharsets.UTF_8));

        FirebaseProperties props = new FirebaseProperties();
        props.setEnabled(true);
        props.setCredentialsBase64(multilineBase64);

        FirebaseConfig config = new FirebaseConfig(props);
        assertDoesNotThrow(config::init);
    }
}
