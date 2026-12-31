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
package io.github.nalukit.paniolo.facturx;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.model.common.CashDiscount;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.extended.PaymentTerm;
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.xml.ReadResult;
import io.github.nalukit.paniolo.xml.ReadWarning;
import io.github.nalukit.paniolo.xml.cii.ZugferdV1InvoiceReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The period of a cash discount or penalty of a ZUGFeRD 1.0 document in another unit than days, and
 * the amount of a cash discount. The unit was ignored, so a month was read as one day, and the amount
 * was dropped without a warning outside EXTENDED.
 */
class Zugferd1CashDiscountTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  PERIOD  = "<ram:BasisPeriodMeasure unitCode=\"DAY\">14</ram:BasisPeriodMeasure>";
  private static final String  PERCENT = "<ram:CalculationPercent>2.00</ram:CalculationPercent>";
  private static final String  TEXT    = "Zahlbar innerhalb von 30 Tagen netto.\n2 % Skonto innerhalb von 14 Tagen.";

  private static String replace(String target,
                                String replacement) {
    String sample = new String(Zugferd1Test.sample("comfort.xml"),
                               StandardCharsets.UTF_8);
    String xml = sample.replace(target,
                                replacement);
    assertNotEquals(sample,
                    xml);
    return xml;
  }

  private static String period(String measure) {
    return replace(PERIOD,
                   measure);
  }

  private static ReadResult read(String xml,
                                 boolean extended,
                                 ReadMode mode) {
    return ZugferdV1InvoiceReader.withSpecificationId(extended ?
                                                      ProcessControl.FACTURX_EXTENDED :
                                                      ProcessControl.EN16931)
                                 .fromXml(xml,
                                          mode);
  }

  private static List<ReadWarning> warnings(ReadResult result) {
    return result.warnings()
                 .stream()
                 .filter(warning -> warning.code()
                                           .equals(ReadWarning.CASH_DISCOUNT))
                 .toList();
  }

  private static PaymentTerm term(ReadResult result) {
    return result.invoice()
                 .extended()
                 .paymentTerms()
                 .getFirst();
  }

  /**
   * A week has seven days; without unit, the period is one in days as before.
   */
  @ParameterizedTest
  @EnumSource(ReadMode.class)
  void readsDaysAndWeeks(ReadMode mode) {
    for (String measure : List.of(PERIOD,
                                  "<ram:BasisPeriodMeasure>14</ram:BasisPeriodMeasure>",
                                  "<ram:BasisPeriodMeasure unitCode=\"WEE\">2</ram:BasisPeriodMeasure>")) {
      String xml = measure.equals(PERIOD) ?
                   new String(Zugferd1Test.sample("comfort.xml"),
                              StandardCharsets.UTF_8) :
                   period(measure);
      var result = read(xml,
                        false,
                        mode);
      assertEquals(List.of(CashDiscount.of(14,
                                           new BigDecimal("2"))),
                   result.invoice()
                         .cashDiscounts());
      assertEquals(List.of(),
                   warnings(result));
      var extended = read(xml,
                          true,
                          mode);
      assertEquals(14,
                   term(extended).discount()
                                 .periodDays());
      assertEquals(List.of(),
                   warnings(extended));
    }
  }

  /**
   * A month has no fixed number of days: strict reading rejects the document, lenient reading does
   * not keep the period and reports it.
   */
  @Test
  void doesNotReadAMonthAsADay() {
    String xml = period("<ram:BasisPeriodMeasure unitCode=\"MON\">1</ram:BasisPeriodMeasure>");
    for (boolean extended : new boolean[] { false,
                                            true }) {
      var refused = assertThrows(IllegalArgumentException.class,
                                 () -> read(xml,
                                            extended,
                                            ReadMode.STRICT));
      assertTrue(refused.getMessage()
                        .contains("1 MON"),
                 refused::getMessage);
      assertThrows(IllegalArgumentException.class,
                   () -> PANIOLO.migrateZugferd1(xml.getBytes(StandardCharsets.UTF_8),
                                                 extended ?
                                                 FacturXProfile.EXTENDED :
                                                 FacturXProfile.EN16931));
    }
    var en16931 = read(xml,
                       false,
                       ReadMode.LENIENT);
    assertEquals(List.of(),
                 en16931.invoice()
                        .cashDiscounts());
    assertEquals(TEXT,
                 en16931.invoice()
                        .paymentTerms());
    assertEquals(1,
                 warnings(en16931).size());
    assertTrue(warnings(en16931).getFirst()
                                .message()
                                .contains("1 MON") && warnings(en16931).getFirst()
                                                                       .message()
                                                                       .contains("2.00"),
               () -> warnings(en16931).toString());

    var extended = read(xml,
                        true,
                        ReadMode.LENIENT);
    assertNull(term(extended).discount()
                             .periodDays());
    assertEquals(0,
                 new BigDecimal("2").compareTo(term(extended).discount()
                                                             .percent()));
    assertEquals(1,
                 warnings(extended).size());
  }

  /**
   * The period of a late payment penalty is read the same way.
   */
  @Test
  void doesNotReadAMonthOfAPenaltyAsADay() {
    String xml = period("<ram:BasisPeriodMeasure unitCode=\"MON\">1</ram:BasisPeriodMeasure>").replace("ApplicableTradePaymentDiscountTerms",
                                                                                                       "ApplicableTradePaymentPenaltyTerms");
    assertThrows(IllegalArgumentException.class,
                 () -> read(xml,
                            true,
                            ReadMode.STRICT));
    var result = read(xml,
                      true,
                      ReadMode.LENIENT);
    assertNull(term(result).penalty()
                           .periodDays());
    assertEquals(1,
                 warnings(result).size());
  }

  /**
   * The model keeps percentage and base amount outside EXTENDED: an amount that follows from them is
   * no loss, any other one is reported.
   */
  @ParameterizedTest
  @EnumSource(ReadMode.class)
  void reportsAnAmountThatIsNotThePercentageOfTheBaseAmount(ReadMode mode) {
    String base   = "<ram:BasisAmount currencyID=\"EUR\">404.60</ram:BasisAmount>";
    String amount = "<ram:ActualDiscountAmount currencyID=\"EUR\">%s</ram:ActualDiscountAmount>";
    var same = read(replace(PERCENT,
                            base + PERCENT + amount.formatted("8.09")),
                    false,
                    mode);
    assertEquals(List.of(),
                 warnings(same));
    assertEquals(List.of(new CashDiscount(14,
                                          new BigDecimal("2"),
                                          new BigDecimal("404.60"))),
                 same.invoice()
                     .cashDiscounts());
    for (String xml : List.of(replace(PERCENT,
                                      base + PERCENT + amount.formatted("8.00")),
                              replace(PERCENT,
                                      PERCENT + amount.formatted("8.00")))) {
      var other = read(xml,
                       false,
                       mode);
      assertEquals(1,
                   other.invoice()
                        .cashDiscounts()
                        .size());
      assertEquals(1,
                   warnings(other).size());
      assertTrue(warnings(other).getFirst()
                                .message()
                                .contains("8.00"),
                 () -> warnings(other).toString());
      var extended = read(xml,
                          true,
                          mode);
      assertEquals(List.of(),
                   warnings(extended));
      assertEquals(new BigDecimal("8.00"),
                   term(extended).discount()
                                 .amount());
    }
  }
}
