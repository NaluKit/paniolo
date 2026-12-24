/*
 * Copyright © 2026 Frank Hossfeld
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package io.github.nalukit.paniolo.validation;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.FacturXVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link Paniolo.Builder#en16931Check(boolean)}: BASIC and EN 16931 are checked against the rules of
 * EN 16931 in addition to those of the profile. The violation is the attribute currencyID at a net
 * price (Mustang issue #1285), a warning of Factur-X 1.10.0 and an error of 1.09.2 and EN 16931.
 */
class En16931CheckTest {
  private static final String FACTUR_X_RULE = "FX-SCH-R-001746";
  private static final String EN16931_RULE  = "CII-DT-031";

  private static Paniolo paniolo(FacturXVersion version,
                                 boolean check) {
    return Paniolo.builder()
                  .facturXVersion(version)
                  .en16931Check(check)
                  .build();
  }

  private static String sample(String name) throws IOException {
    try (var input = En16931CheckTest.class.getResourceAsStream("/facturx-1.10-examples/" + name + ".xml")) {
      return new String(input.readAllBytes(),
                        StandardCharsets.UTF_8);
    }
  }

  private static String withCurrency(String xml) {
    String changed = xml.replaceFirst("(<ram:NetPriceProductTradePrice>\\s*<ram:ChargeAmount)>",
                                      "$1 currencyID=\"EUR\">");
    assertFalse(changed.equals(xml));
    return changed;
  }

  private static byte[] bytes(String xml) {
    return xml.getBytes(StandardCharsets.UTF_8);
  }

  private static List<Severity> severities(ValidationResult result,
                                           String ruleId) {
    return result.messages()
                 .stream()
                 .filter(message -> ruleId.equals(message.ruleId()))
                 .map(ValidationMessage::severity)
                 .toList();
  }

  @ParameterizedTest
  @CsvSource({ "basic, BASIC, ZUGFERD_2_6",
               "basic, BASIC, ZUGFERD_2_5",
               "en16931, EN16931, ZUGFERD_2_6",
               "en16931, EN16931, ZUGFERD_2_5" })
  void addsTheFindingsOfEn16931(String name,
                                FacturXProfile profile,
                                FacturXVersion version) throws IOException {
    var    checked = paniolo(version,
                             true);
    String clean   = sample(name);
    var    valid   = checked.validate(bytes(clean),
                                      profile);
    assertTrue(valid.isValid(),
               () -> valid.messages()
                          .toString());
    assertEquals("Factur-X " + name.toUpperCase(Locale.ROOT) + " + EN 16931",
                 valid.profileName());

    byte[] xml    = bytes(withCurrency(clean));
    var    plain  = paniolo(version,
                            false).validate(xml,
                                            profile);
    var    result = checked.validate(xml,
                                     profile);
    // Off by default: Factur-X 1.10.0 only warns.
    assertEquals(version == FacturXVersion.ZUGFERD_2_6,
                 plain.isValid());
    assertEquals(List.of(),
                 severities(plain,
                            EN16931_RULE));
    assertFalse(result.isValid());
    assertEquals(List.of(Severity.FATAL),
                 severities(result,
                            EN16931_RULE));
    // The findings of the profile come first and are unchanged.
    assertEquals(plain.messages(),
                 result.messages()
                       .subList(0,
                                plain.messages()
                                     .size()));
    if (version == FacturXVersion.ZUGFERD_2_6) {
      assertEquals(List.of(Severity.WARNING),
                   severities(result,
                              FACTUR_X_RULE));
    }
  }

  @Test
  void isOffByDefault() throws IOException {
    var result = Paniolo.create()
                        .validate(bytes(withCurrency(sample("basic"))),
                                  FacturXProfile.BASIC);
    assertTrue(result.isValid());
    assertEquals("Factur-X BASIC",
                 result.profileName());
  }

  @Test
  void checksStandaloneBasicXml() throws IOException {
    String xml     = withCurrency(sample("basic"));
    var    checked = paniolo(FacturXVersion.ZUGFERD_2_6,
                             true);
    for (var result : List.of(checked.validate(xml),
                              checked.validate(bytes(xml)))) {
      assertEquals(List.of(Severity.FATAL),
                   severities(result,
                              EN16931_RULE));
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "minimum",
                           "basic-wl",
                           "extended" })
  void doesNotAffectOtherProfiles(String name) throws IOException {
    byte[] xml    = bytes(sample(name));
    var    plain  = paniolo(FacturXVersion.ZUGFERD_2_6,
                            false).validate(xml);
    var    result = paniolo(FacturXVersion.ZUGFERD_2_6,
                            true).validate(xml);
    assertTrue(result.isValid());
    assertEquals(plain.profileName(),
                 result.profileName());
    assertEquals(plain.messages(),
                 result.messages());
  }

  /**
   * Standalone XML that states EN 16931 is checked against EN 16931 anyway.
   */
  @Test
  void doesNotCheckPlainEn16931Twice() throws IOException {
    byte[] xml    = bytes(withCurrency(sample("en16931")));
    var    plain  = paniolo(FacturXVersion.ZUGFERD_2_6,
                            false).validate(xml);
    var    result = paniolo(FacturXVersion.ZUGFERD_2_6,
                            true).validate(xml);
    assertEquals(plain.messages(),
                 result.messages());
    assertEquals(List.of(Severity.FATAL),
                 severities(result,
                            EN16931_RULE));
  }

  @ParameterizedTest
  @ValueSource(strings = { "ZUGFERD_2_6",
                           "ZUGFERD_2_5" })
  void reportsARuleOfBothRuleSetsOnce(FacturXVersion version) throws IOException {
    String xml = sample("en16931").replaceFirst("<ram:DuePayableAmount>[^<]+<",
                                                "<ram:DuePayableAmount>1.00<");
    var result = paniolo(version,
                         true).validate(bytes(xml),
                                        FacturXProfile.EN16931);
    assertFalse(result.isValid());
    assertEquals(1,
                 severities(result,
                            "BR-CO-16").size(),
                 () -> result.messages()
                             .toString());
  }

  @Test
  void stopsAtSchemaErrors() throws IOException {
    byte[] xml    = bytes(sample("basic").replaceFirst("<ram:ChargeAmount>[^<]+<",
                                                       "<ram:ChargeAmount>x<"));
    var    result = paniolo(FacturXVersion.ZUGFERD_2_6,
                            true).validate(xml,
                                           FacturXProfile.BASIC);
    assertFalse(result.isValid());
    assertEquals("Factur-X BASIC",
                 result.profileName());
  }

  @Test
  void combinesTheRuleStatistics() throws IOException {
    var statistics = Paniolo.builder()
                            .en16931Check(true)
                            .ruleStatistics(true)
                            .build()
                            .validate(bytes(sample("basic")),
                                      FacturXProfile.BASIC)
                            .statistics();
    assertEquals(2,
                 statistics.schematron()
                           .size());
  }
}
