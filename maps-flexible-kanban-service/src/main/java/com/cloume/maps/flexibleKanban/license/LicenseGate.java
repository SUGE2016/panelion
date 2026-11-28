package com.cloume.maps.flexibleKanban.license;

import com.alibaba.fastjson.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PublicKey;
import java.time.LocalDate;
import java.util.Base64;

@Component
public class LicenseGate {

    private static final Logger log = LoggerFactory.getLogger(LicenseGate.class);

    private final String file;
    private PublicKey publicKey;

    @Value("${kanban.license.required:false}")
    private boolean licenseRequired;

    public LicenseGate(@Value("${kanban.license.file:}") String file) {
        this.file = file == null ? "" : file.trim();
    }

    @PostConstruct
    public void loadKey() throws Exception {
        byte[] encoded = getClass().getResourceAsStream("/license/ed25519.pub").readAllBytes();
        publicKey = LicenseToken.publicKey(Base64.getDecoder().decode(new String(encoded, StandardCharsets.UTF_8).trim()));
        LicenseToken.Status status = status(LocalDate.now());
        if (!licenseRequired) {
            log.info("Internal self-use mode; commercial authorization terms remain applicable");
            return;
        }
        if (status.ok) {
            log.info("许可证有效 customer={} expires={}", status.customer, status.expires);
        } else {
            log.warn("许可证不可用：{}", status.reason);
        }
    }

    public LicenseToken.Status status(LocalDate today) {
        if (publicKey == null) {
            return LicenseToken.Status.deny("许可证公钥缺失");
        }
        if (file.isEmpty()) {
            return LicenseToken.Status.deny("未配置许可证");
        }
        String token;
        try {
            token = Files.readString(Path.of(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return LicenseToken.Status.deny("许可证无法读取");
        }
        return LicenseToken.open(token, publicKey, today);
    }

    public void writeStatus(HttpServletResponse response) throws IOException {
        LicenseToken.Status status = status(LocalDate.now());
        JSONObject body = new JSONObject();
        body.put("ok", !licenseRequired || status.ok);
        body.put("required", licenseRequired);
        body.put("signedLicenseValid", status.ok);
        body.put("mode", licenseRequired ? "signed-license" : "internal-self-use");
        body.put("product", status.product);
        body.put("customer", status.customer);
        body.put("expires", status.expires);
        body.put("stations", status.stations);
        body.put("features", status.features);
        if (licenseRequired && !status.ok) {
            body.put("reason", status.reason);
        }
        response.setStatus(200);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(body.toJSONString());
    }

    public boolean allowOpen(HttpServletResponse response) throws IOException {
        if (!licenseRequired) {
            return true;
        }
        LicenseToken.Status status = status(LocalDate.now());
        if (status.ok) {
            return true;
        }
        response.setStatus(200);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":-403,\"message\":\"" + status.reason + "\",\"result\":null}");
        return false;
    }
}
