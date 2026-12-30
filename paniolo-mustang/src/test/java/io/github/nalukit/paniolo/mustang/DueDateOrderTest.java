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
package io.github.nalukit.paniolo.mustang;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.common.CashDiscount;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.extended.PaymentTerm;
import org.junit.jupiter.api.Test;
import org.mustangproject.Invoice;
import org.mustangproject.PaymentTerms;
import org.mustangproject.ZUGFeRD.IExportableTransaction;
import org.mustangproject.ZUGFeRD.ZUGFeRDInvoiceImporter;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.date;
import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * E28: Mustang's import of several payment terms (Mustang issue 1410) states as due date of the
 * invoice the one of the last term, no date, or the base date of a cash discount. The adapter takes
 * the only due date of the payment terms in every order and refuses real contradictions only.
 */
class DueDateOrderTest {
  private static final Paniolo   PANIOLO       = Paniolo.create();
  // Mustang's import reads dates in the zone of the JVM.
  private static final ZoneId    ZONE          = ZoneId.systemDefault();
  private static final LocalDate DUE           = LocalDate.of(2026,
                                                              12,
                                                              10);
  private static final String    ISSUE         = "20261027";
  private static final String    NET_TEXT      = "Payable until 10.12.2026 without deduction";
  private static final String    LATER_TEXT    = "Payable until 20.12.2026 without deduction";
  private static final String    TEXT_TEXT     = "Please state the invoice number with your payment";
  private static final String    DISCOUNT_TEXT = "3% cash discount if paid within 10 days";
  private static final String    NET           = term(NET_TEXT,
                                                      dueDate("20261210"));
  private static final String    LATER_NET     = term(LATER_TEXT,
                                                      dueDate("20261220"));
  private static final String    TEXT          = term(TEXT_TEXT,
                                                      "");
  private static final String    DUE_DATE      = "IExportableTransaction.getDueDate";
  private static final String    DISCOUNTS     = "IExportableTransaction.getCashDiscounts";

  private static final List<CashDiscount> TEN_DAYS = List.of(new CashDiscount(10,
                                                                              new BigDecimal("3.00"),
                                                                              null));

  private static String term(String description,
                             String content) {
    return "<ram:SpecifiedTradePaymentTerms><ram:Description>" + description + "</ram:Description>" + content + "</ram:SpecifiedTradePaymentTerms>";
  }

  private static String dueDate(String date) {
    return "<ram:DueDateDateTime><udt:DateTimeString format=\"102\">" + date + "</udt:DateTimeString></ram:DueDateDateTime>";
  }

  private static String discount(String basisDate,
                                 String amount) {
    return term(DISCOUNT_TEXT,
                discountTerms(basisDate,
                              amount));
  }

  private static String discountUntil(String date) {
    return term(DISCOUNT_TEXT,
                dueDate(date) + "<ram:ApplicableTradePaymentDiscountTerms><ram:CalculationPercent>3.00</ram:CalculationPercent></ram:ApplicableTradePaymentDiscountTerms>");
  }

  private static String discountTerms(String basisDate,
                                      String amount) {
    return "<ram:ApplicableTradePaymentDiscountTerms>" + (basisDate == null ?
                                                          "" :
                                                          "<ram:BasisDateTime><udt:DateTimeString format=\"102\">" + basisDate + "</udt:DateTimeString></ram:BasisDateTime>") + "<ram:BasisPeriodMeasure unitCode=\"DAY\">10</ram:BasisPeriodMeasure><ram:BasisAmount>1190.00</ram:BasisAmount><ram:CalculationPercent>3.00</ram:CalculationPercent><ram:ActualDiscountAmount>" + amount + "</ram:ActualDiscountAmount></ram:ApplicableTradePaymentDiscountTerms>";
  }

  private static MustangInvoiceAdapter adapter() {
    return MustangInvoiceAdapter.builder()
                                .processControl(ProcessControl.facturXExtended())
                                .zone(ZONE)
                                .build();
  }

