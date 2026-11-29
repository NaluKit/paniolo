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
package io.github.nalukit.paniolo;

import io.github.nalukit.paniolo.rules.xrechnung.XrechnungRules;
import io.github.nalukit.paniolo.validation.InvoiceValidator;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.validation.ValidationProfile;
import io.github.nalukit.paniolo.validation.ValidationResult;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A document that states only EN 16931 keeps the original severities of the EN 16931 rules: the
 * overrides of the XRechnung scenario do not apply to it.
 */
class PlainEn16931SeverityTest {
  private static final Paniolo PANIOLO = Paniolo.create();

  private static byte[] load(String name) throws IOException {
    try (InputStream in = PlainEn16931SeverityTest.class.getResourceAsStream("/regression/severity/" + name + ".xml")) {
      return in.readAllBytes();
    }
  }

  private static Set<Severity> severities(ValidationResult result,
                                          String ruleId) {
    return result.messages()
                 .stream()
                 .filter(m -> ruleId.equals(m.ruleId()))
                 .map(ValidationMessage::severity)
                 .collect(Collectors.toSet());
  }

  private static ValidationResult explicit(byte[] xml,
                                           ValidationProfile.Syntax syntax) {
    return new InvoiceValidator(ValidationProfile.en16931(XrechnungRules.bundle(),
                                                          syntax)).validate(xml);
  }

  @Test
  void ciiSr465IsOnlyAWarning() throws IOException {
    var xml    = load("CONTROL-CII-CII-SR-465");
    var result = PANIOLO.validate(xml);
    assertEquals(Set.of(Severity.WARNING),
                 severities(result,
                            "CII-SR-465"));
    assertTrue(result.isValid());
    assertTrue(explicit(xml,
                        ValidationProfile.Syntax.CII).isValid());
  }

  @Test
  void brCl21IsFatalInCiiAndUbl() throws IOException {
    for (var entry : List.of(new Object[]{"CONTROL-CII-BR-CL-21-ISOLATED", ValidationProfile.Syntax.CII},
                             new Object[]{"CONTROL-CII-BR-CL-21", ValidationProfile.Syntax.CII},
                             new Object[]{"CONTROL-UBL-BR-CL-21", ValidationProfile.Syntax.UBL_INVOICE})) {
      var xml      = load((String) entry[0]);
      var syntax   = (ValidationProfile.Syntax) entry[1];
      var auto     = PANIOLO.validate(xml);
      var expected = explicit(xml,
                              syntax);
      assertFalse(auto.isValid(),
                  (String) entry[0]);
      assertEquals(severities(expected,
                              "BR-CL-21"),
                   severities(auto,
                              "BR-CL-21"),
                   (String) entry[0]);
      assertTrue(severities(auto,
                            "BR-CL-21").contains(Severity.FATAL),
                 (String) entry[0]);
      assertEquals(expected.isValid(),
                   auto.isValid(),
                   (String) entry[0]);
    }
  }

  @Test
  void explicitTypeAgreesWithAutomaticSelection() throws IOException {
    var xml = load("CONTROL-UBL-BR-CL-21");
    assertFalse(PANIOLO.validate(xml,
                                 ValidationProfile.Syntax.UBL_INVOICE)
                       .isValid());
  }
}
