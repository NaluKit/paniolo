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
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.extended.ExtendedInformation;
import io.github.nalukit.paniolo.model.extended.PaymentTerm;
import io.github.nalukit.paniolo.model.extended.PaymentTermsAdjustment;
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.xml.ReadResult;
import io.github.nalukit.paniolo.xml.ReadWarning;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A calculated cash discount amount is written as ActualDiscountAmount and survives the XML round
 * trip; the calculation changes neither the due date nor the amount due.
 */
class PaymentTermsDiscountTest {
  private static final Paniolo PANIOLO = Paniolo.create();

  @Test
  void writesAndReadsTheCalculatedDiscountAmount() {
    var discount = new PaymentTermsAdjustment(null,
                                              14,
                                              new BigDecimal("1190.00"),
                                              new BigDecimal("3"),
                                              null).withComputedAmount();
    var plain = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                     "K-1")
                            .processControl(ProcessControl.facturXExtended());
    var without = plain.build();
    var invoice = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                       "K-1")
                              .processControl(ProcessControl.facturXExtended())
                              .extended(ExtendedInformation.create()
                                                           .addPaymentTerm(new PaymentTerm("Skonto",
                                                                                           null,
                                                                                           null,
                                                                                           null,
                                                                                           discount))
                                                           .build())
                              .build();
    String xml = PANIOLO.toXml(invoice,
                               InvoiceSyntax.CII);
    assertTrue(xml.contains("<ram:ActualDiscountAmount>35.70</ram:ActualDiscountAmount>"),
               xml);
    assertEquals(invoice,
                 PANIOLO.read(xml));
    assertEquals(without.dueDate(),
                 invoice.dueDate());
    assertEquals(without.totals(),
                 invoice.totals());
  }

  /**
   * An EXTENDED invoice with a cash discount and a late payment penalty, whose periods of 14 days are
   * replaced by the measure.
   */
  private static String withPeriod(String measure) {
    String xml = PANIOLO.toXml(TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                                    "K-1")
                                           .processControl(ProcessControl.facturXExtended())
                                           .extended(ExtendedInformation.create()
                                                                        .addPaymentTerm(new PaymentTerm("Skonto",
                                                                                                        null,
                                                                                                        null,
                                                                                                        PaymentTermsAdjustment.of(14,
                                                                                                                                  new BigDecimal("5")),
                                                                                                        PaymentTermsAdjustment.of(14,
                                                                                                                                  new BigDecimal("3"))))
                                                                        .build())
                                           .build(),
                               InvoiceSyntax.CII);
    String days = "<ram:BasisPeriodMeasure unitCode=\"DAY\">14</ram:BasisPeriodMeasure>";
    assertEquals(3,
                 xml.split(days,
                           -1).length,
                 xml);
    return xml.replace(days,
                       measure);
  }

  private static PaymentTerm term(ReadResult result) {
    return result.invoice()
                 .extended()
                 .paymentTerms()
                 .getFirst();
  }

  /**
   * The unit was ignored: two weeks were read as two days. Without unit, the period is one in days.
   */
  @ParameterizedTest
  @EnumSource(ReadMode.class)
  void readsAPeriodInDaysOrWeeks(ReadMode mode) {
    for (String measure : List.of("<ram:BasisPeriodMeasure unitCode=\"DAY\">14</ram:BasisPeriodMeasure>",
                                  "<ram:BasisPeriodMeasure>14</ram:BasisPeriodMeasure>",
                                  "<ram:BasisPeriodMeasure unitCode=\"WEE\">2</ram:BasisPeriodMeasure>")) {
      var result = PANIOLO.read(withPeriod(measure),
                                mode);
      assertEquals(14,
                   term(result).discount()
                               .periodDays());
      assertEquals(14,
                   term(result).penalty()
                               .periodDays());
      assertEquals(List.of(),
                   result.warnings());
    }
  }

  /**
   * A month was read as one day. It has no fixed number of days: strict reading rejects the document,
   * although it is valid; lenient reading keeps discount and penalty without period and reports both.
   */
  @Test
  void doesNotReadAMonthAsADay() {
    String xml = withPeriod("<ram:BasisPeriodMeasure unitCode=\"MON\">1</ram:BasisPeriodMeasure>");
    assertTrue(PANIOLO.validate(xml)
                      .isValid());
    var refused = assertThrows(IllegalArgumentException.class,
                               () -> PANIOLO.read(xml));
    assertTrue(refused.getMessage()
                      .contains("1 MON"),
               refused::getMessage);
    for (var mode : List.of(ReadMode.LENIENT,
                            ReadMode.LENIENT_KEEP_LINES)) {
      var result = PANIOLO.read(xml,
                                mode);
      assertEquals(List.of(ReadWarning.CASH_DISCOUNT,
                           ReadWarning.CASH_DISCOUNT),
                   result.warnings()
                         .stream()
                         .map(ReadWarning::code)
                         .toList());
      assertNull(term(result).discount()
                             .periodDays());
      assertNull(term(result).penalty()
                             .periodDays());
      assertEquals(0,
                   new BigDecimal("3").compareTo(term(result).discount()
                                                             .percent()));
      assertEquals(0,
                   new BigDecimal("5").compareTo(term(result).penalty()
                                                             .percent()));
    }
  }
}