  /**
   * An EXTENDED invoice of 27 October 2026 with the payment terms, as Mustang imports it.
   */
  private static Invoice imported(String... terms) {
    Invoice source = mustangInvoice();
    source.setPaymentTermDescription("replaced");
    var base = MustangInvoiceAdapter.builder()
                                    .processControl(ProcessControl.facturXExtended())
                                    .zone(ZoneId.of("Europe/Berlin"))
                                    .build()
                                    .toInvoice(source);
    String cii = PANIOLO.toXml(base,
                               InvoiceSyntax.CII);
    String xml = cii.replaceAll("(?s)<ram:SpecifiedTradePaymentTerms>.*?</ram:SpecifiedTradePaymentTerms>",
                                Matcher.quoteReplacement(String.join("",
                                                                     terms)));
    assertNotEquals(cii,
                    xml);
    try {
      var importer = new ZUGFeRDInvoiceImporter();
      importer.fromXML(xml);
      return importer.extractInvoice();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static PaymentTerm plain(String description,
                                   LocalDate dueDate) {
    return new PaymentTerm(description,
                           dueDate,
                           null,
                           null,
                           null);
  }

  private static List<String> getters(MustangMapping mapping) {
    return mapping.losses()
                  .stream()
                  .map(MappingLoss::getter)
                  .filter(getter -> getter.contains("Payment") || getter.contains("DueDate") || getter.contains("CashDiscount"))
                  .toList();
  }

  private static io.github.nalukit.paniolo.model.Invoice accepted(IExportableTransaction transaction) {
    var mapping = adapter().map(transaction);
    assertEquals(List.of(),
                 mapping.losses());
    assertEquals(mapping.invoice(),
                 adapter().toInvoice(transaction));
    String xml = PANIOLO.toXml(mapping.invoice(),
                               InvoiceSyntax.CII);
    var result = PANIOLO.validate(xml);
    assertTrue(result.isValid(),
               result::toString);
    var read = PANIOLO.read(xml);
    assertEquals(mapping.invoice()
                        .dueDate(),
                 read.dueDate());
    assertEquals(mapping.invoice()
                        .extended(),
                 read.extended());
    assertEquals(mapping.invoice()
                        .cashDiscounts(),
                 read.cashDiscounts());
    return mapping.invoice();
  }

  private static void assertTerms(io.github.nalukit.paniolo.model.Invoice invoice,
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
  void takesTheOnlyDueDateInEveryOrder() {
    String discount = discount(ISSUE,
                               "35.70");
    var    text     = plain(TEXT_TEXT,
                            null);
    var    listed   = plain(DISCOUNT_TEXT,
                            null);
    assertTerms(accepted(imported(NET)),
                NET_TEXT,
                DUE);
    assertTerms(accepted(imported(NET,
                                  TEXT)),
                NET_TEXT,
                DUE,
                text);
    assertTerms(accepted(imported(TEXT,
                                  NET)),
                NET_TEXT,
                DUE,
                text);
    assertTerms(accepted(imported(TEXT)),
                TEXT_TEXT,
                null);
    var discounts = List.of(new CashDiscount(10,
                                             new BigDecimal("3.00"),
                                             new BigDecimal("1190.00")));
    for (var terms : List.of(List.of(NET,
                                     discount),
                             List.of(discount,
                                     NET))) {
      var invoice = accepted(imported(terms.toArray(String[]::new)));
      assertTerms(invoice,
                  NET_TEXT,
                  DUE,
                  listed);
      assertEquals(discounts,
                   invoice.cashDiscounts());
    }
    var only = accepted(imported(discount));
    assertTerms(only,
                DISCOUNT_TEXT,
                null);
    assertEquals(discounts,
                 only.cashDiscounts());
  }

  /**
   * Which of several due dates is the one of the invoice is not guessed: both are kept, and the due
   * date that Mustang states for the invoice is still reported.
   */
  @Test
  void refusesDifferentDueDates() {
    var two     = imported(NET,
                           LATER_NET);
    var mapping = adapter().map(two);
    assertTerms(mapping.invoice(),
                NET_TEXT,
                DUE,
                plain(LATER_TEXT,
                      LocalDate.of(2026,
                                   12,
                                   20)));
    assertEquals(List.of(DUE_DATE),
                 getters(mapping));
    assertThrows(IllegalArgumentException.class,
                 () -> adapter().toInvoice(two));

    var three = adapter().map(imported(TEXT,
                                       NET,
                                       LATER_NET));
    assertNull(three.invoice()
                    .dueDate());
    assertEquals(2,
                 three.invoice()
                      .extended()
                      .paymentTerms()
                      .size());
    assertEquals(List.of(DUE_DATE),
                 getters(three));
  }

  /**
   * The cash discount of the model counts from the issue date and has no amount: another base date and
   * another amount are reported, now that Mustang's due date no longer refuses the invoice.
   */
  @Test
  void reportsABaseDateAndAnAmountOfTheDiscountThatTheModelCannotHold() {
    for (var terms : List.of(List.of(NET,
                                     discount("20261101",
                                              "35.70")),
                             List.of(discount("20261101",
                                              "35.70"),
                                     NET))) {
      var mapping = adapter().map(imported(terms.toArray(String[]::new)));
      assertEquals(DUE,
                   mapping.invoice()
                          .dueDate());
      assertEquals(List.of(DISCOUNTS),
                   getters(mapping));
      assertEquals(LocalDate.of(2026,
                                11,
                                1),
                   mapping.losses()
                          .getFirst()
                          .value());
    }
    var amount = adapter().map(imported(NET,
                                        discount(ISSUE,
                                                 "35.00")));
    assertEquals(List.of(DISCOUNTS),
                 getters(amount));
    assertEquals(new BigDecimal("35.00"),
                 amount.losses()
                       .getFirst()
                       .value());
  }

  /**
   * The date until which a cash discount applies is no due date of the invoice, although Mustang's
   * import states it as due date of the term. The period of the cash discount holds it; as date of an
   * additional term without cash discount, a reader would take it as due date.
   */
  @Test
  void takesNoDateOfACashDiscountAsDueDate() {
    var invoice = accepted(imported(TEXT,
                                    term(DISCOUNT_TEXT,
                                         dueDate("20261106") + discountTerms(null,
                                                                             "35.70"))));
    assertTerms(invoice,
                TEXT_TEXT,
                null,
                plain(DISCOUNT_TEXT,
                      null));
    assertEquals(List.of(new CashDiscount(10,
                                          new BigDecimal("3.00"),
                                          new BigDecimal("1190.00"))),
                 invoice.cashDiscounts());
  }

  /**
   * A cash discount term that states only the percentage and the date until which it applies, as in
   * the tests of Mustang's pull request 1412: the only due date is taken in every order, and none if
   * there is only the cash discount.
   */
  @Test
  void takesNoEndOfACashDiscountOfTheFirstTermAsDueDate() {
    String discount = discountUntil("20261106");
    var    end      = LocalDate.of(2026,
                                   11,
                                   6);
    for (var terms : List.of(List.of(NET,
                                     discount),
                             List.of(discount,
                                     NET))) {
      var invoice = accepted(imported(terms.toArray(String[]::new)));
      assertTerms(invoice,
                  NET_TEXT,
                  DUE,
                  plain(DISCOUNT_TEXT,
                        end));
      assertEquals(TEN_DAYS,
                   invoice.cashDiscounts());
    }
    var only = accepted(imported(discount));
    assertTerms(only,
                DISCOUNT_TEXT,
                null);
    assertEquals(TEN_DAYS,
                 only.cashDiscounts());
    var text = accepted(imported(discount,
                                 TEXT));
    assertTerms(text,
                DISCOUNT_TEXT,
                null,
                plain(TEXT_TEXT,
                      null));
    assertEquals(TEN_DAYS,
                 text.cashDiscounts());
  }

  /**
   * The first term keeps the end of its cash discount as additional term, also without description.
   */
  @Test
  void keepsTheEndOfACashDiscountWithoutDescription() {
    var invoice = accepted(imported(discountUntil("20261106").replaceAll("<ram:Description>.*?</ram:Description>",
                                                                         ""),
                                    NET));
    assertTerms(invoice,
                NET_TEXT,
                DUE,
                plain(null,
                      LocalDate.of(2026,
                                   11,
                                   6)));
    assertEquals(TEN_DAYS,
                 invoice.cashDiscounts());
  }

  /**
   * A net term with the same date as the end of the cash discount is a due date of its own.
   */
  @Test
  void keepsADueDateThatIsAlsoTheEndOfACashDiscount() {
    String discount = discountUntil("20261210");
    for (var terms : List.of(List.of(NET,
                                     discount),
                             List.of(discount,
                                     NET),
                             List.of(TEXT,
                                     NET,
                                     discount),
                             List.of(TEXT,
                                     discount,
                                     NET))) {
      var invoice = accepted(imported(terms.toArray(String[]::new)));
      assertEquals(DUE,
                   invoice.dueDate());
      assertEquals(terms.size() - 1,
                   invoice.extended()
                          .paymentTerms()
                          .size());
    }
  }

  /**
   * Several due dates next to the cash discount of the first term: none is chosen, and the one that
   * Mustang states for the invoice is reported.
   */
  @Test
  void refusesDifferentDueDatesAfterACashDiscount() {
    var invoice = imported(discountUntil("20261106"),
                           NET,
                           LATER_NET);
    var mapping = adapter().map(invoice);
    assertNull(mapping.invoice()
                      .dueDate());
    assertEquals(List.of(DUE_DATE),
                 getters(mapping));
    assertThrows(IllegalArgumentException.class,
                 () -> adapter().toInvoice(invoice));
  }

  /**
   * The end of a cash discount that its period from the issue date does not reach is reported, if no
   * payment term can hold it.
   */
  @Test
  void reportsAnEndOfTheDiscountThatDiffersFromItsPeriod() {
    String discount = term(DISCOUNT_TEXT,
                           dueDate("20261110") + discountTerms(null,
                                                               "35.70"));
    for (var terms : List.of(List.of(discount),
                             List.of(TEXT,
                                     discount))) {
      var mapping = adapter().map(imported(terms.toArray(String[]::new)));
      assertNull(mapping.invoice()
                        .dueDate());
      assertEquals(List.of(DISCOUNTS),
                   getters(mapping));
      assertEquals(LocalDate.of(2026,
                                11,
                                10),
                   mapping.losses()
                          .getFirst()
                          .value());
    }
    assertTerms(accepted(imported(discount,
                                  NET)),
                NET_TEXT,
                DUE,
                plain(DISCOUNT_TEXT,
                      LocalDate.of(2026,
                                   11,
                                   10)));
  }

  /**
   * An invoice that was not imported states with getPaymentTerms the due date of the invoice, also if
   * a cash discount ends on the same day.
   */
  @Test
  void keepsTheDueDateOfAnInvoiceThatWasNotImported() {
    var     day      = Date.from(DUE.atStartOfDay(ZONE)
                                    .toInstant());
    var     discount = new org.mustangproject.CashDiscount(new BigDecimal("2"),
                                                           14).setDueDate(day);
    Invoice invoice  = mustangInvoice();
    invoice.setPaymentTermDescription(null)
           .setDueDate(null)
           .setPaymentTerms(new PaymentTerms(NET_TEXT,
                                             day))
           .addCashDiscount(discount);
    assertEquals(DUE,
                 adapter().map(invoice)
                          .invoice()
                          .dueDate());

    Invoice stated = imported(discountUntil("20261210"));
    stated.setDueDate(day);
    assertEquals(DUE,
                 accepted(stated).dueDate());
  }

  /**
   * The lines of the preceding text are the cash discounts that Mustang's import lists as well; they
   * are written once.
   */
  @Test
  void keepsTheCashDiscountLinesOfAPrecedingTextOnce() {
    var invoice = accepted(imported(term(TEXT_TEXT + "\n#SKONTO#TAGE=10#PROZENT=3.00#\n",
                                         ""),
                                    NET));
    assertTerms(invoice,
                NET_TEXT,
                DUE,
                plain(TEXT_TEXT,
                      null));
    assertEquals(List.of(CashDiscount.of(10,
                                         new BigDecimal("3"))),
                 invoice.cashDiscounts());
  }

  /**
   * An own implementation of the export interface with the same values as the import: its due date
   * is stated, not left over by Mustang's import, and stays a contradiction.
   */
  @Test
  void stillReportsTheDueDateOfAnotherImplementation() {
    Invoice invoice = imported(NET,
                               discount(ISSUE,
                                        "35.70"));
    var own = (IExportableTransaction) Proxy.newProxyInstance(DueDateOrderTest.class.getClassLoader(),
                                                              new Class<?>[] { IExportableTransaction.class },
                                                              (proxy, method, arguments) -> {
                                                                try {
                                                                  return method.invoke(invoice,
                                                                                       arguments);
                                                                } catch (InvocationTargetException e) {
                                                                  throw e.getCause();
                                                                }
                                                              });
    assertTrue(getters(adapter().map(own)).contains(DUE_DATE));
    assertThrows(IllegalArgumentException.class,
                 () -> adapter().toInvoice(own));
  }

  /**
   * A due date of the invoice that is neither one of the payment terms nor a base date is reported.
   */
  @Test
  void stillReportsAContradictingDueDate() {
    for (var terms : List.of(List.of(NET,
                                     TEXT),
                             List.of(TEXT,
                                     NET),
                             List.of(NET,
                                     discount(ISSUE,
                                              "35.70")))) {
      Date    other   = date(2026,
                             11,
                             15);
      Invoice invoice = imported(terms.toArray(String[]::new));
      invoice.setDueDate(other);
      var mapping = adapter().map(invoice);
      assertEquals(DUE,
                   mapping.invoice()
                          .dueDate());
      assertEquals(List.of(DUE_DATE),
                   getters(mapping));
    }
  }

  /**
   * A term that is stated twice, also as the same object, stays stated twice.
   */
  @Test
  void keepsATermThatIsStatedTwice() {
    Invoice invoice = mustangInvoice();
    invoice.setPaymentTermDescription(null)
           .setDueDate(null);
    var net = new PaymentTerms(NET_TEXT,
                               Date.from(DUE.atStartOfDay(ZONE)
                                            .toInstant()));
    invoice.addPaymentTerms(new PaymentTerms(TEXT_TEXT,
                                             null))
           .addPaymentTerms(net)
           .addPaymentTerms(net);
    assertTerms(adapter().map(invoice)
                         .invoice(),
                NET_TEXT,
                DUE,
                plain(TEXT_TEXT,
                      null),
                plain(NET_TEXT,
                      DUE));
  }

  /**
   * Mapping does not make Mustang calculate and store the amount of a cash discount.
   */
  @Test
  void leavesTheCashDiscountOfMustangUnchanged() {
    var     discount = new org.mustangproject.CashDiscount(new BigDecimal("2"),
                                                           14).setBasisAmount(new BigDecimal("100.00"));
    Invoice invoice  = mustangInvoice();
    invoice.addCashDiscount(discount);
    assertEquals(List.of(),
                 getters(adapter().map(invoice)));
    assertFalse(discount.hasSetActualAmount());
  }

  /**
   * Outside EXTENDED there is one payment term: the one with the due date is kept, the text is
   * reported.
   */
  @Test
  void keepsTheDueDateOutsideExtended() {
    Invoice invoice = mustangInvoice();
    invoice.addPaymentTerms(new PaymentTerms("Bitte Rechnungsnummer angeben",
                                             null))
           .addPaymentTerms(new PaymentTerms("Zahlbar bis 10.12.2026",
                                             date(2026,
                                                  12,
                                                  10)));
    var mapping = MustangInvoiceAdapter.builder()
                                       .zone(ZoneId.of("Europe/Berlin"))
                                       .build()
                                       .map(invoice);
    assertEquals(DUE,
                 mapping.invoice()
                        .dueDate());
    assertEquals("Zahlbar bis 10.12.2026",
                 mapping.invoice()
                        .paymentTerms());
    var loss = mapping.losses()
                      .stream()
                      .filter(each -> each.getter()
                                          .equals("IExportableTransaction.getExtendedPaymentTerms"))
                      .toList();
    assertEquals(1,
                 loss.size());
    assertTrue(loss.getFirst()
                   .reason()
                   .contains("Bitte Rechnungsnummer angeben"),
               loss::toString);
  }
}
