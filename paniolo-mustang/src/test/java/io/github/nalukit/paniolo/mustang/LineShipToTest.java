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
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.common.Party;
import io.github.nalukit.paniolo.model.common.PartyIdentifier;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mustangproject.Invoice;
import org.mustangproject.Item;
import org.mustangproject.Product;
import org.mustangproject.SchemedID;
import org.mustangproject.TradeParty;
import org.mustangproject.ZUGFeRD.ZUGFeRDInvoiceImporter;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The ship-to party of a line. {@code IZUGFeRDExportableItem.getLineShipTo} exists after Mustang 2.27.0
 * only (Mustang pull request 1385), so {@link ShippedItem} reproduces it; the test of the import runs with
 * a Mustang version that has it.
 */
class LineShipToTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  GETTER  = "IZUGFeRDExportableItem.getLineShipTo";
  private static final String  PARTY   = "IZUGFeRDExportableTradeParty.";
  private static final int     LINES   = 75;

  /**
   * An item of a newer Mustang version. Without @Override: Mustang 2.27.0 does not have the getter.
   */
  public static final class ShippedItem
      extends Item {
    private final TradeParty shipTo;

    ShippedItem(int position,
                TradeParty shipTo) {
      super(new Product("Artikel " + position,
                        null,
                        "H87",
                        new BigDecimal("19")),
            new BigDecimal("10.00"),
            BigDecimal.ONE);
      this.shipTo = shipTo;
    }

    public TradeParty getLineShipTo() {
      return shipTo;
    }
  }

  static List<ProcessControl> extendedProfiles() {
    return List.of(ProcessControl.facturXExtended(),
                   ProcessControl.facturXExtendedCtcFr("B1"));
  }

  private static MustangInvoiceAdapter adapter(ProcessControl target) {
    return MustangInvoiceAdapter.builder()
                                .processControl(target)
                                .zone(ZoneId.of("Europe/Berlin"))
                                .build();
  }

  private static MustangInvoiceAdapter extended() {
    return adapter(ProcessControl.facturXExtended());
  }

  /**
   * An invoice with a ship-to party without identifier, and one line for each of the parties.
   */
  private static Invoice invoice(TradeParty... shipTo) {
    var invoice = mustangInvoice();
    invoice.setDeliveryAddress(new TradeParty("Zentrallager",
                                              "Lagerweg 9",
                                              "22113",
                                              "Hamburg",
                                              "DE"));
    invoice.setZFItems(new java.util.ArrayList<>());
    for (int i = 0; i < shipTo.length; i++) {
      invoice.addItem(new ShippedItem(i + 1,
                                      shipTo[i]));
    }
    return invoice;
  }

  /**
   * A party per line: an identifier only, a name and an address, or none.
   */
  private static TradeParty[] mixed() {
    var parties = new TradeParty[LINES];
    for (int i = 0; i < LINES; i++) {
      parties[i] = switch (i % 3) {
        case 0 -> new TradeParty().setID("SHIP-" + i);
        case 1 -> new TradeParty("Filiale " + i,
                                 "Marktplatz " + i,
                                 "20095",
                                 "Hamburg",
                                 "DE").setID("SHIP-" + i);
        default -> null;
      };
    }
    return parties;
  }

  private static void assertMixed(io.github.nalukit.paniolo.model.Invoice invoice) {
    assertEquals(LINES,
                 invoice.lines()
                        .size());
    for (int i = 0; i < LINES; i++) {
      var    extension = invoice.lines()
                                .get(i)
                                .extended();
      Party  shipTo    = extension == null ?
                         null :
                         extension.shipTo();
      String line      = "line " + (i + 1);
      if (i % 3 == 2) {
        assertNull(shipTo,
                   line);
        continue;
      }
      assertEquals("SHIP-" + i,
                   shipTo.identifier(),
                   line);
      if (i % 3 == 0) {
        assertNull(shipTo.name(),
                   line);
        assertNull(shipTo.address(),
                   line);
      } else {
        assertEquals("Filiale " + i,
                     shipTo.name(),
                     line);
        assertEquals("Marktplatz " + i,
                     shipTo.address()
                           .street(),
                     line);
      }
    }
    // The ship-to party of the invoice takes nothing from the lines.
    assertEquals("Zentrallager",
                 invoice.delivery()
                        .partyName());
    assertNull(invoice.delivery()
                      .locationId());
  }

  private static Party shipTo(MustangMapping mapping) {
    var extension = mapping.invoice()
                           .lines()
                           .getFirst()
                           .extended();
    return extension == null ?
           null :
           extension.shipTo();
  }

  private static List<String> losses(MustangMapping mapping) {
    return mapping.losses()
                  .stream()
                  .map(loss -> loss.getter() + "=" + loss.value())
                  .toList();
  }

  @ParameterizedTest
  @MethodSource("extendedProfiles")
  void keepsTheShipToPartyOfEachLine(ProcessControl target) {
    var mapped = adapter(target).toInvoice(invoice(mixed()));
    assertMixed(mapped);
    assertEquals(mapped,
                 PANIOLO.read(PANIOLO.toBytes(mapped,
                                              InvoiceSyntax.CII)));
  }

  @Test
  void writesAValidExtendedInvoice() {
    var result = PANIOLO.validate(PANIOLO.toBytes(extended().toInvoice(invoice(mixed())),
                                                  InvoiceSyntax.CII),
                                  FacturXProfile.EXTENDED);
    assertTrue(result.isValid(),
               result::toString);
  }

  @Test
  void reportsTheShipToPartyOutsideExtended() {
    var party = new TradeParty().setID("SHIP-1");
    for (var target : List.of(ProcessControl.xrechnung(),
                              ProcessControl.en16931())) {
      var source  = invoice(null,
                            party);
      var mapping = adapter(target).map(source);
      assertEquals(1,
                   mapping.losses()
                          .size(),
                   mapping.losses()::toString);
      var loss = mapping.losses()
                        .getFirst();
      assertEquals(GETTER,
                   loss.getter());
      assertEquals("the ship-to party of line 2",
                   loss.subject());
      assertSame(party,
                 loss.value());
      var refused = assertThrows(IllegalArgumentException.class,
                                 () -> adapter(target).toInvoice(source));
      assertTrue(refused.getMessage()
                        .contains(GETTER),
                 refused::getMessage);
      // Without a party there is nothing to report.
      assertTrue(adapter(target).map(invoice((TradeParty) null))
                                .isLossless());
    }
  }

  @Test
  void keepsAPartialPartyWithoutInventingValues() {
    var name = extended().map(invoice(new TradeParty().setName("Baustelle Nord")));
    assertTrue(name.isLossless(),
               name.losses()::toString);
    assertEquals("Baustelle Nord",
                 shipTo(name).name());
    assertNull(shipTo(name).address());
    assertNull(shipTo(name).identifier());

    // Every party but the seller may have several identifiers in EXTENDED.
    var both = extended().map(invoice(new TradeParty().setID("SHIP-1")
                                                      .addGlobalID(new SchemedID("0088",
                                                                                 "4000001123452"))));
    assertTrue(both.isLossless(),
               both.losses()::toString);
    assertEquals("SHIP-1",
                 shipTo(both).identifier());
    assertEquals(List.of(new PartyIdentifier("4000001123452",
                                             "0088")),
                 shipTo(both).additionalIdentifiers());

    // An address needs a country: its values are reported, the party is kept.
    var address = extended().map(invoice(new TradeParty().setID("SHIP-1")
                                                         .setLocation("Hamburg")));
    assertEquals("SHIP-1",
                 shipTo(address).identifier());
    assertNull(shipTo(address).address());
    assertEquals(List.of(PARTY + "getLocation=Hamburg"),
                 losses(address));
    assertEquals("the address of the ship-to party of line 1",
                 address.losses()
                        .getFirst()
                        .subject());
  }

  @Test
  void reportsAPartyWithNeitherNameNorIdentifier() {
    var mapping = extended().map(invoice(new TradeParty().setLocation("Hamburg")
                                                         .setCountry("DE")));
    assertNull(shipTo(mapping));
    assertEquals(List.of(PARTY + "getLocation=Hamburg",
                         PARTY + "getCountry=DE"),
                 losses(mapping));
    // An empty party states nothing.
    var empty = extended().map(invoice(new TradeParty()));
    assertNull(shipTo(empty));
    assertTrue(empty.isLossless(),
               empty.losses()::toString);
  }

  @ParameterizedTest
  @MethodSource("extendedProfiles")
  void keepsTheShipToPartyOfEachImportedLine(ProcessControl target) throws Exception {
    assumeTrue(Arrays.stream(Item.class.getMethods())
                     .anyMatch(method -> method.getName()
                                               .equals("getLineShipTo")),
               "Mustang " + MustangLatestTest.version() + " has no Item.getLineShipTo");
    var source   = adapter(target).toInvoice(invoice(mixed()));
    var importer = new ZUGFeRDInvoiceImporter();
    importer.fromXML(new String(PANIOLO.toBytes(source,
                                                InvoiceSyntax.CII),
                                StandardCharsets.UTF_8));
    var mapped = adapter(target).toInvoice(importer.extractInvoice());
    assertMixed(mapped);
    // Mustang states the net amount of each line, which reading leaves out if it is the calculated one.
    assertMixed(PANIOLO.read(PANIOLO.toBytes(mapped,
                                             InvoiceSyntax.CII)));
  }
}
