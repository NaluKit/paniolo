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
import io.github.nalukit.paniolo.model.common.DeliveryInformation;
import org.junit.jupiter.api.Test;
import org.mustangproject.Invoice;
import org.mustangproject.TradeParty;
import org.mustangproject.ZUGFeRD.ZUGFeRDInvoiceImporter;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.date;
import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

  /**
   * Mustang's UBL import creates a ship-to party for every {@code cac:Delivery}, also without values.
   */
  @Test
  void mapsImportedDeliveriesWithoutAddress() throws Exception {
    String date    = "<cbc:ActualDeliveryDate>2026-10-26</cbc:ActualDeliveryDate>";
    String address = "<cac:DeliveryLocation><cac:Address><cac:Country><cbc:IdentificationCode>DE</cbc:IdentificationCode></cac:Country></cac:Address></cac:DeliveryLocation>";
    String party   = "<cac:DeliveryParty><cac:PartyName><cbc:Name>Lager Nord</cbc:Name></cac:PartyName></cac:DeliveryParty>";
    for (var content : List.of(date,
                               date + party,
                               party,
                               date + address)) {
      String xml     = ubl(content);
      var    mapping = adapter.map(imported(xml));
      assertEquals(PANIOLO.read(xml.getBytes(StandardCharsets.UTF_8))
                          .delivery(),
                   mapping.invoice()
                          .delivery(),
                   content);
      assertTrue(mapping.losses()
                        .stream()
                        .noneMatch(loss -> String.valueOf(loss.subject())
                                                 .contains("ship-to")),
                 mapping.losses()::toString);
    }
  }

  @Test
  void mapsAnEmptyShipToPartyAsNone() {
    Invoice mustang = mustangInvoice().setDeliveryDate(null)
                                      .setDeliveryAddress(new TradeParty());
    assertNull(adapter.toInvoice(mustang)
                      .delivery());
  }

  @Test
  void mapsAShipToPartyWithALocationIdentifierOnly() {
    var shipTo = new TradeParty();
    shipTo.setID("4000001000005");
    Invoice mustang = mustangInvoice().setDeliveryDate(null)
                                      .setDeliveryAddress(shipTo);
    assertEquals(DeliveryInformation.create()
                                    .locationId("4000001000005")
                                    .build(),
                 adapter.toInvoice(mustang)
                        .delivery());
  }

  /**
   * Every address needs a country: the other values are reported, for both ways to state them.
   */
  @Test
  void reportsAnAddressWithoutCountry() {
    var shipTo = new TradeParty();
    shipTo.setStreet("Hafenstraße 1");
    shipTo.setZIP("20457");
    shipTo.setLocation("Hamburg");
    for (var mustang : List.of(mustangInvoice().setDeliveryAddress(shipTo),
                               mustangInvoice().setShipToStreet("Hafenstraße 1")
                                               .setShipToZIP("20457")
                                               .setShipToLocation("Hamburg"))) {
      mustang.setDeliveryDate(null);
      var mapping = adapter.map(mustang);
      assertNull(mapping.invoice()
                        .delivery());
      assertEquals(List.of("Hafenstraße 1",
                           "20457",
                           "Hamburg"),
                   mapping.losses()
                          .stream()
                          .map(MappingLoss::value)
                          .toList());
      assertThrows(IllegalArgumentException.class,
                   () -> adapter.toInvoice(mustang));
    }
  }

  /**
   * The invoice as UBL with the given content of {@code cac:Delivery}.
   */
  private String ubl(String delivery) {
    String xml = new String(PANIOLO.toBytes(adapter.toInvoice(mustangInvoice()),
                                            InvoiceSyntax.UBL),
                            StandardCharsets.UTF_8);
    String result = xml.replaceFirst("(?s)<cac:Delivery>.*</cac:Delivery>",
                                     "<cac:Delivery>" + delivery + "</cac:Delivery>");
    assertNotEquals(xml,
                    result);
    return result;
  }

  private static Invoice imported(String xml) throws Exception {
    var importer = new ZUGFeRDInvoiceImporter();
    importer.fromXML(xml);
    var imported = importer.extractInvoice();
    // Mustang reads the name of a party from cac:PartyName only, not from the legal entity.
    imported.getSender()
            .setName("Muster GmbH");
    imported.getRecipient()
            .setName("Kunde GmbH");
    return imported;
  }
}
