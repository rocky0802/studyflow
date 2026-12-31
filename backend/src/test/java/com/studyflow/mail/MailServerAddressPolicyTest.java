package com.studyflow.mail;

import com.studyflow.common.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MailServerAddressPolicyTest {
  @Test
  void blocksLoopbackAndPrivateAddressesByDefault() {
    MailServerAddressPolicy policy = new MailServerAddressPolicy("");

    assertThrows(ApiException.class, () -> policy.validate("127.0.0.1", 993));
    assertThrows(ApiException.class, () -> policy.validate("192.168.1.20", 993));
    assertThrows(ApiException.class, () -> policy.validate("::1", 993));
    assertThrows(ApiException.class, () -> policy.validate("fd00::1", 993));
    assertThrows(ApiException.class, () -> policy.validate("169.254.169.254", 993));
    assertThrows(ApiException.class, () -> policy.validate("203.0.113.12", 993));
  }

  @Test
  void allowsAnAdministratorExplicitlyTrustedInternalMailHost() {
    MailServerAddressPolicy policy = new MailServerAddressPolicy("mail.corp.example");

    assertDoesNotThrow(() -> policy.validate("mail.corp.example", 993));
  }
}
