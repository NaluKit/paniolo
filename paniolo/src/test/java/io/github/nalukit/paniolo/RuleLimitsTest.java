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

import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.validation.ValidationResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.List;
import java.util.function.IntUnaryOperator;

import static io.github.nalukit.paniolo.LimitSamples.PANIOLO;
import static io.github.nalukit.paniolo.LimitSamples.with;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The validation of documents with long texts, many VAT breakdowns, many or nested lines, and many
 * findings ends in a short time.
 */
class RuleLimitsTest {
  private static final Duration LIMIT    = Duration.ofSeconds(2);
  /**
   * For large documents that are not refused, on a slow computer.
   */
  private static final Duration LARGE    = Duration.ofSeconds(60);
  private static final String   CII_LINE = "ram:IncludedSupplyChainTradeLineItem";
  private static final String   EXTENDED = "urn:cen.eu:en16931:2017#conformant#urn:factur-x.eu:1p0:extended";

  /**
   * Control: the unchanged invoices are checked. It also compiles the rules before time is measured.
   */
  @BeforeAll
  static void theUnchangedInvoicesAreChecked() {
    for (var syntax : InvoiceSyntax.values()) {
      assertTrue(PANIOLO.validate(LimitSamples.invoice(syntax))
                        .isValid());
      assertRulesApplied(PANIOLO.validate(version20(syntax)));
    }
    assertRulesApplied(PANIOLO.validate(lines(3,
                                              line -> line - 1)));
  }

  @AfterEach
  void restoreTheDefaults() {
    System.clearProperty(Paniolo.MAX_VAT_BREAKDOWNS);
    System.clearProperty(Paniolo.MAX_VAT_COMPARISONS);
    System.clearProperty(Paniolo.MAX_FINDINGS);
  }

  private static ValidationResult validated(Duration limit,
                                            String xml) {
    return assertTimeoutPreemptively(limit,
                                     () -> PANIOLO.validate(xml));
  }

  private static boolean has(ValidationResult result,
                             String rule) {
    return result.messages()
                 .stream()
                 .anyMatch(message -> rule.equals(message.ruleId()));
  }

  private static void assertRulesApplied(ValidationResult result) {
    assertTrue(result.messages()
                     .stream()
                     .noneMatch(message -> message.ruleId()
                                                  .startsWith("PANIOLO-") || message.stage() == ValidationMessage.Stage.XSD || message.stage() == ValidationMessage.Stage.XML),
               () -> result.messages()
                           .toString());
  }

  private static ValidationMessage assertRefused(ValidationResult result,
                                                 String rule) {
    assertFalse(result.isValid());
    assertEquals(1,
                 result.messages()
                       .size(),
                 () -> result.messages()
                             .toString());
    var finding = result.messages()
                        .get(0);
    assertEquals(rule,
                 finding.ruleId());
    assertEquals(Severity.FATAL,
                 finding.severity());
    return finding;
  }

  private static String telephone(InvoiceSyntax syntax,
                                  String number) {
    return with(LimitSamples.invoice(syntax),
                syntax == InvoiceSyntax.CII ?
                "ram:CompleteNumber" :
                "cbc:Telephone",
                number);
  }

  @ParameterizedTest
  @EnumSource(InvoiceSyntax.class)
  void aLongTelephoneNumberIsChecked(InvoiceSyntax syntax) {
    String half = "x".repeat(100_000);
    assertTrue(has(validated(LIMIT,
                             telephone(syntax,
                                       half + "1" + half + "2")),
                   "BR-DE-27"));
    assertFalse(has(validated(LIMIT,
                              telephone(syntax,
                                        half + "1" + half + "23")),
                    "BR-DE-27"));
  }

  @ParameterizedTest
  @CsvSource({ "abc, true",
               "a1, true",
               "1 b 2, true",
               "1 b 2 c 3, false",
               "+49 30 123456, false" })
  void aTelephoneNumberNeedsThreeDigits(String number,
                                        boolean reported) {
    for (var syntax : InvoiceSyntax.values()) {
      assertEquals(reported,
                   has(PANIOLO.validate(telephone(syntax,
                                                  number)),
                       "BR-DE-27"));
    }
  }

