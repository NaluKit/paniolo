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
import io.github.nalukit.paniolo.rules.facturx.FacturXRules;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Selecting the Factur-X rule release: the official MINIMUM rules of Factur-X 1.10.0 (ZUGFeRD 2.6),
 * the default, state a rule id and the flag warning for each report; those of the previous release
 * 1.09.2 ({@code FacturXRules.zugferd25()}) do not. The selection is explicit, because the documents
 * of both releases carry the same specification identifier; the rules of 1.09.2 and their
 * severities stay unchanged.
 */
class FacturXRuleVersionTest {
  private static final Set<String> IDS_110 = Set.of("FX-SCH-R-001535",
                                                    "FX-SCH-R-001540",
                                                    "FX-SCH-R-001581",
                                                    "FX-SCH-R-001569",
                                                    "FX-SCH-R-001568");

  private static Path rules110() {
    return FacturXRules.bundle();
  }

  private static byte[] upstreamMinimum() throws IOException {
    try (var input = FacturXRuleVersionTest.class.getResourceAsStream("/facturx-1.10-examples/upstream-minimum.xml")) {
      return input.readAllBytes();
    }
  }

  private static Map<String, Severity> schematron(ValidationResult result) {
    var found = new LinkedHashMap<String, Severity>();
    for (var message : result.messages()) {
      if (message.stage() == ValidationMessage.Stage.SCHEMATRON) {
        found.put(message.ruleId(),
                  message.severity());
      }
    }
    return found;
  }

  @Test
  void officialRulesOf110KeepTheirIdsAndWarningFlags() throws Exception {
    var paniolo = Paniolo.builder()
                         .facturXRules(rules110())
                         .build();
    var result  = paniolo.validate(upstreamMinimum());
    assertTrue(result.isValid(),
               result::toString);
    assertTrue(result.hasWarnings());
    var found = schematron(result);
    assertEquals(IDS_110,
                 found.keySet());
    assertTrue(found.values()
                    .stream()
                    .allMatch(severity -> severity == Severity.WARNING));
  }

  @Test
  void warningsAreRejectedByThePolicyOnly() throws Exception {
    var paniolo = Paniolo.builder()
                         .facturXRules(rules110())
                         .build();
    var result  = paniolo.validate(upstreamMinimum());
    var lenient = AcceptancePolicy.officialRules()
                                  .evaluate(result);
    assertTrue(lenient.valid());
    assertTrue(lenient.accepted());
    var strict = AcceptancePolicy.officialRules()
                                 .rejectOnWarnings()
                                 .evaluate(result);
    assertTrue(strict.valid());
    assertFalse(strict.accepted());
    var named = AcceptancePolicy.officialRules()
                                .rejectOn("FX-SCH-R-001540")
                                .evaluate(result);
    assertFalse(named.accepted());
    assertEquals(List.of("FX-SCH-R-001540"),
                 named.blockingRules());
  }

  @Test
  void overridesTheSeverityOfOneOfficialRule() throws Exception {
    var profile    = ValidationProfile.facturX(rules110(),
                                               "MINIMUM");
    var overridden = new ValidationProfile(profile.name(),
                                           profile.resourceRoot(),
                                           profile.schema(),
                                           profile.schematronStylesheets(),
                                           Map.of("FX-SCH-R-001581",
                                                  Severity.ERROR),
                                           profile.documents());
    var result = new InvoiceValidator(overridden).validate(upstreamMinimum());
    assertFalse(result.isValid());
    var found = schematron(result);
    assertEquals(Severity.ERROR,
                 found.get("FX-SCH-R-001581"));
    assertEquals(4,
                 found.values()
                      .stream()
                      .filter(severity -> severity == Severity.WARNING)
                      .count());
  }

  @Test
  void rulesOf109KeepTheirGroupIdsAndSeverities() throws Exception {
    var result = Paniolo.builder()
                        .facturXRules(FacturXRules.zugferd25())
                        .build()
                        .validate(upstreamMinimum());
    var found = schematron(result);
    // The 1.09.2 rules state no id: the group id stays, with the error severity of an unflagged report.
    assertEquals(Set.of(ValidationMessage.RULE_SCHEMATRON_REPORT),
                 found.keySet());
    assertEquals(Severity.ERROR,
                 found.get(ValidationMessage.RULE_SCHEMATRON_REPORT));
    assertFalse(result.isValid());
  }

  @Test
  void overridesTheGroupIdOfRelease109AsFallback() throws Exception {
    var profile = ValidationProfile.facturX(FacturXRules.zugferd25(),
                                            "MINIMUM");
    var overridden = new ValidationProfile(profile.name(),
                                           profile.resourceRoot(),
                                           profile.schema(),
                                           profile.schematronStylesheets(),
                                           Map.of(ValidationMessage.RULE_SCHEMATRON_REPORT,
                                                  Severity.WARNING),
                                           profile.documents());
    var result = new InvoiceValidator(overridden).validate(upstreamMinimum());
    assertTrue(result.isValid(),
               result::toString);
    assertEquals(Severity.WARNING,
                 schematron(result).get(ValidationMessage.RULE_SCHEMATRON_REPORT));
  }
}
