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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mustangproject.Invoice;
import org.mustangproject.LegalOrganisation;
import org.mustangproject.TradeParty;
import org.mustangproject.ZUGFeRD.ZUGFeRDInvoiceImporter;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.List;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * E15: a cash discount that Mustang states both as a line of the payment terms description and in
 * its list of cash discounts is one cash discount of the Paniolo invoice. Mustang's import of an
 * XRechnung keeps the {@code #SKONTO#} lines in the description and adds them to the list.
 */
class CashDiscountLinesTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final ZoneId  ZONE    = ZoneId.of("Europe/Berlin");
  private static final String  FREE    = "Zahlbar innerhalb von 30 Tagen";
  private static final String  LINE    = "#SKONTO#TAGE=14#PROZENT=2.00#";
  private static final String  BASIS   = "#SKONTO#TAGE=14#PROZENT=2.00#BASISBETRAG=595.00#";

  private static MustangInvoiceAdapter adapter() {
    return MustangInvoiceAdapter.builder()
                                .zone(ZONE)
                                .processControl(new ProcessControl(null,
                                                                   ProcessControl.EN16931))
                                .build();
  }

  private static org.mustangproject.CashDiscount discount(String percent,
                                                          int days) {
    return new org.mustangproject.CashDiscount(new BigDecimal(percent),
                                               days);
  }

  private static org.mustangproject.CashDiscount withBasis(String percent,
                                                           int days,
                                                           String basis) {
    return discount(percent,
                    days).setBasisAmount(new BigDecimal(basis));
  }

  private static CashDiscount paniolo(int days,
                                      String percent,
                                      String basis) {
    return new CashDiscount(days,
                            new BigDecimal(percent),
                            basis == null ?
                            null :
                            new BigDecimal(basis));
  }

  private static int markers(String text) {
    return text == null ?
           0 :
           text.split("#SKONTO#",
                      -1).length - 1;
  }

  /**
   * Maps strictly, writes CII and UBL, and checks that the model, BT-20, and the invoice read back
   * state the same cash discounts.
   */
  private static io.github.nalukit.paniolo.model.Invoice consistent(Invoice mustang,
                                                                    List<CashDiscount> expected) {
    var mapping = adapter().map(mustang);
    assertTrue(mapping.isLossless(),
               () -> String.valueOf(mapping.losses()));
    var invoice = adapter().toInvoice(mustang);
    assertEquals(expected,
                 invoice.cashDiscounts());
    for (var syntax : List.of(InvoiceSyntax.CII,
                              InvoiceSyntax.UBL)) {
      String xml  = PANIOLO.toXml(invoice,
                                  syntax);
      var    read = PANIOLO.read(xml);
      assertEquals(expected,
                   read.cashDiscounts(),
                   syntax::name);
      assertEquals(invoice.paymentTerms() == null ?
                   null :
                   invoice.paymentTerms()
                          .strip(),
                   read.paymentTerms(),
                   syntax::name);
      String terms = CashDiscount.paymentTerms(read.paymentTerms(),
                                               read.cashDiscounts());
      assertEquals(expected.size(),
                   markers(terms),
                   terms);
      assertFalse(terms.contains("\n\n"),
                  terms);
    }
    return invoice;
  }

  /**
   * T171-E15-1: free text with or without a closing line break and one cash discount of the list.
   */
  @ParameterizedTest
  @ValueSource(strings = { FREE,
                           FREE + "\n" })
  void writesOneLineForFreeTextAndOneListedDiscount(String description) {
    Invoice mustang = mustangInvoice();
    mustang.setPaymentTermDescription(description);
    mustang.addCashDiscount(discount("2",
                                     14));
    var invoice = consistent(mustang,
                             List.of(paniolo(14,
                                             "2.00",
                                             null)));
    assertEquals(description,
                 invoice.paymentTerms());
    assertEquals(FREE + "\n" + LINE + "\n",
                 CashDiscount.paymentTerms(invoice.paymentTerms(),
                                           invoice.cashDiscounts()));
  }

  /**
   * T171-E15-2: the same line in the description and in the list is one cash discount, also with
   * a base amount.
   */
  @ParameterizedTest
  @ValueSource(booleans = { false,
                            true })
  void writesALineOfTheDescriptionAndTheListOnce(boolean basis) {
    Invoice mustang = mustangInvoice();
    mustang.setPaymentTermDescription(FREE + "\n" + (basis ?
                                                     BASIS :
                                                     LINE) + "\n");
    mustang.addCashDiscount(basis ?
                            withBasis("2",
                                      14,
                                      "595.00") :
                            discount("2",
                                     14));
    var invoice = consistent(mustang,
                             List.of(paniolo(14,
                                             "2.00",
                                             basis ?
                                             "595.00" :
                                             null)));
    assertEquals(FREE,
                 invoice.paymentTerms());
  }

  /**
   * A line of the description without an entry in the list is a cash discount of the model, not
   * text.
   */
  @Test
  void takesALineOfTheDescriptionWithoutListAsCashDiscount() {
    Invoice mustang = mustangInvoice();
    mustang.setPaymentTermDescription(FREE + "\n" + BASIS);
    var invoice = consistent(mustang,
                             List.of(paniolo(14,
                                             "2.00",
                                             "595.00")));
    assertEquals(FREE,
                 invoice.paymentTerms());
  }

  /**
   * T171-E15-3: equal entries of the list stay as often as the list states them, with and without
   * a line of the description.
   */
  @ParameterizedTest
  @ValueSource(booleans = { false,
                            true })
  void keepsEqualEntriesOfTheList(boolean line) {
    Invoice mustang = mustangInvoice();
    if (line) {
      mustang.setPaymentTermDescription(FREE + "\n" + LINE);
    }
    mustang.addCashDiscount(discount("2",
                                     14));
    mustang.addCashDiscount(discount("2",
                                     14));
    consistent(mustang,
               List.of(paniolo(14,
                               "2.00",
                               null),
                       paniolo(14,
                               "2.00",
                               null)));
  }

  /**
   * T171-E15-3: two equal lines of the description stay two, also with one equal entry in the list.
   */
  @Test
  void keepsEqualLinesOfTheDescription() {
    Invoice mustang = mustangInvoice();
    mustang.setPaymentTermDescription(FREE + "\n" + LINE + "\n" + LINE);
    mustang.addCashDiscount(discount("2",
                                     14));
    consistent(mustang,
               List.of(paniolo(14,
                               "2.00",
                               null),
                       paniolo(14,
                               "2.00",
                               null)));
  }

  /**
   * T171-E15-4: other days, percentages, or base amounts are other cash discounts. A listed
   * discount with a base amount does not repeat a line without one.
   */
  @Test
  void keepsDiscountsWithOtherValuesApart() {
    Invoice mustang = mustangInvoice();
    mustang.setPaymentTermDescription(FREE + "\n" + LINE + "\n#SKONTO#TAGE=7#PROZENT=3.00#BASISBETRAG=100.00#");
    mustang.addCashDiscount(discount("3",
                                     14));
    mustang.addCashDiscount(discount("2",
                                     30));
    mustang.addCashDiscount(withBasis("2",
                                      14,
                                      "595.00"));
    mustang.addCashDiscount(withBasis("3",
                                      7,
                                      "200.00"));
    consistent(mustang,
               List.of(paniolo(14,
                               "2.00",
                               null),
                       paniolo(7,
                               "3.00",
                               "100.00"),
                       paniolo(14,
                               "3.00",
                               null),
                       paniolo(30,
                               "2.00",
                               null),
                       paniolo(14,
                               "2.00",
                               "595.00"),
                       paniolo(7,
                               "3.00",
                               "200.00")));
  }

  /**
   * A listed discount without base amount is the line with the same days and percentage and a
   * base amount: Mustang's import does not read the base amount of a line.
   */
  @Test
  void takesTheBaseAmountOfTheLineForAListedDiscountWithoutOne() {
    Invoice mustang = mustangInvoice();
    mustang.setPaymentTermDescription(FREE + "\n" + BASIS + "\n");
    mustang.addCashDiscount(discount("2",
                                     14));
    consistent(mustang,
               List.of(paniolo(14,
                               "2.00",
                               "595.00")));
  }

  /**
   * T171-E15-5: UBL or CII, Mustang's import, the adapter, and Paniolo's writer, three times: the
   * cash discounts stay the same.
   */
  @ParameterizedTest
  @EnumSource(value = InvoiceSyntax.class,
              names = { "UBL",
                        "CII" })
  void keepsTheCashDiscountsOverRepeatedMigrations(InvoiceSyntax syntax) throws Exception {
    Invoice start = mustangInvoice();
    // Mustang's import names a party by its trading name and expects a delivery address in UBL.
    ((LegalOrganisation) start.getSender()
                              .getLegalOrganisation()).setTradingBusinessName("Muster GmbH");
    start.getRecipient()
         .setLegalOrganisation(new LegalOrganisation().setTradingBusinessName("Kunde GmbH"));
    start.setDeliveryAddress(new TradeParty("Kunde GmbH",
                                            "Lieferweg 3",
                                            "20095",
                                            "Hamburg",
                                            "DE"));
    start.setPaymentTermDescription(FREE);
    start.addCashDiscount(discount("2",
                                   14));
    start.addCashDiscount(withBasis("3",
                                    7,
                                    "595.00"));
    var expected = List.of(paniolo(14,
                                   "2.00",
                                   null),
                           paniolo(7,
                                   "3.00",
                                   "595.00"));
    var invoice = adapter().toInvoice(start);
    assertEquals(expected,
                 invoice.cashDiscounts());
    for (int round = 1; round <= 3; round++) {
      String xml      = PANIOLO.toXml(invoice,
                                      syntax);
      var    importer = new ZUGFeRDInvoiceImporter();
      importer.fromXML(xml);
      Invoice imported = importer.extractInvoice();
      // Mustang's import keeps the lines in the description and adds them to the list.
      assertEquals(2,
                   markers(imported.getPaymentTermDescription()),
                   imported.getPaymentTermDescription());
      assertEquals(2,
                   imported.getCashDiscounts().length);
      var mapping = adapter().map(imported);
      assertEquals(List.of(),
                   mapping.losses()
                          .stream()
                          .filter(loss -> loss.getter()
                                              .contains("PaymentTerm") || loss.getter()
                                                                              .contains("CashDiscount"))
                          .toList());
      invoice = mapping.invoice();
      assertEquals(expected,
                   invoice.cashDiscounts(),
                   "round " + round);
      assertEquals(FREE,
                   invoice.paymentTerms(),
                   "round " + round);
      assertEquals(expected,
                   PANIOLO.read(PANIOLO.toXml(invoice,
                                              syntax))
                          .cashDiscounts(),
                   "round " + round);
    }
  }

  /**
   * T171-E15-6: a cash discount that is not on a line of its own is not readable; it stays in the
   * text, is reported with the line, and refused strictly.
   */
  @Test
  void reportsACashDiscountThatDoesNotStartItsLine() {
    Invoice mustang = mustangInvoice();
    String  inline  = FREE + LINE;
    mustang.setPaymentTermDescription(inline);
    var mapping = adapter().map(mustang);
    assertEquals(List.of(),
                 mapping.invoice()
                        .cashDiscounts());
    assertEquals(inline,
                 mapping.invoice()
                        .paymentTerms());
    var loss = mapping.losses()
                      .stream()
                      .filter(each -> each.getter()
                                          .equals("IExportableTransaction.getPaymentTermDescription"))
                      .findFirst()
                      .orElseThrow();
    assertEquals(inline,
                 loss.value());
    assertTrue(loss.reason()
                   .contains("does not start its own line"),
               loss::reason);
    var refused = assertThrows(IllegalArgumentException.class,
                               () -> adapter().toInvoice(mustang));
    assertTrue(refused.getMessage()
                      .contains("getPaymentTermDescription"),
               refused::getMessage);
  }

  /**
   * T171-E15-6: a line that Mustang's import reads as a cash discount but BR-DE-18 does not, here
   * without the two decimals of the percentage. The listed discount stays, the line stays in the
   * text and is reported, so the changed number of cash discounts is not silent.
   */
  @Test
  void reportsAnUnreadableLineOfTheDescription() {
    Invoice mustang = mustangInvoice();
    String  line    = "#SKONTO#TAGE=14#PROZENT=2#";
    mustang.setPaymentTermDescription(FREE + "\n" + line + "\n" + LINE);
    mustang.addCashDiscount(discount("2",
                                     14));
    mustang.addCashDiscount(discount("2",
                                     14));
    var mapping = adapter().map(mustang);
    assertEquals(List.of(paniolo(14,
                                 "2.00",
                                 null),
                         paniolo(14,
                                 "2.00",
                                 null)),
                 mapping.invoice()
                        .cashDiscounts());
    assertEquals(FREE + "\n" + line,
                 mapping.invoice()
                        .paymentTerms());
    var loss = mapping.losses()
                      .stream()
                      .filter(each -> each.getter()
                                          .equals("IExportableTransaction.getPaymentTermDescription"))
                      .findFirst()
                      .orElseThrow();
    assertEquals(line,
                 loss.value());
    assertThrows(IllegalArgumentException.class,
                 () -> adapter().toInvoice(mustang));
  }

  /**
   * T171-E15-6: an entry of the list whose text states no cash discount, here one of zero days,
   * is reported with its text, not dropped silently.
   */
  @Test
  void reportsAListedDiscountWithoutReadableText() {
    Invoice mustang = mustangInvoice();
    mustang.addCashDiscount(discount("2",
                                     0));
    var mapping = adapter().map(mustang);
    assertEquals(List.of(),
                 mapping.invoice()
                        .cashDiscounts());
    assertTrue(mapping.losses()
                      .stream()
                      .anyMatch(loss -> loss.getter()
                                            .equals("IExportableTransaction.getCashDiscounts") && "#SKONTO#TAGE=0#PROZENT=2.00#".equals(loss.value())),
               () -> String.valueOf(mapping.losses()));
    assertThrows(IllegalArgumentException.class,
                 () -> adapter().toInvoice(mustang));
  }
}
