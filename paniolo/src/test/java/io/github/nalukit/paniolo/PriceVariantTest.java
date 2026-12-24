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
import io.github.nalukit.paniolo.model.extended.GrossPriceAdjustment;
import io.github.nalukit.paniolo.model.extended.PriceType;
import io.github.nalukit.paniolo.model.extended.PriceVariant;
import io.github.nalukit.paniolo.rules.facturx.FacturXRules;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Old and new price groups of an EXTENDED line (price type codes AAL and AAK, Factur-X 1.10.0): the
 * applied prices stay the prices of the line, the further groups are kept and written again.
 */
class PriceVariantTest {
  private static final Paniolo PANIOLO = Paniolo.builder()
                                                .calculationCheck(true)
                                                .build();

  /**
   * The line of the sample with gross price 20.13 and net price 17.13, plus an old gross price 22.00
   * with an allowance of 1.00, a new gross price 20.13, an old net price 19.00 per 1 and a new net
   * price 17.13 including VAT 18.33.
   */
  private static String withPriceVariants() {
    try (InputStream input = PriceVariantTest.class.getResourceAsStream("/price-adjustments/multiple-discounts.xml")) {
      return new String(input.readAllBytes(),
                        StandardCharsets.UTF_8)
          .replace("</ram:GrossPriceProductTradePrice>",
                   "</ram:GrossPriceProductTradePrice>" +
                   "<ram:GrossPriceProductTradePrice><ram:TypeCode>AAL</ram:TypeCode><ram:ChargeAmount>22.00</ram:ChargeAmount>" +
                   "<ram:AppliedTradeAllowanceCharge><ram:ChargeIndicator><udt:Indicator>false</udt:Indicator></ram:ChargeIndicator><ram:ActualAmount>1.00</ram:ActualAmount></ram:AppliedTradeAllowanceCharge>" +
                   "</ram:GrossPriceProductTradePrice>" +
                   "<ram:GrossPriceProductTradePrice><ram:TypeCode>AAK</ram:TypeCode><ram:ChargeAmount>20.13</ram:ChargeAmount></ram:GrossPriceProductTradePrice>")
          .replace("</ram:NetPriceProductTradePrice>",
                   "</ram:NetPriceProductTradePrice>" +
                   "<ram:NetPriceProductTradePrice><ram:TypeCode>AAL</ram:TypeCode><ram:ChargeAmount>19.00</ram:ChargeAmount></ram:NetPriceProductTradePrice>" +
                   "<ram:NetPriceProductTradePrice><ram:TypeCode>AAK</ram:TypeCode><ram:ChargeAmount>17.13</ram:ChargeAmount>" +
                   "<ram:IncludedTradeTax><ram:TypeCode>VAT</ram:TypeCode><ram:GrandTotalAmount>18.33</ram:GrandTotalAmount></ram:IncludedTradeTax></ram:NetPriceProductTradePrice>");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void keepsTheAppliedPricesAndTheOldAndNewPriceGroups() {
    String input = withPriceVariants();
    var    result = PANIOLO.validate(input.getBytes(StandardCharsets.UTF_8),
                                     FacturXProfile.EXTENDED);
    assertTrue(result.isValid(),
               result.messages()
                     .toString());

    var line = PANIOLO.read(input)
                      .lines()
                      .getFirst();
    assertEquals(0,
                 new BigDecimal("20.13").compareTo(line.grossPrice()));
    assertEquals(0,
                 new BigDecimal("17.13").compareTo(line.netUnitPrice()));
    assertEquals(4,
                 line.extended()
                     .priceVariants()
                     .size());
    var oldGross = line.extended()
                       .priceVariants()
                       .getFirst();
    assertTrue(oldGross.gross());
    assertEquals(PriceType.OLD,
                 oldGross.type());
    assertEquals(0,
                 new BigDecimal("22.00").compareTo(oldGross.amount()));
    assertEquals(List.of(GrossPriceAdjustment.allowance(new BigDecimal("1.00"))),
                 oldGross.adjustments());
    var newNet = line.extended()
                     .priceVariants()
                     .get(3);
    assertFalse(newNet.gross());
    assertEquals(PriceType.NEW,
                 newNet.type());
    assertEquals(0,
                 new BigDecimal("18.33").compareTo(newNet.amountInclVat()));

    String exported = PANIOLO.toXml(PANIOLO.read(input),
                                    InvoiceSyntax.CII);
    assertEquals(PANIOLO.read(input),
                 PANIOLO.read(exported));
    assertEquals(2,
                 exported.split("<ram:TypeCode>AAL</ram:TypeCode>",
                                -1).length - 1,
                 exported);
    var accepted = PANIOLO.validate(exported.getBytes(StandardCharsets.UTF_8),
                                    FacturXProfile.EXTENDED);
    assertTrue(accepted.isValid(),
               accepted.messages()
                       .toString());
    // The schema of 1.09.2 allows one price group only.
    assertFalse(Paniolo.builder()
                       .facturXRules(FacturXRules.zugferd25())
                       .build()
                       .validate(exported.getBytes(StandardCharsets.UTF_8),
                                 FacturXProfile.EXTENDED)
                       .isValid());
  }

  @Test
  void findsTheAppliedPriceBehindTheOldAndNewPriceGroups() {
    String input = withPriceVariants();
    String moved = appliedPriceLast(appliedPriceLast(input,
                                                     "ram:GrossPriceProductTradePrice"),
                                    "ram:NetPriceProductTradePrice");
    assertNotEquals(input,
                    moved);
    assertEquals(PANIOLO.read(input),
                 PANIOLO.read(moved));
  }

  /**
   * Moves the first group with the name, the applied price, behind the last one.
   */
  private static String appliedPriceLast(String xml,
                                         String name) {
    String end     = "</" + name + ">";
    int    start   = xml.indexOf("<" + name + ">");
    int    after   = xml.indexOf(end,
                                 start) + end.length();
    int    last    = xml.lastIndexOf(end) + end.length();
    return xml.substring(0,
                         start) + xml.substring(after,
                                                last) + xml.substring(start,
                                                                      after) + xml.substring(last);
  }

  @Test
  void rejectsAnInvalidAmountInAFurtherPriceGroup() {
    // Also with a code that is no price type and in a second group without code.
    for (String code : List.of("<ram:TypeCode>AAL</ram:TypeCode>",
                               "<ram:TypeCode>XXX</ram:TypeCode>",
                               "")) {
      String input = withPriceVariants().replace("<ram:TypeCode>AAL</ram:TypeCode><ram:ChargeAmount>19.00</ram:ChargeAmount>",
                                                 code + "<ram:ChargeAmount>1E3</ram:ChargeAmount>");
      var e = assertThrows(IllegalArgumentException.class,
                           () -> PANIOLO.read(input),
                           code);
      assertTrue(e.getMessage()
                  .contains("1E3"),
                 e.getMessage());
    }
  }

  @Test
  void checksThePriceVariant() {
    assertThrows(IllegalArgumentException.class,
                 () -> new PriceVariant(true,
                                        PriceType.OLD,
                                        new BigDecimal("-1")));
    assertThrows(IllegalArgumentException.class,
                 () -> new PriceVariant(false,
                                        PriceType.NEW,
                                        BigDecimal.ONE,
                                        null,
                                        null,
                                        List.of(GrossPriceAdjustment.allowance(BigDecimal.ONE))));
    assertEquals(PriceType.NEW,
                 PriceType.ofCode("AAK"));
  }
}
