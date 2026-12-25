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
import io.github.nalukit.paniolo.model.common.ProcessControl;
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
 * Direct debits and the accounts that Mustang's import keeps at the recipient next to them.
 */
class DirectDebitTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  DEBITED = "DE21860000000086001055";
  private static final String  OTHER   = "DE02120300000000202051";

  private final MustangInvoiceAdapter adapter = MustangInvoiceAdapter.builder()
                                                                     .processControl(ProcessControl.en16931())
                                                                     .zone(ZoneId.of("Europe/Berlin"))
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
}
