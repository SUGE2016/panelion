package com.cloume.maps.flexibleKanban.security;

import static org.junit.jupiter.api.Assertions.*;

import com.cloume.maps.flexibleKanban.utils.JwtUtil;

import io.jsonwebtoken.JwtException;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

class JwtCompatibilityTest {
    private static final byte[] KEY =
            "legacy-compatible-test-key-32byte".getBytes(StandardCharsets.UTF_8);

    private JwtUtil verifier() {
        JwtUtil util = new JwtUtil();
        ReflectionTestUtils.setField(util, "secretKey", Base64.getEncoder().encodeToString(KEY));
        return util;
    }

    private String signedToken() throws Exception {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String header =
                encoder.encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8));
        String body =
                encoder.encodeToString(
                        ("{\"sub\":\"legacy-user\",\"exp\":"
                                        + (System.currentTimeMillis() / 1000 + 60)
                                        + "}")
                                .getBytes(StandardCharsets.UTF_8));
        String input = header + "." + body;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(KEY, "HmacSHA256"));
        return input
                + "."
                + encoder.encodeToString(mac.doFinal(input.getBytes(StandardCharsets.US_ASCII)));
    }

    @Test
    void acceptsExistingHs256TokenWithoutJti() throws Exception {
        JwtUtil util = verifier();
        String token = signedToken();
        assertEquals("legacy-user", util.parseSigned(token).getSubject());
        assertTrue(util.revokeKey(token).startsWith("sha:"));
    }

    @Test
    void rejectsTamperedLegacyToken() throws Exception {
        String token = signedToken();
        int signature = token.lastIndexOf('.') + 1;
        char changed = token.charAt(signature) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, signature) + changed + token.substring(signature + 1);
        assertThrows(JwtException.class, () -> verifier().parseSigned(tampered));
    }
}
