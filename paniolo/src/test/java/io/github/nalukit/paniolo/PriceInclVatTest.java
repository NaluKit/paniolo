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

import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.rules.facturx.FacturXRules;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Prices including VAT of Factur-X 1.10.0 (BT-X-619 to BT-X-622) in an EXTENDED line: the model keeps
 * them, a new export writes them again, the calculation check relates them, and a seller in Germany
 * gets a notice.
 */
class PriceInclVatTest {
  private static final Paniolo PANIOLO = Paniolo.builder()
                                                .calculationCheck(true)
                                                .build();

  /**
   * Gross price 20.13 with allowances 1.00 and 2.00, net price 17.13, VAT 7 %: including VAT 21.54,
   * 1.07, 2.14 and 18.33.
   */
  private static String withPricesInclVat(String net) {
    try (InputStream input = PriceInclVatTest.class.getResourceAsStream("/price-adjustments/multiple-discounts.xml")) {
      return new String(input.readAllBytes(),
                        StandardCharsets.UTF_8)
          .replace("<ram:ActualAmount>1.00</ram:ActualAmount></ram:AppliedTradeAllowanceCharge>",
                   "<ram:ActualAmount>1.00</ram:ActualAmount><ram:CategoryTradeTax><ram:TypeCode>VAT</ram:TypeCode><ram:GrandTotalAmount>1.07</ram:GrandTotalAmount></ram:CategoryTradeTax></ram:AppliedTradeAllowanceCharge>")
          .replace("<ram:ActualAmount>2.00</ram:ActualAmount></ram:AppliedTradeAllowanceCharge>",
                   "<ram:ActualAmount>2.00</ram:ActualAmount><ram:CategoryTradeTax><ram:TypeCode>VAT</ram:TypeCode><ram:GrandTotalAmount>2.14</ram:GrandTotalAmount></ram:CategoryTradeTax></ram:AppliedTradeAllowanceCharge>")
          .replace("</ram:AppliedTradeAllowanceCharge></ram:GrossPriceProductTradePrice>",
                   "</ram:AppliedTradeAllowanceCharge><ram:IncludedTradeTax><ram:TypeCode>VAT</ram:TypeCode><ram:GrandTotalAmount>21.54</ram:GrandTotalAmount></ram:IncludedTradeTax></ram:GrossPriceProductTradePrice>")
          .replace("</ram:NetPriceProductTradePrice>",
                   "<ram:IncludedTradeTax><ram:TypeCode>VAT</ram:TypeCode><ram:GrandTotalAmount>" + net + "</ram:GrandTotalAmount></ram:IncludedTradeTax></ram:NetPriceProductTradePrice>");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static List<ValidationMessage> calculation(String xml) {
    return PANIOLO.validate(xml.getBytes(StandardCharsets.UTF_8),
                            FacturXProfile.EXTENDED)
                  .messages(ValidationMessage.Stage.CALCULATION);
  }

  @Test
  void readsAndWritesThePricesIncludingVat() {
    String input = withPricesInclVat("18.33");
    var    line  = PANIOLO.read(input)
                          .lines()
                          .getFirst()
                          .extended();
    assertEquals(0,
                 new BigDecimal("21.54").compareTo(line.grossUnitPriceInclVat()));
    assertEquals(0,
                 new BigDecimal("18.33").compareTo(line.netUnitPriceInclVat()));
    assertEquals(List.of(new BigDecimal("1.07"),
                         new BigDecimal("2.14")),
                 line.priceAdjustments()
                     .stream()
                     .map(adjustment -> adjustment.amountInclVat())
                     .toList());

    String exported = PANIOLO.toXml(PANIOLO.read(input),
                                    InvoiceSyntax.CII);
    assertEquals(PANIOLO.read(input),
                 PANIOLO.read(exported));
    assertTrue(exported.contains("<ram:GrandTotalAmount>18.33</ram:GrandTotalAmount>"),
               exported);
    // The rules of 1.10.0 accept the export; the schema of 1.09.2 does not know the elements.
    var accepted = PANIOLO.validate(exported.getBytes(StandardCharsets.UTF_8),
                                    FacturXProfile.EXTENDED);
    assertTrue(accepted.isValid(),
               accepted.messages().toString());
    assertFalse(Paniolo.builder()
                       .facturXRules(FacturXRules.zugferd25())
                       .build()
                       .validate(exported.getBytes(StandardCharsets.UTF_8),
                                 FacturXProfile.EXTENDED)
                       .isValid());
  }

  @Test
  void warnsAboutPricesIncludingVatOfASellerInGermanyOnly() {
    String input = withPricesInclVat("18.33");
    var notice = calculation(input).stream()
                                   .filter(message -> CalculationCheck.PRICE_INCL_VAT_DE.equals(message.ruleId()))
                                   .toList();
    assertEquals(1,
                 notice.size());
    assertEquals(Severity.WARNING,
                 notice.getFirst()
                       .severity());
    var valid = PANIOLO.validate(input.getBytes(StandardCharsets.UTF_8),
                                 FacturXProfile.EXTENDED);
    assertTrue(valid.isValid(),
               valid.messages().toString());
    // Also without the calculation check.
    assertEquals(1,
                 Paniolo.create()
                        .validate(input.getBytes(StandardCharsets.UTF_8),
                                  FacturXProfile.EXTENDED)
                        .messages()
                        .stream()
                        .filter(message -> CalculationCheck.PRICE_INCL_VAT_DE.equals(message.ruleId()))
                        .count());

    assertEquals(List.of(),
                 calculation(input.replace("<ram:CountryID>DE</ram:CountryID>",
                                           "<ram:CountryID>FR</ram:CountryID>")).stream()
                                                                                .filter(message -> CalculationCheck.PRICE_INCL_VAT_DE.equals(message.ruleId()))
                                                                                .toList());
    assertEquals(List.of(),
                 calculation(multipleDiscountsWithout(input)).stream()
                                                             .filter(message -> CalculationCheck.PRICE_INCL_VAT_DE.equals(message.ruleId()))
                                                             .toList());
  }

  private static String multipleDiscountsWithout(String input) {
    return input.replaceAll("<ram:CategoryTradeTax><ram:TypeCode>VAT</ram:TypeCode><ram:GrandTotalAmount>[0-9.]+</ram:GrandTotalAmount></ram:CategoryTradeTax>",
                            "")
                .replaceAll("<ram:IncludedTradeTax><ram:TypeCode>VAT</ram:TypeCode><ram:GrandTotalAmount>[0-9.]+</ram:GrandTotalAmount></ram:IncludedTradeTax>",
                            "");
  }

  @Test
  void relatesTheNetPriceIncludingVatToTheGrossPriceAndTheAdjustments() {
    assertEquals(List.of(),
                 calculation(withPricesInclVat("18.33")).stream()
                                                        .filter(message -> CalculationCheck.PRICE_INCL_VAT.equals(message.ruleId()))
                                                        .toList());
    var findings = calculation(withPricesInclVat("18.99")).stream()
                                                          .filter(message -> CalculationCheck.PRICE_INCL_VAT.equals(message.ruleId()))
                                                          .toList();
    assertEquals(1,
                 findings.size());
    assertEquals(Severity.WARNING,
                 findings.getFirst()
                         .severity());
  }
}
