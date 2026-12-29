package com.cloume.maps.flexibleKanban.license;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;

/** 离线许可证。文件内容是 payload 的 base64url、点、Ed25519 签名的 base64url。 验的是原始字节，不重新排 JSON。 */
public final class LicenseToken {

    public static final Set<String> FEATURES = Set.of("viewer", "creator", "train", "infer");

    private LicenseToken() {}

    public static final class Status {
        public final boolean ok;
        public final String reason;
        public final String customer;
        public final String expires;
        public final List<String> stations;
        public final List<String> features;
        final boolean featuresDeclared;

        public final String product;

        private Status(
                boolean ok,
                String reason,
                String customer,
                String expires,
                String product,
                List<String> stations,
                List<String> features,
                boolean featuresDeclared) {
            this.ok = ok;
            this.reason = reason;
            this.customer = customer;
            this.expires = expires;
            this.product = product;
            this.stations = stations;
            this.features = features;
            this.featuresDeclared = featuresDeclared;
        }

        public static Status deny(String reason) {
            return new Status(false, reason, "", "", "", List.of(), List.of(), false);
        }
    }

    public static Status open(String token, PublicKey publicKey, LocalDate today) {
        if (token == null || token.isBlank()) {
            return Status.deny("未配置许可证");
        }
        String trimmed = token.trim();
        int dot = trimmed.indexOf('.');
        if (dot <= 0 || dot != trimmed.lastIndexOf('.')) {
            return Status.deny("许可证格式错误");
        }
        byte[] payload;
        byte[] sig;
        try {
            payload = b64d(trimmed.substring(0, dot));
            sig = b64d(trimmed.substring(dot + 1));
        } catch (IllegalArgumentException e) {
            return Status.deny("许可证格式错误");
        }
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initVerify(publicKey);
            signature.update(payload);
            if (!signature.verify(sig)) {
                return Status.deny("许可证签名无效");
            }
        } catch (Exception e) {
            return Status.deny("许可证签名无效");
        }
        JSONObject body;
        try {
            body = JSON.parseObject(new String(payload, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return Status.deny("许可证格式错误");
        }
        if (body == null) {
            return Status.deny("许可证格式错误");
        }
        String customer = body.getString("customer");
        String expires = body.getString("expires");
        String product = body.getString("product");
        if (product == null) {
            product = "";
        }
        if (customer == null || customer.isBlank() || expires == null || expires.isBlank()) {
            return Status.deny("许可证格式错误");
        }
        if (!product.isEmpty() && !"flexible-kanban".equals(product)) {
            return Status.deny("许可证不是柔性看板");
        }
        LocalDate end;
        try {
            end = LocalDate.parse(expires);
        } catch (Exception e) {
            return Status.deny("许可证格式错误");
        }
        if (today.isAfter(end)) {
            return Status.deny("许可证已过期");
        }
        return new Status(
                true,
                "",
                customer,
                expires,
                product,
                strings(body.getJSONArray("stations")),
                strings(body.getJSONArray("features")),
                body.containsKey("features"));
    }

    public static PublicKey publicKey(byte[] encoded) throws Exception {
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(encoded));
    }

    private static List<String> strings(JSONArray array) {
        List<String> out = new ArrayList<>();
        if (array == null) {
            return out;
        }
        for (int i = 0; i < array.size(); i++) {
            Object value = array.get(i);
            if (value != null) {
                out.add(String.valueOf(value));
            }
        }
        return out;
    }

    private static byte[] b64d(String text) {
        return Base64.getUrlDecoder().decode(text);
    }
}
