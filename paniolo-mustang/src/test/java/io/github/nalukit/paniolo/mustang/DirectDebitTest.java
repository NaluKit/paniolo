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
import io.github.nalukit.paniolo.model.common.CreditTransfer;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.common.value.PaymentMeansCode;
import org.junit.jupiter.api.Test;
import org.mustangproject.BankDetails;
import org.mustangproject.DirectDebit;
import org.mustangproject.Invoice;
import org.mustangproject.ZUGFeRD.ZUGFeRDInvoiceImporter;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.List;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Direct debits and the accounts that Mustang's import keeps at the recipient next to them, and the one
 * payment means code and text of an invoice.
 */
class DirectDebitTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  DEBITED = "DE21860000000086001055";
  private static final String  OTHER   = "DE02120300000000202051";

  private final MustangInvoiceAdapter adapter = MustangInvoiceAdapter.builder()
                                                                     .processControl(ProcessControl.en16931())
                                                                     .zone(ZoneId.of("Europe/Berlin"))
                                                                     .build();

  /**
   * For invoices whose accounts at the recipient are known to be those of the payee.
   */
  private final MustangInvoiceAdapter payeeAdapter = MustangInvoiceAdapter.builder()
                                                                          .processControl(ProcessControl.en16931())
                                                                          .zone(ZoneId.of("Europe/Berlin"))
                                                                          .recipientAccountsAsPayee(true)
                                                                          .build();

  private static Invoice withDebits(DirectDebit... debits) {
    Invoice invoice = mustangInvoice();
    invoice.getSender()
           .getBankDetails()
           .clear();
    for (var debit : debits) {
      invoice.getSender()
             .addDebitDetails(debit);
    }
    return invoice;
  }

  private static List<Object> values(MustangMapping mapping) {
    return mapping.losses()
                  .stream()
                  .map(MappingLoss::value)
                  .toList();
  }

  /**
   * Mustang's CII import states the debited account at the recipient as well.
   */
  @Test
  void mapsAnImportedDirectDebitWithoutLoss() throws Exception {
    var expected = adapter.toInvoice(withDebits(new DirectDebit(DEBITED,
                                                                "M-1")));
    var importer = new ZUGFeRDInvoiceImporter();
    importer.fromXML(new String(PANIOLO.toBytes(expected,
                                                InvoiceSyntax.CII),
                                StandardCharsets.UTF_8));
    var imported = importer.extractInvoice();
    assertEquals(DEBITED,
                 imported.getRecipient()
                         .getBankDetails()
                         .getFirst()
                         .getOwnIBAN());
    var payment = adapter.map(imported);
    assertTrue(payment.losses()
                      .stream()
                      .noneMatch(loss -> loss.getter()
                                             .startsWith("TradeParty.")),
               payment.losses()::toString);
    assertEquals(expected.paymentInstruction()
                         .directDebit(),
                 payment.invoice()
                        .paymentInstruction()
                        .directDebit());
    assertTrue(payment.invoice()
                      .paymentInstruction()
                      .creditTransfers()
                      .isEmpty());
  }

  @Test
  void comparesTheDebitedAccountWithoutSpaces() {
    Invoice invoice = withDebits(new DirectDebit(DEBITED,
                                                 "M-1"));
    invoice.getRecipient()
           .addBankDetails(new BankDetails("DE21 8600 0000 0086 0010 55"));
    assertEquals(DEBITED,
                 adapter.toInvoice(invoice)
                        .paymentInstruction()
                        .directDebit()
                        .debitedAccountId());
  }

  /**
   * The role of another account is unknown: it is reported and never becomes an account of the payee.
   */
  @Test
  void reportsOtherAccountsOfTheRecipient() {
    Invoice invoice = withDebits(new DirectDebit(DEBITED,
                                                 "M-1"));
    invoice.getRecipient()
           .addBankDetails(new BankDetails(DEBITED))
           .addBankDetails(new BankDetails(OTHER,
                                           "BYLADEM1001").setAccountName("Muster GmbH"));
    var mapping = adapter.map(invoice);
    assertEquals(List.of("TradeParty.getBankDetails.getOwnIBAN",
                         "TradeParty.getBankDetails.getAccountName",
                         "TradeParty.getBankDetails.getOwnBIC"),
                 mapping.losses()
                        .stream()
                        .map(MappingLoss::getter)
                        .toList());
    assertEquals(List.of(OTHER,
                         "Muster GmbH",
                         "BYLADEM1001"),
                 values(mapping));
    assertTrue(mapping.invoice()
                      .paymentInstruction()
                      .creditTransfers()
                      .isEmpty());
    assertThrows(IllegalArgumentException.class,
                 () -> adapter.toInvoice(invoice));
  }

  @Test
  void reportsAFurtherDirectDebit() {
    Invoice invoice = withDebits(new DirectDebit(DEBITED,
                                                 "M-1"),
                                 new DirectDebit(OTHER,
                                                 "M-2"));
    var mapping = adapter.map(invoice);
    assertEquals("M-1",
                 mapping.invoice()
                        .paymentInstruction()
                        .directDebit()
                        .mandateReference());
    assertEquals(List.of("M-2"),
                 values(mapping));
    assertThrows(IllegalArgumentException.class,
                 () -> adapter.toInvoice(invoice));
  }

  /**
   * As in Mustang's export, accounts of the recipient do not matter for a credit transfer.
   */
  @Test
  void ignoresAccountsOfTheRecipientForACreditTransfer() {
    Invoice invoice = mustangInvoice();
    invoice.getRecipient()
           .addBankDetails(new BankDetails(OTHER));
    assertEquals(1,
                 adapter.toInvoice(invoice)
                        .paymentInstruction()
                        .creditTransfers()
                        .size());
  }

  /**
   * The same IBAN as account of the payee and as debited account, read by Mustang's own UBL import:
   * Mustang keeps one account at the recipient, as for a CII invoice with a direct debit only.
   */
  @Test
  void keepsBothRolesOfTheSameAccount() throws Exception {
    var direct = withDebits(new DirectDebit(DEBITED,
                                            "M-1"));
    direct.getRecipient()
          .addBankDetails(new BankDetails(DEBITED));
    direct.setDeliveryDate(null);
    var ubl = PANIOLO.toBytes(payeeAdapter.toInvoice(direct),
                              InvoiceSyntax.UBL);
    var xml = new String(ubl,
                         StandardCharsets.UTF_8);
    assertTrue(xml.contains("PayeeFinancialAccount>") && xml.contains("PayerFinancialAccount>"),
               xml);
    var importer = new ZUGFeRDInvoiceImporter();
    importer.fromXML(xml);
    var imported = importer.extractInvoice();
    // Mustang reads the name of a party from cac:PartyName only, not from the legal entity.
    imported.getSender()
            .setName("Muster GmbH");
    imported.getRecipient()
            .setName("Kunde GmbH");
    var expected = PANIOLO.read(ubl)
                          .paymentInstruction();
    var mapping = payeeAdapter.map(imported);
    var payment = mapping.invoice()
                         .paymentInstruction();
    assertEquals(List.of(new CreditTransfer(DEBITED,
                                            null,
                                            null)),
                 expected.creditTransfers());
    assertEquals(expected.creditTransfers(),
                 payment.creditTransfers());
    assertEquals(expected.directDebit(),
                 payment.directDebit());
    assertTrue(mapping.losses()
                      .stream()
                      .noneMatch(loss -> loss.getter()
                                             .startsWith("TradeParty.getBankDetails")),
               mapping.losses()::toString);

    // Without the role, the account is taken as a copy of the debited one.
    var unknown = adapter.map(imported)
                         .invoice()
                         .paymentInstruction();
    assertTrue(unknown.creditTransfers()
                      .isEmpty());
    assertEquals(expected.directDebit(),
                 unknown.directDebit());
  }

  @Test
  void mapsAccountsOfThePayeeNextToTheDirectDebit() {
    Invoice invoice = withDebits(new DirectDebit(DEBITED,
                                                 "M-1"));
    invoice.getRecipient()
           .addBankDetails(new BankDetails(DEBITED))
           .addBankDetails(new BankDetails(OTHER,
                                           "BYLADEM1001").setAccountName("Muster GmbH"));
    var mapped = payeeAdapter.toInvoice(invoice);
    assertEquals(List.of(new CreditTransfer(DEBITED,
                                            null,
                                            null),
                         new CreditTransfer(OTHER,
                                            "Muster GmbH",
                                            "BYLADEM1001")),
                 mapped.paymentInstruction()
                       .creditTransfers());
    for (var syntax : List.of(InvoiceSyntax.CII,
                              InvoiceSyntax.UBL)) {
      byte[] xml = PANIOLO.toBytes(mapped,
                                   syntax);
      assertEquals(mapped.paymentInstruction(),
                   PANIOLO.read(xml)
                          .paymentInstruction(),
                   syntax::toString);
      assertTrue(PANIOLO.validate(xml)
                        .isValid(),
                 syntax::toString);
    }
  }

  @Test
  void reportsAnAccountOfThePayeeWithoutNumber() {
    Invoice invoice = withDebits(new DirectDebit(DEBITED,
                                                 "M-1"));
    invoice.getRecipient()
           .addBankDetails(new BankDetails(null,
                                           "BYLADEM1001"));
    var mapping = payeeAdapter.map(invoice);
    assertEquals(List.of("BYLADEM1001"),
                 values(mapping));
    assertTrue(mapping.invoice()
                      .paymentInstruction()
                      .creditTransfers()
                      .isEmpty());
  }

  @Test
  void ignoresTheRoleOfRecipientAccountsForACreditTransfer() {
    Invoice invoice = mustangInvoice();
    invoice.getRecipient()
           .addBankDetails(new BankDetails(OTHER));
    assertEquals(adapter.toInvoice(invoice)
                        .paymentInstruction(),
                 payeeAdapter.toInvoice(invoice)
                             .paymentInstruction());
  }

  /**
   * An invoice has one payment means code and text: those of another payment means are reported, wherever
   * its account is in the list, and the accounts and the direct debit are kept.
   */
  @Test
  void reportsAnotherPaymentMeansOfAnAccount() {
    var transfer = means(OTHER,
                         "42",
                         "Bank transfer");
    var debited = means(DEBITED,
                        "59",
                        "Lastschrift");
    for (var accounts : List.of(List.of(transfer,
                                        debited),
                                List.of(debited,
                                        transfer))) {
      Invoice invoice = withDebit("Lastschrift",
                                  accounts);
      var mapping = payeeAdapter.map(invoice);
      assertEquals(List.of("TradeParty.getBankDetails.getPaymentMeansCode",
                           "TradeParty.getBankDetails.getPaymentMeansInformation"),
                   getters(mapping));
      assertEquals(List.of("42",
                           "Bank transfer"),
                   values(mapping));
      assertTrue(mapping.losses()
                        .stream()
                        .allMatch(loss -> loss.subject()
                                              .contains(OTHER)),
                 mapping.losses()::toString);
      var payment = mapping.invoice()
                           .paymentInstruction();
      assertEquals(PaymentMeansCode.of("59"),
                   payment.meansCode());
      assertEquals("Lastschrift",
                   payment.meansText());
      assertEquals(accounts.stream()
                           .map(BankDetails::getIBAN)
                           .toList(),
                   payment.creditTransfers()
                          .stream()
                          .map(CreditTransfer::iban)
                          .toList());
      assertEquals(DEBITED,
                   payment.directDebit()
                          .debitedAccountId());
      assertThrows(IllegalArgumentException.class,
                   () -> payeeAdapter.toInvoice(invoice));
    }
  }

  @Test
  void reportsAnotherPaymentMeansText() {
    Invoice invoice = withDebit("Lastschrift",
                                List.of(means(OTHER,
                                              "59",
                                              "Different text")));
    assertEquals(List.of("Different text"),
                 values(payeeAdapter.map(invoice)));
    assertThrows(IllegalArgumentException.class,
                 () -> payeeAdapter.toInvoice(invoice));
    assertEquals(List.of("Different text"),
                 values(payeeAdapter.map(withDebit(null,
                                                   List.of(means(OTHER,
                                                                 "59",
                                                                 "Different text"))))));
  }

  /**
   * Without the role, an account with the IBAN of the debited account is a copy of it, but not with
   * another payment means.
   */
  @Test
  void reportsAnotherPaymentMeansOfTheDebitedAccount() {
    assertEquals(List.of("42"),
                 values(adapter.map(withDebit("Lastschrift",
                                              List.of(means(DEBITED,
                                                            "42",
                                                            null))))));
  }

  /**
   * Code 58 without Mustang's own text was stated, the values of a new {@link BankDetails} were not.
   */
  @Test
  void reportsAStatedCreditTransferOnly() {
    assertEquals(List.of("58"),
                 values(payeeAdapter.map(withDebit("Lastschrift",
                                                   List.of(means(OTHER,
                                                                 "58",
                                                                 null))))));
    for (var account : List.of(new BankDetails(OTHER),
                               new BankDetails(OTHER).setPaymentMeansCode("59"),
                               means(OTHER,
                                     "59",
                                     "Lastschrift"),
                               means(OTHER,
                                     "59",
                                     null),
                               means(OTHER,
                                     null,
                                     " "))) {
      assertEquals(1,
                   payeeAdapter.toInvoice(withDebit("Lastschrift",
                                                    List.of(account)))
                               .paymentInstruction()
                               .creditTransfers()
                               .size());
    }
  }

  /**
   * Without a direct debit, code and text of the first credit transfer are used.
   */
  @Test
  void reportsAnotherTextOfAFurtherCreditTransfer() {
    Invoice invoice = withTransfers(means(DEBITED,
                                          "58",
                                          "Text A"),
                                    means(OTHER,
                                          "58",
                                          "Text B"));
    var mapping = adapter.map(invoice);
    assertEquals(List.of("IZUGFeRDTradeSettlementPayment.getPaymentMeansInformation"),
                 getters(mapping));
    assertEquals(List.of("Text B"),
                 values(mapping));
    assertTrue(mapping.losses()
                      .getFirst()
                      .subject()
                      .contains(OTHER));
    assertEquals("Text A",
                 mapping.invoice()
                        .paymentInstruction()
                        .meansText());
    assertEquals(2,
                 mapping.invoice()
                        .paymentInstruction()
                        .creditTransfers()
                        .size());
    assertThrows(IllegalArgumentException.class,
                 () -> adapter.toInvoice(invoice));
    // The text of a new BankDetails is used for the first one, but a stated text is not dropped for it.
    assertEquals(List.of("Text B"),
                 values(adapter.map(withTransfers(new BankDetails(DEBITED),
                                                  means(OTHER,
                                                        "58",
                                                        "Text B")))));
  }

  @Test
  void acceptsFurtherCreditTransfersWithoutAnotherText() {
    for (var further : List.of(means(OTHER,
                                     "58",
                                     "Text A"),
                               means(OTHER,
                                     "58",
                                     null),
                               new BankDetails(OTHER))) {
      assertEquals(2,
                   adapter.toInvoice(withTransfers(means(DEBITED,
                                                         "58",
                                                         "Text A"),
                                                   further))
                          .paymentInstruction()
                          .creditTransfers()
                          .size());
    }
  }

  private static Invoice withTransfers(BankDetails... accounts) {
    Invoice invoice = withDebits();
    for (var account : accounts) {
      invoice.getSender()
             .addBankDetails(account);
    }
    return invoice;
  }

  private static BankDetails means(String iban,
                                   String code,
                                   String text) {
    var account = new BankDetails(iban);
    account.setPaymentMeansCode(code);
    account.setPaymentMeansInformation(text);
    return account;
  }

  private static Invoice withDebit(String text,
                                   List<BankDetails> accounts) {
    var debit = new DirectDebit(DEBITED,
                                "M-1");
    debit.setPaymentMeansInformation(text);
    Invoice invoice = withDebits(debit);
    accounts.forEach(invoice.getRecipient()::addBankDetails);
    return invoice;
  }

  private static List<String> getters(MustangMapping mapping) {
    return mapping.losses()
                  .stream()
                  .map(MappingLoss::getter)
                  .toList();
  }
}
