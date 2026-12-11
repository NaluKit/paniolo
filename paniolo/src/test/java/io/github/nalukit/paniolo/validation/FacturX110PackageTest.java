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
import io.github.nalukit.paniolo.rules.facturx.FacturXRules;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks all five profiles against the packaged rules of Factur-X 1.10.0 (ZUGFeRD 2.6), selected
 * with {@code FacturXRules.zugferd26()}, and compares the result with the default, the packaged
 * release 1.09.2. The examples are those of the official package, one per profile; the faulty
 * documents are derived from them.
 */
class FacturX110PackageTest {
  private static final Paniolo PACKAGED = Paniolo.create();
  private static final Paniolo RULES_110 = Paniolo.builder()
                                                  .facturXRules(FacturXRules.zugferd26())
                                                  .build();

  private static String example(String name) throws IOException {
    try (var input = FacturX110PackageTest.class.getResourceAsStream("/facturx-1.10-examples/" + name + ".xml")) {
      return new String(input.readAllBytes(),
                        StandardCharsets.UTF_8);
    }
  }

  private static ValidationResult validate(Paniolo paniolo,
                                           String xml,
                                           FacturXProfile profile) {
    return paniolo.validate(xml.getBytes(StandardCharsets.UTF_8),
                            profile);
  }

  private static List<String> ruleIds(ValidationResult result) {
    return result.messages()
                 .stream()
                 .filter(message -> message.severity() != Severity.INFO)
                 .map(ValidationMessage::ruleId)
                 .collect(Collectors.toList());
  }

  @ParameterizedTest
  @CsvSource({ "minimum, MINIMUM",
               "basic-wl, BASIC_WL",
               "basic, BASIC",
               "en16931, EN16931",
               "extended, EXTENDED" })
  void examplesOfThePackageAreValidWithBothReleases(String name,
                                                    FacturXProfile profile) throws IOException {
    String xml = example(name);
    var    now = validate(RULES_110,
                          xml,
                          profile);
    assertTrue(now.isValid(),
               now::toString);
    assertEquals(List.of(),
                 ruleIds(now));
    var before = validate(PACKAGED,
                          xml,
                          profile);
    assertTrue(before.isValid(),
               before::toString);
    assertEquals(List.of(),
                 ruleIds(before));
  }

  @ParameterizedTest
  @CsvSource({ "en16931, EN16931, BR-S-08",
               "en16931, EN16931, BR-CO-15",
               "extended, EXTENDED, BR-FXEXT-S-08b",
               "extended, EXTENDED, BR-FXEXT-CO-15" })
  void rejectsFaultyDocumentsWithTheOfficialIds(String name,
                                                FacturXProfile profile,
                                                String expected) throws IOException {
    String xml = example(name);
    String faulty = switch (expected) {
      case "BR-S-08", "BR-FXEXT-S-08b" -> xml.replaceFirst("<ram:CategoryCode>S</ram:CategoryCode>",
                                                            "<ram:CategoryCode>Q</ram:CategoryCode>");
      default -> xml.replaceFirst("(<ram:GrandTotalAmount>)[^<]*(</ram:GrandTotalAmount>)",
                                  "$11.00$2");
    };
    assertFalse(faulty.equals(xml),
                "the example was not changed");
    var now = validate(RULES_110,
                       faulty,
                       profile);
    assertFalse(now.isValid());
    assertTrue(ruleIds(now).contains(expected),
               now::toString);
    // Both releases reject the document, so the default behavior does not depend on the release.
    assertFalse(validate(PACKAGED,
                         faulty,
                         profile).isValid());
  }

  @Test
  void rejectsADocumentWithoutInvoiceNumberByTheSchema() throws IOException {
    String xml = example("en16931").replaceFirst("(<rsm:ExchangedDocument>\\s*)<ram:ID>[^<]*</ram:ID>",
                                                 "$1");
    var result = validate(RULES_110,
                          xml,
                          FacturXProfile.EN16931);
    assertFalse(result.isValid());
    assertTrue(ruleIds(result).contains("XSD"),
               result::toString);
  }

  @Test
  void aRuleIdOfRelease109IsRenamedInRelease110() throws IOException {
    String xml = example("extended").replaceFirst("<ram:CategoryCode>S</ram:CategoryCode>",
                                                  "<ram:CategoryCode>Q</ram:CategoryCode>");
    // A policy written for 1.09.2 names BR-FXEXT-S08b; with 1.10.0 the rule is BR-FXEXT-S-08b.
    assertTrue(ruleIds(validate(PACKAGED,
                                xml,
                                FacturXProfile.EXTENDED)).contains("BR-FXEXT-S08b"));
    assertTrue(ruleIds(validate(RULES_110,
                                xml,
                                FacturXProfile.EXTENDED)).contains("BR-FXEXT-S-08b"));
    assertFalse(ruleIds(validate(RULES_110,
                                 xml,
                                 FacturXProfile.EXTENDED)).contains("BR-FXEXT-S08b"));
  }
}
