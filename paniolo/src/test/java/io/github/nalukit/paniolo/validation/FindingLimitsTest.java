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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The stylesheets of a profile share one budget for the number and the texts of their findings.
 */
class FindingLimitsTest {
  @TempDir
  Path directory;

  @BeforeEach
  void setTheLimit() {
    System.setProperty(Paniolo.MAX_FINDINGS,
                       "10");
  }

  @AfterEach
  void restoreTheDefault() {
    System.clearProperty(Paniolo.MAX_FINDINGS);
  }

  private Path stylesheet(String name,
                          String body)
      throws Exception {
    return Files.writeString(directory.resolve(name),
                             """
                             <xsl:stylesheet version="2.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
                               xmlns:svrl="http://purl.oclc.org/dsdl/svrl">
                               <xsl:template match="/">
                             """ + body + "</xsl:template></xsl:stylesheet>");
  }

  /**
   * A stylesheet that reports every element of the name, with its content as text.
   */
  private Path reporting(String element,
                         String severity)
      throws Exception {
    return stylesheet(element + ".xsl",
                      """
                      <svrl:schematron-output>
                        <xsl:for-each select="//%s">
                          <svrl:fired-rule context="x"/>
                          <svrl:failed-assert id="R-%s" flag="%s" location="/d"><svrl:text><xsl:value-of select="."/></svrl:text></svrl:failed-assert>
                        </xsl:for-each>
                      </svrl:schematron-output>
                      """.formatted(element,
                                    element,
                                    severity));
  }

  /**
   * A stylesheet whose execution fails, to see that it is not reached.
   */
  private Path notReached()
      throws Exception {
    return stylesheet("not-reached.xsl",
                      "<no-svrl/>");
  }

  private ValidationResult validate(String content,
                                    Path... stylesheets) {
    return new InvoiceValidator(new ValidationProfile("Test",
                                                      directory,
                                                      null,
                                                      List.of(stylesheets),
                                                      Map.of()),
                                true).validate("<d>" + content + "</d>");
  }

  private static void assertEnded(ValidationResult result,
                                  int findings) {
    assertFalse(result.isValid());
    assertEquals(findings + 1,
                 result.messages()
                       .size());
    var last = result.messages()
                     .getLast();
    assertEquals(InvoiceValidator.FINDINGS,
                 last.ruleId());
    assertEquals(Severity.FATAL,
                 last.severity());
    assertEquals(ValidationMessage.Stage.SCHEMATRON,
                 last.stage());
    assertTrue(last.message()
                   .contains("not listed") && last.message()
                                                  .contains(Paniolo.MAX_FINDINGS),
               last::message);
    // The statistics count the findings that are listed.
    assertEquals(findings,
                 result.statistics()
                       .schematron()
                       .stream()
                       .mapToInt(SchematronStatistics::failedAsserts)
                       .sum());
    assertTrue(result.toXml()
                     .contains(InvoiceValidator.FINDINGS));
  }

  @Test
  void asManyFindingsAsAllowedAreReported()
      throws Exception {
    var result = validate("<a>1</a>".repeat(4) + "<b>2</b>".repeat(6),
                          reporting("a",
                                    "warning"),
                          reporting("b",
                                    "information"));
    assertTrue(result.isValid());
    assertEquals(List.of("R-a",
                         "R-a",
                         "R-a",
                         "R-a",
                         "R-b",
                         "R-b",
                         "R-b",
                         "R-b",
                         "R-b",
                         "R-b"),
                 result.messages()
                       .stream()
                       .map(ValidationMessage::ruleId)
                       .toList());
    assertEquals(2,
                 result.statistics()
                       .schematron()
                       .size());
  }

  @Test
  void theFindingsOfAllStylesheetsCountTogether()
      throws Exception {
    // Also warnings: whether the rules not evaluated report an error is unknown.
    var result = validate("<a>1</a>".repeat(4) + "<b>2</b>".repeat(500),
                          reporting("a",
                                    "warning"),
                          reporting("b",
                                    "warning"),
                          notReached());
    assertEnded(result,
                10);
    assertEquals(List.of("a.xsl",
                         "b.xsl"),
                 result.statistics()
                       .schematron()
                       .stream()
                       .map(SchematronStatistics::stylesheet)
                       .toList());
    // The transformation ended with the first finding too many.
    assertEquals(4 + 7,
                 result.statistics()
                       .firedRules());
  }

  @Test
  void theStylesheetAfterTheLimitIsNotExecuted()
      throws Exception {
    var second = notReached();
    var first = reporting("a",
                          "error");
    assertThrows(ValidationException.class,
                 () -> validate("<a>1</a>".repeat(10),
                                first,
                                second));
    assertEnded(validate("<a>1</a>".repeat(11),
                         first,
                         second),
                10);
  }

  @Test
  void theTextsAreLimitedTogether()
      throws Exception {
    // 10 findings may have 10,000 characters; the location has 2.
    var a = reporting("a",
                      "warning");
    var b = reporting("b",
                      "warning");
    assertTrue(validate("<a>" + "x".repeat(9_998) + "</a>",
                        a,
                        b).isValid());
    assertEnded(validate("<a>" + "x".repeat(9_999) + "</a>",
                         a,
                         b),
                0);
    assertTrue(validate("<a>" + "x".repeat(4_998) + "</a><b>" + "x".repeat(4_998) + "</b>",
                        a,
                        b).isValid());
    assertEnded(validate("<a>" + "x".repeat(4_998) + "</a><b>" + "x".repeat(4_999) + "</b>",
                         a,
                         b),
                1);
  }

  @Test
  void everyDocumentHasItsOwnBudget()
      throws Exception {
    var validator = new InvoiceValidator(new ValidationProfile("Test",
                                                               directory,
                                                               null,
                                                               List.of(reporting("a",
                                                                                 "warning")),
                                                               Map.of()));
    for (int i = 0; i < 5; i++) {
      assertTrue(validator.validate("<d>" + "<a>1</a>".repeat(10) + "</d>")
                          .isValid());
    }
  }
}
