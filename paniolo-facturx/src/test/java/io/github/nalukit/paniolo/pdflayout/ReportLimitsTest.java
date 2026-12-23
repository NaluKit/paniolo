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
package io.github.nalukit.paniolo.pdflayout;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.PdfLayout;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.validation.ValidationResult;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The validation report as PDF shows a limited number of findings and says so.
 */
class ReportLimitsTest {
  private static final Paniolo  PANIOLO = Paniolo.create();
  private static final Duration LIMIT   = Duration.ofSeconds(20);

  private static ValidationMessage finding(String rule,
                                           Severity severity,
                                           String message) {
    return new ValidationMessage(rule,
                                 severity,
                                 message,
                                 "/Invoice",
                                 ValidationMessage.Stage.SCHEMATRON);
  }

  private static List<ValidationMessage> warnings(int count,
                                                  String message) {
    var findings = new ArrayList<ValidationMessage>();
    for (int i = 0; i < count; i++) {
      findings.add(finding("W-" + i,
                           Severity.WARNING,
                           message));
    }
    return findings;
  }

  private static String text(List<ValidationMessage> findings,
                             Locale language) {
    byte[] pdf = assertTimeoutPreemptively(LIMIT,
                                           () -> PANIOLO.toReportPdf(new ValidationResult("Rules",
                                                                                          findings),
                                                                     "invoice.xml",
                                                                     new byte[0],
                                                                     PdfLayout.of(language)));
    try (var document = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(document)
                                  .replaceAll("\\s+",
                                              " ");
    } catch (IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  @BeforeAll
  static void aReportWithFewFindingsShowsAll() {
    String text = text(warnings(3,
                                "message"),
                       Locale.ENGLISH);
    assertTrue(text.contains("shows all findings") && !text.contains("Not everything is shown"),
               text);
  }

  @Test
  void theMostSevereOfManyFindingsAreShown() {
    var findings = warnings(20_000,
                            "message");
    findings.add(finding("LAST-ERROR",
                         Severity.ERROR,
                         "the only error"));
    String text = text(findings,
                       Locale.ENGLISH);
    assertTrue(text.contains("LAST-ERROR") && text.contains("W-998") && !text.contains("W-999"));
    assertTrue(text.contains("1,000 of 20,001 findings") && !text.contains("shows all findings"));
  }

  @Test
  void theReportSaysSoInEveryLanguage() {
    var findings = warnings(1_001,
                            "message");
    assertTrue(text(findings,
                    Locale.GERMAN).contains("1.000 von 1.001 Befunden"));
    assertTrue(text(findings,
                    Locale.FRENCH).contains("Tout n’est pas affiché"));
  }

  @Test
  void aThousandFindingsAreAllShown() {
    String text = text(warnings(1_000,
                                "message"),
                       Locale.ENGLISH);
    assertTrue(text.contains("W-999") && text.contains("shows all findings"));
  }

  @Test
  void longTextsAreCut() {
    String text = text(List.of(finding("LONG",
                                       Severity.ERROR,
                                       "x ".repeat(5_000_000) + "end"),
                               finding("NEXT",
                                       Severity.ERROR,
                                       "message")),
                       Locale.ENGLISH);
    assertTrue(text.contains("LONG") && text.contains("[…]") && text.contains("NEXT"));
    assertTrue(text.contains("2 of 2 findings") && !text.contains("shows all findings"));
    assertFalse(text.contains("end [") || text.length() > 20_000);
    assertEquals(-1,
                 text.indexOf("x end"));
  }

  @Test
  void manyLongTextsAreShownUpToALimit() {
    String text = text(warnings(1_000,
                                "x ".repeat(100_000)),
                       Locale.ENGLISH);
    assertTrue(text.contains("W-0") && !text.contains("W-999") && text.contains("of 1,000 findings"));
  }
}
