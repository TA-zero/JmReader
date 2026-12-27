package com.jmreader.app;

import android.util.Base64;

import java.io.UnsupportedEncodingException;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** MD5 与接口数据解密。 */
public final class Crypto {
    private Crypto() {
    }

    public static String md5Hex(String s) {
        try {
            return md5Hex(s.getBytes("UTF-8"));
        } catch (UnsupportedEncodingException e) {
            return md5Hex(s.getBytes());
        }
    }

    public static String md5Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder(32);
            for (byte b : d) {
                int v = b & 0xFF;
                if (v < 16) sb.append('0');
                sb.append(Integer.toHexString(v));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Base64 解码后 AES/ECB 解密，并去掉末端填充。 */
    public static String decrypt(String b64, String ts, String secret) throws Exception {
        byte[] enc = Base64.decode(b64, Base64.DEFAULT);
        String key = md5Hex(ts + secret);
        Cipher cipher = Cipher.getInstance("AES/ECB/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key.getBytes("UTF-8"), "AES"));
        byte[] out = cipher.doFinal(enc);
        int pad = out.length > 0 ? (out[out.length - 1] & 0xFF) : 0;
        int len = out.length;
        if (pad > 0 && pad <= 16 && pad <= out.length) {
            len = out.length - pad;
        }
        return new String(out, 0, len, "UTF-8");
    }
}
