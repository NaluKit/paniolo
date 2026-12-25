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
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Findings for logs and for responses do not quote the document.
 */
class ValidationMessageTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  SECRET  = "DE89370400440532013000";

  private static String cii() {
    return PANIOLO.toXml(InvoiceSamples.basic(InvoiceSamples.invoice())
                                       .build(),
                         InvoiceSyntax.CII);
  }

  private static ValidationMessage finding(ValidationMessage.Stage stage,
                                           String message,
                                           String location) {
    return new ValidationMessage("RULE-1",
                                 Severity.ERROR,
                                 message,
                                 location,
                                 stage);
  }

  @Test
  void theLogHasRuleSeverityAndLocation() {
    assertEquals("ERROR RULE-1 at /Invoice[1]/ID[1]",
                 finding(ValidationMessage.Stage.SCHEMATRON,
                         "secret",
                         "/Q{urn:a}Invoice[1]/Q{urn:b}ID[1]").toLogString());
    assertEquals("ERROR RULE-1 (cvc-datatype-valid.1.2.1) at /a/b[2]",
                 finding(ValidationMessage.Stage.XSD,
                         "cvc-datatype-valid.1.2.1: 'secret' is not a valid value for 'decimal'.",
                         "/a/b[2]").toLogString());
    // Only the schema has codes; any other text may be a value.
    assertEquals("ERROR RULE-1",
                 finding(ValidationMessage.Stage.XML,
                         "cvc-secret: secret",
                         "").toLogString());
    assertEquals("ERROR RULE-1",
                 finding(ValidationMessage.Stage.XSD,
                         null,
                         null).toLogString());
    String line = finding(ValidationMessage.Stage.SCHEMATRON,
                          "secret",
                          "/a\r\nFATAL FORGED" + "/x".repeat(10_000)).toLogString();
    assertTrue(line.length() < 600 && line.lines()
                                          .count() == 1,
               line);
  }

  @Test
  void namesTheDocumentChoosesAreLeftOut() {
    for (var expected : List.of(List.of("/Root/Names/EmbeddedFiles",
                                        "/Root/Names/EmbeddedFiles/secret.xml",
                                        "HYBRID"),
                                List.of("/Root/Names/EmbeddedFiles/EF/Subtype",
                                        "/Root/Names/EmbeddedFiles/EF/Subtype",
                                        "HYBRID"),
                                List.of("BT-131",
                                        "BT-131[line=secret]",
                                        "CALCULATION"),
                                List.of("root/document[0]/pages[0]/font[0]/x[1]",
                                        "root/document[0]/pages[0](3 0 obj PDPage)/font[0](ABC+secret (1))/x[1]",
                                        "PDF_A"))) {
      var finding = finding(ValidationMessage.Stage.valueOf(expected.get(2)),
                            "secret",
                            expected.get(1));
      assertEquals("ERROR RULE-1 at " + expected.get(0),
                   finding.toLogString());
      assertEquals(finding(finding.stage(),
                           "",
                           expected.get(0)),
                   finding.withoutText());
    }
  }

  /**
   * The findings of a document and everything that was written to the error output meanwhile.
   */
  private static synchronized ValidationResult validate(String xml) {
    var original = System.err;
    var output   = new ByteArrayOutputStream();
    ValidationResult result;
    try {
      System.setErr(new PrintStream(output,
                                    true,
                                    StandardCharsets.UTF_8));
      result = PANIOLO.validate(xml);
    } finally {
      System.setErr(original);
    }
    assertEquals("",
                 output.toString(StandardCharsets.UTF_8));
    return result;
  }

  private static void assertNoSecret(ValidationResult result,
                                     String secret) {
    assertFalse(result.isValid());
    var safe = result.withoutTexts();
    assertEquals(result.isValid(),
                 safe.isValid());
    assertEquals(result.messages()
                       .stream()
                       .map(finding -> finding.severity() + " " + finding.ruleId() + " " + finding.stage())
                       .toList(),
                 safe.messages()
                     .stream()
                     .map(finding -> finding.severity() + " " + finding.ruleId() + " " + finding.stage())
                     .toList());
    assertFalse(safe.toString()
                    .contains(secret));
    assertFalse(safe.toXml()
                    .contains(secret));
    for (var finding : result.messages()) {
      assertFalse(finding.toLogString()
                         .contains(secret),
                  finding::toLogString);
      // Without text, the finding is logged the same way.
      assertEquals(finding.toLogString(),
                   finding.withoutText()
                          .toLogString());
    }
    // The complete findings stay as they are.
    assertTrue(result.toXml()
                     .contains(secret));
  }

  @Test
  void aSchemaErrorTellsItsPlaceButNoValue() {
    String xml    = cii();
    String amount = "<ram:LineTotalAmount>";
    assertTrue(xml.contains(amount));
    var result = validate(xml.replaceFirst(amount,
                                           amount + SECRET));
    assertNoSecret(result,
                   SECRET);
    String log = result.messages()
                       .getFirst()
                       .toLogString();
    assertTrue(log.startsWith("ERROR XSD (cvc-") && log.contains("/ram:IncludedSupplyChainTradeLineItem") && log.endsWith("/ram:LineTotalAmount"),
               log);
  }

  @Test
  void rulesThatFailForAValueTellTheirPlaceButNoValue() {
    String xml     = cii();
    var    matcher = java.util.regex.Pattern.compile("<ram:DuePayableAmount>([^<]*)</ram:DuePayableAmount>")
                                            .matcher(xml);
    assertTrue(matcher.find());
    String amount = "<ram:DuePayableAmount>98765.43</ram:DuePayableAmount>";
    var    result = validate(xml.replace(matcher.group(),
                                         amount + amount));
    assertNoSecret(result,
                   "98765.43");
    var failed = result.messages()
                       .stream()
                       .filter(finding -> finding.ruleId()
                                                 .equals("PANIOLO-RULES"))
                       .findFirst()
                       .orElseThrow();
    assertTrue(failed.toLogString()
                     .startsWith("FATAL PANIOLO-RULES at /rsm:CrossIndustryInvoice/"),
               failed::toLogString);
  }
}
