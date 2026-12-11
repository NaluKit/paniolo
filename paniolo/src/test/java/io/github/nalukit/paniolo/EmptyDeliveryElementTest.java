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
import io.github.nalukit.paniolo.model.common.InvoicePeriod;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Without delivery information (BG-13) the CII output still carries one empty
 * {@code ram:ApplicableHeaderTradeDelivery}: the element is mandatory in the CII schema, so it cannot
 * be omitted. For services billed for a period, the invoicing period (BT-73/BT-74) replaces the
 * delivery date (BT-72); Paniolo does not derive a delivery date from it. A validator that forbids
 * empty elements (PEPPOL-EN16931-R008) reports this element; that finding cannot be avoided without
 * inventing data or breaking the schema.
 */
class EmptyDeliveryElementTest {
  private static final Paniolo PANIOLO = Paniolo.create();

  @Test
  void invoicePeriodWithoutDeliveryWritesOneEmptyDeliveryElementAndNoDeliveryDate() {
    var invoice = TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                       "T-58")
                              .delivery(null)
                              .invoicePeriod(InvoicePeriod.create()
                                                          .startDate(LocalDate.of(2025,
                                                                                  12,
                                                                                  1))
                                                          .endDate(LocalDate.of(2025,
                                                                                12,
                                                                                31))
                                                          .build())
                              .build();

    String xml = PANIOLO.toXml(invoice,
                               InvoiceSyntax.CII);

    assertEquals(1,
                 xml.split("<ram:ApplicableHeaderTradeDelivery/>",
                           -1).length - 1,
                 "mandatory element is written once, empty");
    assertTrue(!xml.contains("ram:ActualDeliverySupplyChainEvent"),
               "no delivery date is derived from the invoicing period");
    assertTrue(xml.contains("<ram:BillingSpecifiedPeriod>"),
               "the invoicing period stays in the settlement");
    var result = PANIOLO.validate(xml);
    assertTrue(result.isValid(),
               () -> result.messages().toString());
  }
}
