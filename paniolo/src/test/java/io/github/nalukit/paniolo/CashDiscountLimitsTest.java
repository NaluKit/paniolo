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
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.model.common.CashDiscount;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static io.github.nalukit.paniolo.LimitSamples.PANIOLO;
import static io.github.nalukit.paniolo.LimitSamples.inTime;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cash discount lines with far too many digits stay text and are reported with their reason.
 */
class CashDiscountLimitsTest {
  private static final String USUAL  = "#SKONTO#TAGE=14#PROZENT=2.00#BASISBETRAG=1000.00#";
  private static final String DIGITS = "9".repeat(1_000_000);

  private static void assertUnreadable(String line,
                                       String reason) {
    var terms = inTime(() -> CashDiscount.parse(line + "\n" + USUAL));
    assertEquals(line,
                 terms.text());
    assertEquals(List.of(new CashDiscount.Unreadable(line,
                                                     reason)),
                 terms.unreadable());
    // Control: the usual line next to it is read.
    assertEquals(List.of(new CashDiscount(14,
                                          new BigDecimal("2.00"),
                                          new BigDecimal("1000.00"))),
                 terms.discounts());
  }

  @Test
  void aPercentageOrBaseAmountWithTooManyDigitsStaysText() {
    assertUnreadable("#SKONTO#TAGE=14#PROZENT=" + DIGITS + ".00#BASISBETRAG=" + DIGITS + ".00#",
                     "the percentage has more than 30 digits before the decimal point");
    assertUnreadable("#SKONTO#TAGE=14#PROZENT=2.00#BASISBETRAG=-" + DIGITS + ".00#",
                     "the base amount has more than 30 digits before the decimal point");
  }

  @Test
  void theReasonQuotesOnlyTheStartOfALongNumberOfDays() {
    assertUnreadable("#SKONTO#TAGE=" + DIGITS + "#PROZENT=2.00#",
                     "the number of days " + "9".repeat(30) + "... is too large");
  }

  @Test
  void thirtyDigitsAreRead() {
    var terms = CashDiscount.parse("#SKONTO#TAGE=14#PROZENT=2.00#BASISBETRAG=-" + "9".repeat(30) + ".00#");
    assertEquals(new BigDecimal("-" + "9".repeat(30) + ".00"),
                 terms.discounts()
                      .get(0)
                      .baseAmount());
    assertEquals(List.of(),
                 terms.unreadable());
  }

  @Test
  void anInvoiceWithSuchALineIsRead() {
    String line = "#SKONTO#TAGE=14#PROZENT=" + DIGITS + ".00#";
    String cii = LimitSamples.invoice(InvoiceSyntax.CII)
                             .replaceFirst("(<ram:SpecifiedTradePaymentTerms>)",
                                           "$1<ram:Description>" + line + "</ram:Description>");
    assertTrue(cii.contains(line));
    var read = inTime(() -> PANIOLO.read(cii,
                                         ReadMode.STRICT));
    assertEquals(line,
                 read.invoice()
                     .paymentTerms()
                     .strip());
  }
}
