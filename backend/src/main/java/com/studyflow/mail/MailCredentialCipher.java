package com.studyflow.mail;

import com.studyflow.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

@Component
public final class MailCredentialCipher {
  private final String encodedKey;
  private final SecureRandom random = new SecureRandom();

  public MailCredentialCipher(@Value("${studyflow.mail.credential-encryption-key:}") String encodedKey) {
    this.encodedKey = encodedKey;
  }

  public String encrypt(String credential, String binding) {
    try {
      byte[] nonce = new byte[12];
      random.nextBytes(nonce);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, nonce));
      cipher.updateAAD(binding.getBytes(StandardCharsets.UTF_8));
      return "v1:" + Base64.getEncoder().encodeToString(nonce) + ":"
          + Base64.getEncoder().encodeToString(cipher.doFinal(credential.getBytes(StandardCharsets.UTF_8)));
    } catch (ApiException e) {
      throw e;
    } catch (Exception e) {
      throw new ApiException(503, "MAIL_KEY_ENCRYPTION_FAILED", "邮箱认证凭证加密失败");
    }
  }

  public String decrypt(String encrypted, String binding) {
    try {
      String[] parts = encrypted.split(":");
      if (parts.length != 3 || !parts[0].equals("v1")) throw new IllegalArgumentException();
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.getDecoder().decode(parts[1])));
      cipher.updateAAD(binding.getBytes(StandardCharsets.UTF_8));
      return new String(cipher.doFinal(Base64.getDecoder().decode(parts[2])), StandardCharsets.UTF_8);
    } catch (ApiException e) {
      throw e;
    } catch (Exception e) {
      throw new ApiException(503, "MAIL_KEY_DECRYPTION_FAILED", "邮箱认证凭证无法读取，请检查独立的邮箱加密密钥");
    }
  }

  private SecretKeySpec key() {
    try {
      byte[] decoded = Base64.getDecoder().decode(encodedKey);
      if (decoded.length != 32) throw new IllegalArgumentException();
      return new SecretKeySpec(decoded, "AES");
    } catch (Exception e) {
      throw new ApiException(503, "MAIL_KEY_NOT_CONFIGURED", "管理员尚未配置有效的邮箱凭证加密密钥");
    }
  }
}
