package com.studyflow.mail;

import com.studyflow.common.ApiException;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MailCredentialCipherTest {
  private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

  @Test
  void encryptsCredentialsAndBindsThemToTheirOwnerAndAccount() {
    MailCredentialCipher cipher = new MailCredentialCipher(KEY);

    String encrypted = cipher.encrypt("provider-secret", "user-1:account-2");

    assertNotEquals("provider-secret", encrypted);
    assertEquals("provider-secret", cipher.decrypt(encrypted, "user-1:account-2"));
    assertThrows(ApiException.class, () -> cipher.decrypt(encrypted, "user-2:account-2"));
  }

  @Test
  void refusesToEncryptWithoutAnIndependentConfiguredKey() {
    MailCredentialCipher cipher = new MailCredentialCipher("");

    assertThrows(ApiException.class, () -> cipher.encrypt("provider-secret", "user-1:account-2"));
  }
}
