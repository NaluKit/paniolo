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
import org.junit.jupiter.api.Test;
import org.mustangproject.Invoice;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.date;
import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Invoices without delivery date or ship-to party, e.g. for services billed for a period.
 */
class MissingDeliveryTest {
  private static final Paniolo PANIOLO = Paniolo.create();

  private final MustangInvoiceAdapter adapter = MustangInvoiceAdapter.builder()
                                                                     .zone(ZoneId.of("Europe/Berlin"))
                                                                     .build();

  @Test
  void mapsAnInvoiceWithoutDelivery() {
    Invoice mustang = mustangInvoice().setDeliveryDate(null);
    assertNull(adapter.toInvoice(mustang)
                      .delivery());
  }

  @Test
  void mapsAnInvoiceForAPeriod() {
    Invoice mustang = mustangInvoice().setDeliveryDate(null)
                                      .setDetailedDeliveryPeriod(date(2026,
                                                                      10,
                                                                      1),
                                                                 date(2026,
                                                                      10,
                                                                      31));
    var invoice = adapter.toInvoice(mustang);
    assertNull(invoice.delivery());
    assertEquals(LocalDate.of(2026,
                              10,
                              1),
                 invoice.invoicePeriod()
                        .startDate());
    for (var syntax : List.of(InvoiceSyntax.UBL,
                              InvoiceSyntax.CII)) {
      var result = PANIOLO.validate(PANIOLO.toBytes(invoice,
                                                    syntax));
      assertTrue(result.isValid(),
                 result.messages()::toString);
    }
  }

  /**
   * A ship-to party without name and street is none, but its values are not dropped silently.
   */
  @Test
  void reportsAShipToPartyWithoutNameAndStreet() {
    Invoice mustang = mustangInvoice().setDeliveryDate(null)
                                      .setShipToOrganisationID("4000001000005")
                                      .setShipToLocation("Hamburg");
    var mapping = adapter.map(mustang);
    assertNull(mapping.invoice()
                      .delivery());
    assertEquals(List.of("4000001000005",
                         "Hamburg"),
                 mapping.losses()
                        .stream()
                        .map(MappingLoss::value)
                        .toList());
  }
}
