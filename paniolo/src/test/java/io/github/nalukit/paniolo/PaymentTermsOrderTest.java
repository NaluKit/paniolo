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
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.CashDiscount;
import io.github.nalukit.paniolo.model.common.DirectDebit;
import io.github.nalukit.paniolo.model.common.PaymentInstruction;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.common.value.PaymentMeansCode;
import io.github.nalukit.paniolo.model.extended.PaymentTerm;
import io.github.nalukit.paniolo.model.extended.PaymentTermsAdjustment;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * E28: the due date of the invoice (BT-9) does not depend on the order of the payment terms of an
 * EXTENDED invoice. The base date of a cash discount is never the due date.
 */
class PaymentTermsOrderTest {
  private static final Paniolo                PANIOLO       = Paniolo.create();
  private static final LocalDate              DUE           = LocalDate.of(2025,
                                                                           2,
                                                                           24);
  private static final LocalDate              LATER         = LocalDate.of(2025,
                                                                           3,
                                                                           3);
  private static final String                 NET_TEXT      = "Payable until 24.02.2025 without deduction";
  private static final String                 LATER_TEXT    = "Payable until 03.03.2025 without deduction";
  private static final String                 TEXT_TEXT     = "Please state the invoice number with your payment";
  private static final String                 DISCOUNT_TEXT = "3% cash discount if paid within 10 days";
  private static final String                 NET           = term(description(NET_TEXT) + dueDate("20250224"));
  private static final String                 LATER_NET     = term(description(LATER_TEXT) + dueDate("20250303"));
  private static final String                 TEXT          = term(description(TEXT_TEXT));
  private static final String                 DISCOUNT      = term(description(DISCOUNT_TEXT) + """
                                                                                                <ram:ApplicableTradePaymentDiscountTerms>\
                                                                                                <ram:BasisDateTime><udt:DateTimeString format="102">20250109</udt:DateTimeString></ram:BasisDateTime>\
                                                                                                <ram:BasisPeriodMeasure unitCode="DAY">10</ram:BasisPeriodMeasure>\
                                                                                                <ram:BasisAmount>1190.00</ram:BasisAmount>\
                                                                                                <ram:CalculationPercent>3.00</ram:CalculationPercent>\
                                                                                                <ram:ActualDiscountAmount>35.70</ram:ActualDiscountAmount>\
                                                                                                </ram:ApplicableTradePaymentDiscountTerms>""");
  private static final PaymentTerm            TEXT_TERM     = plain(TEXT_TEXT,
                                                                    null);
  private static final PaymentTerm            DISCOUNT_TERM = new PaymentTerm(DISCOUNT_TEXT,
                                                                              null,
                                                                              null,
                                                                              null,
                                                                              new PaymentTermsAdjustment(LocalDate.of(2025,
                                                                                                                      1,
                                                                                                                      9),
                                                                                                         10,
                                                                                                         new BigDecimal("1190.00"),
                                                                                                         new BigDecimal("3.00"),
                                                                                                         new BigDecimal("35.70")));

  private static String term(String content) {
    return "<ram:SpecifiedTradePaymentTerms>" + content + "</ram:SpecifiedTradePaymentTerms>";
  }

  private static String description(String text) {
    return "<ram:Description>" + text + "</ram:Description>";
  }

  private static String dueDate(String date) {
    return "<ram:DueDateDateTime><udt:DateTimeString format=\"102\">" + date + "</udt:DateTimeString></ram:DueDateDateTime>";
  }

  private static PaymentTerm plain(String description,
                                   LocalDate dueDate) {
    return new PaymentTerm(description,
                           dueDate,
                           null,
                           null,
                           null);
  }

