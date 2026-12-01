package com.ticket.notification.infrastructure.firebase;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Base64;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class FirebaseConfig {

    private final FirebaseProperties properties;

    @PostConstruct
    public void init() {
        if (!properties.isEnabled()) {
            log.info("[FIREBASE CONFIG] FCM is disabled by configuration (app.notification.fcm.enabled=false). Running in Mock mode.");
            return;
        }

        // BE-CRIT-03: Prefer Base64-encoded service account JSON from environment variable over plaintext disk file
        String credentialsBase64 = resolveCredentialsBase64();
        if (credentialsBase64 != null && !credentialsBase64.isBlank()) {
            try {
                byte[] decoded = decodeCredentialsBase64(credentialsBase64);
                try (InputStream serviceAccount = new ByteArrayInputStream(decoded)) {
                    initializeFirebaseApp(serviceAccount, "FIREBASE_CREDENTIALS_BASE64 env");
                }
                return;
            } catch (IllegalArgumentException ex) {
                log.error("[FIREBASE CONFIG ERROR] Invalid Base64 format in FIREBASE_CREDENTIALS_BASE64. Falling back to mock mode.");
                return;
            } catch (Exception ex) {
                log.error("[FIREBASE CONFIG ERROR] Failed to initialize FirebaseApp from FIREBASE_CREDENTIALS_BASE64", ex);
                return;
            }
        }

        if (properties.getCredentialsPath() == null || properties.getCredentialsPath().trim().isEmpty()) {
            log.warn("[FIREBASE CONFIG] FCM enabled but neither FIREBASE_CREDENTIALS_BASE64 nor credentialsPath is configured. Fallback to mock mode.");
            return;
        }

        File credFile = new File(properties.getCredentialsPath());
        if (!credFile.exists()) {
            // Thử kiểm tra tương đối từ thư mục cha nếu app chạy từ submodule (vd: ticket-start)
            File fallbackFile = new File(".." + File.separator + properties.getCredentialsPath());
            if (fallbackFile.exists()) {
                credFile = fallbackFile;
            } else {
                // Thử tìm trong thư mục environment của project root
                File envRootFile = new File("environment", "firebase-service-account.json");
                File parentEnvRootFile = new File(".." + File.separator + "environment", "firebase-service-account.json");
                if (envRootFile.exists()) {
                    credFile = envRootFile;
                } else if (parentEnvRootFile.exists()) {
                    credFile = parentEnvRootFile;
                } else {
                    log.warn("[FIREBASE CONFIG] FCM credential file not found at: {}. Fallback to mock mode.", credFile.getAbsolutePath());
                    return;
                }
            }
        }

        if (!credFile.isFile()) {
            log.warn("[FIREBASE CONFIG] FCM credential path is not a regular file: {}. Fallback to mock mode.", credFile.getAbsolutePath());
            return;
        }

        try (InputStream serviceAccount = new FileInputStream(credFile)) {
            initializeFirebaseApp(serviceAccount, "credential file");
        } catch (Exception ex) {
            log.error("[FIREBASE CONFIG ERROR] Failed to initialize FirebaseApp", ex);
        }
    }

    static byte[] decodeCredentialsBase64(String credentialsBase64) {
        return Base64.getMimeDecoder().decode(credentialsBase64.trim());
    }

    private String resolveCredentialsBase64() {
        if (properties.getCredentialsBase64() != null && !properties.getCredentialsBase64().isBlank()) {
            return properties.getCredentialsBase64();
        }
        return System.getenv("FIREBASE_CREDENTIALS_BASE64");
    }

    private void initializeFirebaseApp(InputStream serviceAccount, String source) throws Exception {
        FirebaseOptions.Builder builder = FirebaseOptions.builder()
                .setCredentials(GoogleCredentials.fromStream(serviceAccount))
                .setProjectId(properties.getProjectId());

        if (properties.getStorageBucket() != null && !properties.getStorageBucket().trim().isEmpty()) {
            builder.setStorageBucket(properties.getStorageBucket());
        }

        FirebaseOptions options = builder.build();

        if (FirebaseApp.getApps().isEmpty()) {
            FirebaseApp.initializeApp(options);
            log.info("[FIREBASE CONFIG] FirebaseApp initialized successfully from {} with project: {} and bucket: {}",
                    source, properties.getProjectId(), properties.getStorageBucket());
        }
    }
}
