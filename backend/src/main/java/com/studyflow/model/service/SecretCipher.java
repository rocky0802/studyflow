package com.studyflow.model.service;

import com.studyflow.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

@Service
public class SecretCipher {
  private final String master;
  private final SecureRandom random = new SecureRandom();
  public SecretCipher(@Value("${studyflow.ai.encryption-key:}") String master) { this.master = master; }
  private SecretKeySpec key() {
    try {
      byte[] decoded = Base64.getDecoder().decode(master);
      if (decoded.length != 32) throw new IllegalArgumentException();
      return new SecretKeySpec(decoded, "AES");
    } catch (IllegalArgumentException e) { throw new ApiException(503, "KEY_NOT_CONFIGURED", "管理员尚未配置有效的模型加密主密钥",e); }
  }
  public String encrypt(String plain, String binding) {
    try {
      byte[] nonce = new byte[12]; random.nextBytes(nonce);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, nonce));
      cipher.updateAAD(binding.getBytes(StandardCharsets.UTF_8));
      return "v1:" + Base64.getEncoder().encodeToString(nonce) + ":" + Base64.getEncoder().encodeToString(cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
    } catch (ApiException e) { throw e; } catch (Exception e) { throw new ApiException(503, "KEY_ENCRYPTION_FAILED", "模型密钥加密失败",e); }
  }
  public String decrypt(String encrypted, String binding) {
    if (encrypted == null || encrypted.isBlank()) return "";
    try {
      String[] parts = encrypted.split(":");
      if (parts.length != 3 || !parts[0].equals("v1")) throw new IllegalArgumentException();
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.getDecoder().decode(parts[1])));
      cipher.updateAAD(binding.getBytes(StandardCharsets.UTF_8));
      return new String(cipher.doFinal(Base64.getDecoder().decode(parts[2])), StandardCharsets.UTF_8);
    } catch (ApiException e) { throw e; } catch (Exception e) { throw new ApiException(503, "KEY_DECRYPTION_FAILED", "模型密钥无法读取，请管理员检查主密钥配置",e); }
  }
  public String mask(String value) { return value == null || value.isBlank() ? "" : "••••••••"; }
}