  /**
   * Reads an EXTENDED invoice with the payment terms and checks that the document and the CII
   * written from the model are valid and that the model survives the round trip.
   */
  private static Invoice read(String... terms) {
    String base = PANIOLO.toXml(TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                                     "DUE-1410")
                                            .processControl(ProcessControl.facturXExtended())
                                            .issueDate(LocalDate.of(2025,
                                                                    1,
                                                                    9))
                                            .dueDate(DUE)
                                            .build(),
                                InvoiceSyntax.CII);
    String xml = base.replaceAll("(?s)<ram:SpecifiedTradePaymentTerms>.*?</ram:SpecifiedTradePaymentTerms>",
                                 Matcher.quoteReplacement(String.join("",
                                                                      terms)));
    assertNotEquals(base,
                    xml);
    var result = PANIOLO.validate(xml);
    assertTrue(result.isValid(),
               result::toString);
    var    invoice = PANIOLO.read(xml);
    String written = PANIOLO.toXml(invoice,
                                   InvoiceSyntax.CII);
    var    again   = PANIOLO.validate(written);
    assertTrue(again.isValid(),
               again::toString);
    assertEquals(invoice,
                 PANIOLO.read(written));
    return invoice;
  }

  private static void assertTerms(Invoice invoice,
                                  String paymentTerms,
                                  LocalDate dueDate,
                                  PaymentTerm... additional) {
    assertEquals(dueDate,
                 invoice.dueDate());
    assertEquals(paymentTerms,
                 invoice.paymentTerms());
    assertEquals(List.of(additional),
                 invoice.extended() == null ?
                 List.of() :
                 invoice.extended()
                        .paymentTerms());
  }

  @Test
  void readsTheOnlyDueDateInEveryOrder() {
    assertTerms(read(NET),
                NET_TEXT,
                DUE);
    assertTerms(read(NET,
                     TEXT),
                NET_TEXT,
                DUE,
                TEXT_TERM);
    assertTerms(read(TEXT,
                     NET),
                NET_TEXT,
                DUE,
                TEXT_TERM);
    assertTerms(read(NET,
                     DISCOUNT),
                NET_TEXT,
                DUE,
                DISCOUNT_TERM);
    assertTerms(read(DISCOUNT,
                     NET),
                NET_TEXT,
                DUE,
                DISCOUNT_TERM);
    assertTerms(read(TEXT,
                     DISCOUNT,
                     NET),
                NET_TEXT,
                DUE,
                TEXT_TERM,
                DISCOUNT_TERM);
  }

  @Test
  void inventsNoDueDate() {
    assertTerms(read(TEXT),
                TEXT_TEXT,
                null);
    assertTerms(read(DISCOUNT),
                null,
                null,
                DISCOUNT_TERM);
    assertTerms(read(TEXT,
                     DISCOUNT),
                TEXT_TEXT,
                null,
                DISCOUNT_TERM);
    // The due date of a partial payment is not the one of the invoice.
    var partial = read(TEXT,
                       term(description("First instalment") + dueDate("20250224") + "<ram:PartialPaymentAmount>100.00</ram:PartialPaymentAmount>"));
    assertNull(partial.dueDate());
    assertEquals(DUE,
                 partial.extended()
                        .paymentTerms()
                        .getFirst()
                        .dueDate());
  }

  /**
   * With different due dates the first plain term stays the one of the invoice, also without a due
   * date: none of the others is chosen, and all of them are kept.
   */
  @Test
  void choosesNoneOfSeveralDueDates() {
    assertTerms(read(NET,
                     LATER_NET),
                NET_TEXT,
                DUE,
                plain(LATER_TEXT,
                      LATER));
    assertTerms(read(TEXT,
                     NET,
                     LATER_NET),
                TEXT_TEXT,
                null,
                plain(NET_TEXT,
                      DUE),
                plain(LATER_TEXT,
                      LATER));
    // The same date stated twice is one due date.
    assertTerms(read(TEXT,
                     NET,
                     NET),
                NET_TEXT,
                DUE,
                TEXT_TERM,
                plain(NET_TEXT,
                      DUE));
  }

  /**
   * The cash discount lines of a term without due date stay cash discounts of the invoice.
   */
  @Test
  void keepsTheCashDiscountLinesOfAPrecedingText() {
    var discounts = List.of(CashDiscount.of(10,
                                            new BigDecimal("3")));
    var only = read(term(description("#SKONTO#TAGE=10#PROZENT=3.00#\n")),
                    NET);
    assertTerms(only,
                NET_TEXT,
                DUE);
    assertEquals(discounts,
                 only.cashDiscounts());
    var withText = read(term(description(TEXT_TEXT + "\n#SKONTO#TAGE=10#PROZENT=3.00#\n")),
                        NET);
    assertTerms(withText,
                NET_TEXT,
                DUE,
                TEXT_TERM);
    assertEquals(discounts,
                 withText.cashDiscounts());
  }

  /**
   * The mandate reference (BT-89) of the preceding text is not dropped.
   */
  @Test
  void keepsTheMandateReferenceOfAPrecedingText() {
    String debit = PANIOLO.toXml(TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                                      "DUE-1410")
                                             .processControl(ProcessControl.facturXExtended())
                                             .dueDate(DUE)
                                             .paymentInstruction(PaymentInstruction.create()
                                                                                   .meansCode(PaymentMeansCode.CODE_59)
                                                                                   .directDebit(new DirectDebit("MANDATE-1",
                                                                                                                "DE98ZZZ09999999999",
                                                                                                                "DE02120300000000202051"))
                                                                                   .build())
                                             .build(),
                                 InvoiceSyntax.CII);
    String mandate = "<ram:DirectDebitMandateID>MANDATE-1</ram:DirectDebitMandateID>";
    for (var terms : List.of(term(description(TEXT_TEXT) + mandate) + NET,
                             TEXT + term(description(NET_TEXT) + dueDate("20250224") + mandate))) {
      var invoice = PANIOLO.read(debit.replaceAll("(?s)<ram:SpecifiedTradePaymentTerms>.*?</ram:SpecifiedTradePaymentTerms>",
                                                  Matcher.quoteReplacement(terms)));
      assertTerms(invoice,
                  NET_TEXT,
                  DUE,
                  TEXT_TERM);
      assertEquals("MANDATE-1",
                   invoice.paymentInstruction()
                          .directDebit()
                          .mandateReference());
    }
  }
}
