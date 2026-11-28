package com.cloume.maps.utils;


import org.apache.commons.codec.binary.Hex;
import org.apache.commons.codec.digest.DigestUtils;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/**
 * Created by dabuff on 19-5-16 18:22
 */
public class SignUtil {
    public static String createSign(Map<String, String> params, String accessSecret) {
        Set<String> keysSet = params.keySet();
        Object[] keys = keysSet.toArray();
        Arrays.sort(keys);
        StringBuilder temp = new StringBuilder();
        boolean first = true;
        for (Object key : keys) {
            if (first) {
                first = false;
            } else {
                temp.append("&");
            }
            temp.append(key).append("=");
            Object value = params.get(key);
            String valueString = "";
            if (null != value) {
                valueString = String.valueOf(value);
            }
            temp.append(valueString);
        }
        temp.append("&").append("accessSecret").append("=").append(accessSecret);
        return new String(Hex.encodeHex(DigestUtils.md5(temp.toString()))).toUpperCase();
    }
}