  private static String version20(InvoiceSyntax syntax) {
    return LimitSamples.invoice(syntax)
                       .replace("xrechnung_3.0",
                                "xrechnung_2.0")
                       .replace("urn:xeinkauf.de:kosit:xrechnung",
                                "urn:xoev-de:kosit:standard:xrechnung");
  }

  @ParameterizedTest
  @EnumSource(InvoiceSyntax.class)
  void paymentTermsWithManyLineBreaksAreChecked(InvoiceSyntax syntax) {
    String discount = "#SKONTO#TAGE=7#PROZENT=2.00#";
    for (String terms : List.of(discount + "\n".repeat(100_000) + "b",
                                discount + "\n".repeat(100_000))) {
      String xml = version20(syntax);
      assertRulesApplied(validated(LIMIT,
                                   syntax == InvoiceSyntax.CII ?
                                   withCiiTerms(xml,
                                                terms) :
                                   LimitSamples.withUblTerms(xml,
                                                             terms)));
    }
  }

  private static String withCiiTerms(String xml,
                                     String terms) {
    String group = "<ram:SpecifiedTradePaymentTerms>";
    assertTrue(xml.contains(group) && !xml.contains(group + "<ram:Description>"));
    return xml.replace(group,
                       group + "<ram:Description>" + terms + "</ram:Description>");
  }

  /**
   * The document with the last element of the name several times.
   */
  private static String repeated(String xml,
                                 String element,
                                 int count) {
    int start = xml.lastIndexOf("<" + element + ">");
    int end   = xml.lastIndexOf("</" + element + ">") + element.length() + 3;
    assertTrue(start > 0 && end > start);
    return xml.substring(0,
                         start) + xml.substring(start,
                                                end)
                                     .repeat(count) + xml.substring(end);
  }

  private static String breakdowns(InvoiceSyntax syntax,
                                   int count) {
    String xml = LimitSamples.invoice(syntax);
    return syntax == InvoiceSyntax.CII ?
           repeated(xml,
                    "ram:ApplicableTradeTax",
                    count) :
           repeated(xml,
                    "cac:TaxSubtotal",
                    count);
  }

  @ParameterizedTest
  @EnumSource(InvoiceSyntax.class)
  void manyVatBreakdownsAreRefused(InvoiceSyntax syntax) {
    for (int count : List.of(201,
                             5_000)) {
      var finding = assertRefused(validated(LIMIT,
                                            breakdowns(syntax,
                                                       count)),
                                  "PANIOLO-VAT-BREAKDOWNS");
      assertTrue(finding.message()
                        .contains(count + " VAT breakdowns") && finding.message()
                                                                       .contains(Paniolo.MAX_VAT_BREAKDOWNS),
                 finding::message);
    }
    assertRulesApplied(validated(LARGE,
                                 breakdowns(syntax,
                                            200)));
    System.setProperty(Paniolo.MAX_VAT_BREAKDOWNS,
                       "3");
    assertRulesApplied(validated(LARGE,
                                 breakdowns(syntax,
                                            3)));
    assertRefused(validated(LIMIT,
                            breakdowns(syntax,
                                       4)),
                  "PANIOLO-VAT-BREAKDOWNS");
  }

  @ParameterizedTest
  @CsvSource({ "CII, ram:IncludedSupplyChainTradeLineItem",
               "UBL, cac:InvoiceLine" })
  void manyVatBreakdownsOfManyLinesAreRefused(InvoiceSyntax syntax,
                                              String line) {
    var finding = assertRefused(validated(LIMIT,
                                          repeated(breakdowns(syntax,
                                                              200),
                                                   line,
                                                   2_000)),
                                "PANIOLO-VAT-BREAKDOWNS");
    assertTrue(finding.message()
                      .contains("200 VAT breakdowns") && finding.message()
                                                                .contains(Paniolo.MAX_VAT_COMPARISONS),
               finding::message);
    // The breakdowns of the lines do not count, and up to ten of the document are usual.
    System.setProperty(Paniolo.MAX_VAT_COMPARISONS,
                       "1");
    assertRulesApplied(validated(LARGE,
                                 repeated(breakdowns(syntax,
                                                     10),
                                          line,
                                          300)));
    assertRefused(validated(LIMIT,
                            breakdowns(syntax,
                                       11)),
                  "PANIOLO-VAT-BREAKDOWNS");
  }

