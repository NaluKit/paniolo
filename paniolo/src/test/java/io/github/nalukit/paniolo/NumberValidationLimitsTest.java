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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.List;

import static io.github.nalukit.paniolo.LimitSamples.PANIOLO;
import static io.github.nalukit.paniolo.LimitSamples.with;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Numbers of any length are valid for the schemas, but calculating with them takes a time that grows
 * with the square of the length: the validation reports them before the rules run.
 */
class NumberValidationLimitsTest {
  private static final String   RULE  = "PANIOLO-NUMBER-LENGTH";
  private static final Duration LIMIT = Duration.ofSeconds(2);

  /**
   * Control: the unchanged invoices are valid. It also compiles the rules before time is measured.
   */
  @BeforeAll
  static void theUnchangedInvoicesAreValid() {
    for (var syntax : InvoiceSyntax.values()) {
      var result = PANIOLO.validate(LimitSamples.invoice(syntax));
      assertTrue(result.isValid(),
                 () -> result.messages()
                             .toString());
    }
  }

  private static ValidationResult validated(String xml) {
    return assertTimeoutPreemptively(LIMIT,
                                     () -> PANIOLO.validate(xml));
  }

  private static List<ValidationMessage> found(ValidationResult result) {
    return result.messages()
                 .stream()
                 .filter(message -> RULE.equals(message.ruleId()))
                 .toList();
  }

  @ParameterizedTest
  @CsvSource({ "CII, ram:ChargeAmount",
               "CII, ram:BilledQuantity",
               "CII, ram:RateApplicablePercent",
               "CII, ram:LineTotalAmount",
               "CII, ram:GrandTotalAmount",
               "UBL, cbc:PriceAmount",
               "UBL, cbc:InvoicedQuantity",
               "UBL, cbc:Percent",
               "UBL, cbc:LineExtensionAmount",
               "UBL, cbc:PayableAmount" })
  void aLongNumberIsReportedBeforeTheRulesRun(InvoiceSyntax syntax,
                                              String element) {
    for (String number : List.of("1".repeat(1_000_000),
                                 "0." + "1".repeat(1_000_000),
                                 "-" + "0".repeat(1_000_000) + "1",
                                 "1".repeat(65))) {
      var result = validated(with(LimitSamples.invoice(syntax),
                                  element,
                                  number));
      assertFalse(result.isValid());
      var findings = found(result);
      assertEquals(1,
                   findings.size(),
                   () -> result.messages()
                               .toString());
      var finding = findings.get(0);
      assertEquals(Severity.FATAL,
                   finding.severity());
      assertTrue(finding.message()
                        .contains(element) && finding.message()
                                                     .length() < 200,
                 finding::message);
      assertTrue(finding.location()
                        .contains(element),
                 finding::location);
    }
  }

  @Test
  void aNumberSplitByCommentsIsReported() {
    String xml = LimitSamples.invoice(InvoiceSyntax.CII);
    int    end = xml.indexOf("</ram:ChargeAmount>");
    var result = validated(xml.substring(0,
                                         end) + "0".repeat(40) + "<!-- -->" + "0".repeat(40) + xml.substring(end));
    assertEquals(1,
                 found(result).size(),
                 () -> result.messages()
                             .toString());
  }

  @Test
  void aNumberOfTheLargestLengthIsLeftToTheRules() {
    String xml    = LimitSamples.invoice(InvoiceSyntax.CII);
    String amount = xml.replaceFirst("(?s).*?<ram:ChargeAmount>([^<]*)<.*",
                                     "$1");
    // White space around the number does not count.
    var result = validated(with(xml,
                                "ram:ChargeAmount",
                                " ".repeat(100) + "0".repeat(64 - amount.length()) + amount + "\n"));
    assertTrue(result.isValid(),
               () -> result.messages()
                           .toString());
  }

  /**
   * The names of these UBL groups end like those of numbers; their contents together are longer than
   * a number may be.
   */
  @Test
  void aGroupIsNoNumber() {
    String xml = LimitSamples.invoice(InvoiceSyntax.UBL);
    String group = "<cac:PaymentExchangeRate><cbc:SourceCurrencyCode>EUR</cbc:SourceCurrencyCode>" +
                   "<cbc:TargetCurrencyCode>USD</cbc:TargetCurrencyCode><cbc:CalculationRate>" + "0".repeat(59) + "1.1" + "</cbc:CalculationRate>" +
                   "<cbc:Date>2026-01-01</cbc:Date></cac:PaymentExchangeRate>";
    var result = validated(xml.replaceFirst("<cac:TaxTotal>",
                                            group + "<cac:TaxTotal>"));
    assertEquals(List.of(),
                 found(result));
  }

  @Test
  void aLongIdentifierIsNoNumber() {
    var result = validated(with(LimitSamples.invoice(InvoiceSyntax.CII),
                                "ram:ID",
                                "1".repeat(100)));
    assertEquals(List.of(),
                 found(result));
  }
}
