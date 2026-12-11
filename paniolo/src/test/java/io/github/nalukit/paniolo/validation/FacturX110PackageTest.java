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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks all five profiles against the rules of Factur-X 1.10.0 (ZUGFeRD 2.6) and compares the
 * result with the packaged release 1.09.2. The test runs only if {@code PANIOLO_FACTURX_RULES}
 * names the extracted package, e.g. the folder {@code Schema} of {@code ZUGFeRD_2.6.0_DE.zip}; with
 * another release or without the variable it is skipped. The examples are those of the package, one
 * per profile; the faulty documents are derived from them.
 */
class FacturX110PackageTest {
  private static final Paniolo PACKAGED = Paniolo.create();
  private static Paniolo rules110;

  @BeforeAll
  static void selectPackage() throws IOException {
    String directory = System.getenv("PANIOLO_FACTURX_RULES");
    assumeTrue(directory != null && !directory.isBlank(),
               "PANIOLO_FACTURX_RULES names no package");
    try (Stream<Path> files = Files.walk(Path.of(directory))) {
      boolean is110 = files.filter(file -> file.getFileName()
                                               .toString()
                                               .equals("FACTUR-X_MINIMUM_codedb.xml"))
                           .anyMatch(file -> {
                             try {
                               return Files.readString(file,
                                                       StandardCharsets.UTF_8)
                                           .contains("Version: 1.10.0");
                             } catch (IOException e) {
                               return false;
                             }
                           });
      assumeTrue(is110,
                 "the package is not Factur-X 1.10.0");
    }
    rules110 = Paniolo.builder()
                      .facturXRules(Path.of(directory))
                      .build();
  }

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
    var    now = validate(rules110,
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
    var now = validate(rules110,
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
    var result = validate(rules110,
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
    assertTrue(ruleIds(validate(rules110,
                                xml,
                                FacturXProfile.EXTENDED)).contains("BR-FXEXT-S-08b"));
    assertFalse(ruleIds(validate(rules110,
                                 xml,
                                 FacturXProfile.EXTENDED)).contains("BR-FXEXT-S08b"));
  }
}