  @ParameterizedTest
  @CsvSource({ "CII, ram:IncludedSupplyChainTradeLineItem",
               "UBL, cac:InvoiceLine" })
  void aLargeInvoiceWithThreeVatRatesIsChecked(InvoiceSyntax syntax,
                                               String line) {
    assertRulesApplied(validated(LARGE,
                                 repeated(breakdowns(syntax,
                                                     3),
                                          line,
                                          8_000)));
  }

  /**
   * An invoice of the profile EXTENDED; the operator gives the parent of a line, counted from 1, or 0.
   */
  private static String lines(int count,
                              IntUnaryOperator parent) {
    String xml   = LimitSamples.invoice(InvoiceSyntax.CII)
                               .replaceFirst("urn:cen\\.eu:en16931:2017[^<]*",
                                             EXTENDED);
    int    start = xml.indexOf("<" + CII_LINE + ">");
    int    end   = xml.lastIndexOf("</" + CII_LINE + ">") + CII_LINE.length() + 3;
    String line  = xml.substring(start,
                                 xml.indexOf("</" + CII_LINE + ">") + CII_LINE.length() + 3);
    int    id    = line.indexOf("<ram:LineID>");
    int    after = line.indexOf("</ram:LineID>") + "</ram:LineID>".length();
    var    all   = new StringBuilder(xml.substring(0,
                                                   start));
    for (int i = 1; i <= count; i++) {
      int above = parent.applyAsInt(i);
      all.append(line,
                 0,
                 id)
         .append("<ram:LineID>")
         .append(i)
         .append("</ram:LineID>")
         .append(above == 0 ?
                 "" :
                 "<ram:ParentLineID>" + above + "</ram:ParentLineID>")
         .append("<ram:LineStatusReasonCode>")
         .append(i == count ?
                 "DETAIL" :
                 "GROUP")
         .append("</ram:LineStatusReasonCode>")
         .append(line.substring(after));
    }
    return all.append(xml.substring(end))
              .toString();
  }

  @Test
  void linesThatAreNestedTooDeeplyAreRefused() {
    for (int depth : List.of(101,
                             8_000)) {
      var finding = assertRefused(validated(LIMIT,
                                            lines(depth,
                                                  line -> line - 1)),
                                  "PANIOLO-LINE-DEPTH");
      assertTrue(finding.message()
                        .contains("100 levels"),
                 finding::message);
      // The order of the lines does not matter.
      assertRefused(validated(LIMIT,
                              lines(depth,
                                    line -> (line + 1) % (depth + 1))),
                    "PANIOLO-LINE-DEPTH");
    }
    assertRulesApplied(validated(LARGE,
                                 lines(100,
                                       line -> line - 1)));
  }

  @Test
  void manyLinesBelowOneLineAndLinesInACircleAreChecked() {
    assertRulesApplied(validated(LARGE,
                                 lines(4_000,
                                       line -> line == 1 ?
                                               0 :
                                               1)));
    assertRulesApplied(validated(LARGE,
                                 lines(200,
                                       line -> line % 200 + 1)));
  }

  @Test
  void manyElementsOfZugferd1AreCheckedByAllRules() {
    String xml    = LimitSamples.zugferd1();
    var    before = LimitSamples.PANIOLO.validate(xml);
    String line   = "ram:IncludedSupplyChainTradeLineItem";
    int    start  = xml.indexOf("<" + line + ">");
    int    end    = xml.indexOf("</" + line + ">") + line.length() + 3;
    String many   = xml.substring(0,
                                  end) + xml.substring(start,
                                                       end)
                                            .repeat(2_000) + xml.substring(end);
    var    limit  = Duration.ofSeconds(10);
    var    result = validated(limit,
                              many);
    assertEquals(before.isValid(),
                 result.isValid(),
                 () -> result.messages()
                             .toString());
    // an element that is not used in the last line is found there
    int  last  = many.lastIndexOf("</" + line + ">");
    var  other = validated(limit,
                           many.substring(0,
                                          last) + "<ram:SpecifiedMarketplace><ram:Name>x</ram:Name></ram:SpecifiedMarketplace>" + many.substring(last));
    assertFalse(other.isValid());
  }

  @Test
  void theSchemaCheckEndsAfterManyFindings() {
    String xml    = LimitSamples.invoice(InvoiceSyntax.CII);
    int    end    = xml.indexOf("<" + CII_LINE + ">");
    var    result = validated(LIMIT,
                              xml.substring(0,
                                            end) + ("<" + CII_LINE + "/>").repeat(200_000) + xml.substring(end));
    assertFalse(result.isValid());
    assertEquals(1_001,
                 result.messages()
                       .size());
    var last = result.messages()
                     .get(1_000);
    assertEquals("PANIOLO-FINDINGS",
                 last.ruleId());
    assertEquals(Severity.FATAL,
                 last.severity());
    assertTrue(last.message()
                   .contains("not listed"),
               last::message);
  }

  @Test
  void fewerFindingsOfTheSchemaAreAllReported() {
    String xml    = LimitSamples.invoice(InvoiceSyntax.CII);
    int    end    = xml.indexOf("<" + CII_LINE + ">");
    var    result = validated(LIMIT,
                              xml.substring(0,
                                            end) + ("<" + CII_LINE + "/>").repeat(900) + xml.substring(end));
    assertEquals(900,
                 result.messages()
                       .size());
    assertFalse(has(result,
                    "PANIOLO-FINDINGS"));
  }

  /**
   * An invoice whose lines all violate a rule: the unit code is unknown.
   */
  private static String linesWithFindings(InvoiceSyntax syntax,
                                          int lines) {
    String name  = syntax == InvoiceSyntax.CII ?
                   CII_LINE :
                   "cac:InvoiceLine";
    String xml   = LimitSamples.invoice(syntax)
                               .replaceAll("unitCode=\"[^\"]*\"",
                                           "unitCode=\"UNKNOWN\"");
    int    start = xml.indexOf("<" + name + ">");
    int    end   = xml.indexOf("</" + name + ">") + name.length() + 3;
    return xml.substring(0,
                         start) + xml.substring(start,
                                                end)
                                     .repeat(lines) + xml.substring(end);
  }

  @ParameterizedTest
  @EnumSource(InvoiceSyntax.class)
  void theCheckOfTheRulesEndsAfterManyFindings(InvoiceSyntax syntax) {
    var all = validated(LARGE,
                        linesWithFindings(syntax,
                                          30));
    assertFalse(has(all,
                    "PANIOLO-FINDINGS"));
    int count = all.messages()
                   .size();
    assertTrue(count > 30,
               () -> all.messages()
                        .toString());
    System.setProperty(Paniolo.MAX_FINDINGS,
                       "20");
    var some = validated(LARGE,
                         linesWithFindings(syntax,
                                           30));
    assertFalse(some.isValid());
    // The findings before the limit are the same, in the same order.
    assertEquals(all.messages()
                    .subList(0,
                             20),
                 some.messages()
                     .subList(0,
                              20));
    assertEquals(21,
                 some.messages()
                     .size());
    assertEquals("PANIOLO-FINDINGS",
                 some.messages()
                     .get(20)
                     .ruleId());
  }

  @Test
  void theDefaultLimitsTheFindingsOfALargeDocument() {
    var result = validated(LARGE,
                           linesWithFindings(InvoiceSyntax.UBL,
                                             8_000));
    assertFalse(result.isValid());
    assertEquals(Paniolo.DEFAULT_MAX_FINDINGS + 1,
                 result.messages()
                       .size());
    assertTrue(has(result,
                   "PANIOLO-FINDINGS"));
  }
}
