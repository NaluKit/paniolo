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
import io.github.nalukit.paniolo.validation.Severity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mustangproject.Invoice;
import org.mustangproject.Item;
import org.mustangproject.SchemedID;
import org.mustangproject.TradeParty;
import org.mustangproject.ZUGFeRD.ZUGFeRDInvoiceImporter;

import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Several identifiers of a party. {@code TradeParty.getIdentifiers} exists after Mustang 2.27.0 only
 * (Mustang pull request 1418), so {@link ListedParty} reproduces it; the tests of the import run with a
 * Mustang version that has it.
 */
class PartyIdentifiersTest {
  private static final Paniolo   PANIOLO = Paniolo.create();
  private static final String    LIST    = "TradeParty.getIdentifiers";
  private static final SchemedID LOCAL_1 = new SchemedID(null,
                                                         "ID-1");
  private static final SchemedID LOCAL_2 = new SchemedID(null,
                                                         "ID-2");
  private static final SchemedID GLN     = new SchemedID("0088",
                                                         "4000001123452");
  private static final SchemedID DUNS    = new SchemedID("0060",
                                                         "123456789");

  /**
   * A party of a newer Mustang version: the getter is on the class, not on the interface.
   */
  public static final class ListedParty
      extends TradeParty {
    private final List<SchemedID> listed;

    ListedParty(String name,
                List<SchemedID> listed) {
      super(name,
            "Musterstraße 1",
            "10115",
            "Berlin",
            "DE");
      this.listed = listed;
    }

    public List<SchemedID> getIdentifiers() {
      return listed;
    }
  }

  /**
   * A party whose list exists but cannot be read.
   */
  public static final class UnreadableParty
      extends TradeParty {
    private final RuntimeException failure;

    UnreadableParty(String name,
                    RuntimeException failure) {
      super(name,
            "Musterstraße 1",
            "10115",
            "Berlin",
            "DE");
      this.failure = failure;
    }

    public List<SchemedID> getIdentifiers() {
      throw failure;
    }
  }

  private static MustangInvoiceAdapter adapter(ProcessControl target) {
    return MustangInvoiceAdapter.builder()
                                .processControl(target)
                                .zone(ZoneId.of("Europe/Berlin"))
                                .build();
  }

  private static MustangInvoiceAdapter plain() {
    return adapter(ProcessControl.xrechnung());
  }

  private static MustangInvoiceAdapter extended() {
    return adapter(ProcessControl.facturXExtended());
  }

  private static ListedParty party(String name,
                                   SchemedID... listed) {
    return new ListedParty(name,
                           Arrays.asList(listed));
  }

  /**
   * As the import does: the old getters state the last identifier without and with scheme.
   */
  private static ListedParty imported(String name,
                                      SchemedID... listed) {
    var party = party(name,
                      listed);
    for (var identifier : listed) {
      if (identifier.getScheme() == null) {
        party.setID(identifier.getID());
      } else {
        party.addGlobalID(new SchemedID(identifier.getScheme(),
                                        identifier.getID()));
      }
    }
    return party;
  }

  private static Invoice withSeller(TradeParty seller) {
    var invoice  = mustangInvoice();
    var original = (TradeParty) invoice.getSender();
    seller.setVATID(original.getVATID());
    seller.setEmail(original.getEmail());
    seller.setContact((org.mustangproject.Contact) original.getContact());
    original.getBankDetails()
            .forEach(seller::addBankDetails);
    return invoice.setSender(seller);
  }

  private static Invoice withBuyer(ListedParty buyer) {
    buyer.setEmail("einkauf@example.org");
    return mustangInvoice().setRecipient(buyer);
  }

  /**
   * Every identifier of the party, as "id/scheme".
   */
  private static List<String> identifiers(Party party) {
    var result = new java.util.ArrayList<String>();
    if (party.identifier() != null) {
      result.add(party.identifier() + "/" + party.identifierSchemeId());
    }
    for (PartyIdentifier further : party.additionalIdentifiers()) {
      result.add(further.id() + "/" + further.schemeId());
    }
    return result;
  }

  private static List<String> losses(MustangMapping mapping) {
    return mapping.losses()
                  .stream()
                  .map(loss -> loss.getter() + "=" + loss.value())
                  .toList();
  }

  private static void refused(MustangInvoiceAdapter adapter,
                              Invoice invoice) {
    var refused = assertThrows(IllegalArgumentException.class,
                               () -> adapter.toInvoice(invoice));
    assertTrue(refused.getMessage()
                      .contains(LIST),
               refused::getMessage);
  }

  private static void validAndEqualAfterReading(io.github.nalukit.paniolo.model.Invoice invoice,
                                                InvoiceSyntax syntax) {
    byte[] xml    = PANIOLO.toBytes(invoice,
                                    syntax);
    var    result = PANIOLO.validate(xml);
    assertTrue(result.messages()
                     .stream()
                     .noneMatch(message -> message.severity() != Severity.INFO),
               result::toString);
    assertEquals(invoice,
                 PANIOLO.read(xml));
  }

  @Test
  void keepsEveryIdentifierOfTheSeller() {
    // As imported, and with the list only: the old getters are neither appended nor needed.
    for (var seller : List.of(imported("Muster GmbH",
                                       LOCAL_1,
                                       LOCAL_2,
                                       GLN,
                                       DUNS),
                              party("Muster GmbH",
                                    LOCAL_1,
                                    LOCAL_2,
                                    GLN,
                                    DUNS))) {
      var invoice = plain().toInvoice(withSeller(seller));
      assertEquals(List.of("ID-1/null",
                           "ID-2/null",
                           "4000001123452/0088",
                           "123456789/0060"),
                   identifiers(invoice.seller()));
      validAndEqualAfterReading(invoice,
                                InvoiceSyntax.CII);
      validAndEqualAfterReading(invoice,
                                InvoiceSyntax.UBL);
    }
  }

  @Test
  void keepsTheOrderAndEqualIdentifiers() {
    // UBL states identifiers with and without scheme in any order.
    var invoice = plain().toInvoice(withSeller(imported("Muster GmbH",
                                                        GLN,
                                                        LOCAL_1,
                                                        LOCAL_1)));
    assertEquals(List.of("4000001123452/0088",
                         "ID-1/null",
                         "ID-1/null"),
                 identifiers(invoice.seller()));
    // The same value without and with scheme are two identifiers of the source.
    assertEquals(List.of("4000001123452/null",
                         "4000001123452/0088"),
                 identifiers(plain().toInvoice(withSeller(imported("Muster GmbH",
                                                                   new SchemedID(null,
                                                                                 "4000001123452"),
                                                                   GLN)))
                                    .seller()));
  }

  @Test
  void usesTheOldGettersWithoutAList() {
    for (List<SchemedID> none : Arrays.asList(null,
                                              List.<SchemedID>of())) {
      var seller = new ListedParty("Muster GmbH",
                                   none);
      seller.setID("ID-2")
            .addGlobalID(DUNS);
      assertEquals(List.of("ID-2/null",
                           "123456789/0060"),
                   identifiers(plain().toInvoice(withSeller(seller))
                                      .seller()));
      assertEquals(List.of(),
                   identifiers(plain().toInvoice(withSeller(new ListedParty("Muster GmbH",
                                                                            none)))
                                      .seller()));
    }
  }

  @Test
  void reportsAListThatCannotBeRead() {
    for (var failure : List.of(new IllegalStateException("identifier list unavailable"),
                               new UnsupportedOperationException("identifier list unavailable"))) {
      // The old getters state two of possibly more identifiers: they are kept, but not as the whole.
      var seller = new UnreadableParty("Muster GmbH",
                                       failure);
      seller.setID("ID-2")
            .addGlobalID(new SchemedID("0060",
                                       "123456789"));
      var invoice = withSeller(seller);
      var mapping = plain().map(invoice);
      assertEquals(List.of("ID-2/null",
                           "123456789/0060"),
                   identifiers(mapping.invoice()
                                      .seller()));
      assertEquals(1,
                   mapping.losses()
                          .size(),
                   mapping.losses()::toString);
      var loss = mapping.losses()
                        .getFirst();
      assertEquals(LIST,
                   loss.getter());
      assertEquals("the seller Muster GmbH",
                   loss.subject());
      assertTrue(loss.reason()
                     .contains("cannot be read") && loss.reason()
                                                        .contains("identifier list unavailable"),
                 loss::reason);
      refused(plain(),
              invoice);
    }
    // Every other role, too, also without any value of the old getters.
    var failure = new IllegalStateException("identifier list unavailable");
    refused(plain(),
            mustangInvoice().setRecipient(new UnreadableParty("Kunde GmbH",
                                                              failure)));
    refused(plain(),
            mustangInvoice().setPayee(new UnreadableParty("Factoring AG",
                                                          failure)));
    refused(plain(),
            mustangInvoice().setDeliveryAddress(new UnreadableParty("Lager Nord",
                                                                    failure)));
    refused(plain(),
            mustangInvoice().setTaxRepresentative(new UnreadableParty("Steuer Vertretung GmbH",
                                                                      failure).setVATID("ATU99999999")));
  }

  @Test
  void reportsTheListIfTheOldGettersContradictIt() {
    var changedId = imported("Muster GmbH",
                             LOCAL_1,
                             LOCAL_2,
                             DUNS);
    changedId.setID("NEW");
    var mapping = plain().map(withSeller(changedId));
    assertEquals(List.of("NEW/null",
                         "123456789/0060"),
                 identifiers(mapping.invoice()
                                    .seller()));
    assertEquals(List.of(LIST + "=ID-1",
                         LIST + "=ID-2"),
                 losses(mapping));
    assertEquals("the seller Muster GmbH",
                 mapping.losses()
                        .getFirst()
                        .subject());
    refused(plain(),
            withSeller(changedId));

    // The scheme belongs to the identifier.
    var changedScheme = imported("Muster GmbH",
                                 DUNS);
    changedScheme.setGlobalIDScheme("0204");
    mapping = plain().map(withSeller(changedScheme));
    assertEquals(List.of("123456789/0204"),
                 identifiers(mapping.invoice()
                                    .seller()));
    assertEquals(List.of(LIST + "=123456789 (scheme 0060)"),
                 losses(mapping));
  }

  @Test
  void keepsSeveralIdentifiersOfTheBuyerInExtendedOnly() {
    var kept = extended().toInvoice(withBuyer(imported("Kunde GmbH",
                                                       LOCAL_1,
                                                       GLN,
                                                       DUNS)));
    assertEquals(List.of("ID-1/null",
                         "4000001123452/0088",
                         "123456789/0060"),
                 identifiers(kept.buyer()));
    byte[] xml    = PANIOLO.toBytes(kept,
                                    InvoiceSyntax.CII);
    var    result = PANIOLO.validate(xml,
                                     FacturXProfile.EXTENDED);
    assertTrue(result.isValid(),
               result::toString);
    assertEquals(kept.buyer(),
                 PANIOLO.read(xml)
                        .buyer());

    // Factur-X allows one identifier without scheme (FX-SCH-A-000163), the one of getID is kept.
    var oneLocal = extended().map(withBuyer(imported("Kunde GmbH",
                                                     LOCAL_1,
                                                     GLN,
                                                     LOCAL_2)));
    assertEquals(List.of("4000001123452/0088",
                         "ID-2/null"),
                 identifiers(oneLocal.invoice()
                                     .buyer()));
    assertEquals(List.of(LIST + "=ID-1"),
                 losses(oneLocal));

    var mapping = plain().map(withBuyer(imported("Kunde GmbH",
                                                 LOCAL_1,
                                                 LOCAL_2,
                                                 GLN)));
    assertEquals(List.of("4000001123452/0088"),
                 identifiers(mapping.invoice()
                                    .buyer()));
    // Each identifier is reported once.
    assertEquals(List.of("IZUGFeRDExportableTradeParty.getID=ID-2",
                         LIST + "=ID-1"),
                 losses(mapping));

    var listOnly = plain().map(withBuyer(party("Kunde GmbH",
                                               GLN,
                                               DUNS,
                                               LOCAL_1)));
    assertEquals(List.of("123456789/0060"),
                 identifiers(listOnly.invoice()
                                     .buyer()));
    assertEquals(List.of(LIST + "=4000001123452 (scheme 0088)",
                         LIST + "=ID-1"),
                 losses(listOnly));

    // One identifier is no loss.
    assertEquals(List.of("ID-1/null"),
                 identifiers(plain().toInvoice(withBuyer(imported("Kunde GmbH",
                                                                  LOCAL_1)))
                                    .buyer()));
  }

  @Test
  void keepsEveryIdentifierOfTheItemSeller() {
    var invoice = mustangInvoice();
    ((Item) invoice.getZFItems()[0]).setLineSeller(party("Händler GmbH",
                                                         LOCAL_1,
                                                         LOCAL_2,
                                                         GLN));
    var mapped = extended().toInvoice(invoice);
    assertEquals(List.of("ID-1/null",
                         "ID-2/null",
                         "4000001123452/0088"),
                 identifiers(mapped.lines()
                                   .getFirst()
                                   .extended()
                                   .itemSeller()));
    var result = PANIOLO.validate(PANIOLO.toBytes(mapped,
                                                  InvoiceSyntax.CII),
                                  FacturXProfile.EXTENDED);
    assertTrue(result.isValid(),
               result::toString);
  }

  @Test
  void keepsOneIdentifierOfThePayee() {
    var mapping = plain().map(mustangInvoice().setPayee(party("Factoring AG",
                                                              LOCAL_1,
                                                              GLN)));
    var payee   = mapping.invoice()
                         .payee();
    assertEquals("4000001123452",
                 payee.identifier());
    assertEquals("0088",
                 payee.identifierSchemeId());
    assertTrue(losses(mapping).contains(LIST + "=ID-1"),
               mapping.losses()::toString);

    var imported = plain().map(mustangInvoice().setPayee(imported("Factoring AG",
                                                                  LOCAL_1,
                                                                  LOCAL_2)));
    assertEquals("ID-2",
                 imported.invoice()
                         .payee()
                         .identifier());
    assertEquals(List.of(LIST + "=ID-1"),
                 losses(imported).stream()
                                 .filter(loss -> loss.startsWith(LIST))
                                 .toList());
  }

  @Test
  void keepsOneIdentifierWithSchemeOfTheShipToParty() {
    for (var shipTo : List.of(imported("Lager Nord",
                                       GLN),
                              party("Lager Nord",
                                    GLN))) {
      var invoice = plain().toInvoice(mustangInvoice().setDeliveryAddress(shipTo));
      assertEquals("4000001123452",
                   invoice.delivery()
                          .locationId());
      assertEquals("0088",
                   invoice.delivery()
                          .locationSchemeId());
      validAndEqualAfterReading(invoice,
                                InvoiceSyntax.CII);
      validAndEqualAfterReading(invoice,
                                InvoiceSyntax.UBL);
    }
    var mapping = plain().map(mustangInvoice().setDeliveryAddress(imported("Lager Nord",
                                                                           LOCAL_1,
                                                                           LOCAL_2)));
    assertEquals("ID-2",
                 mapping.invoice()
                        .delivery()
                        .locationId());
    assertNull(mapping.invoice()
                      .delivery()
                      .locationSchemeId());
    assertEquals(List.of(LIST + "=ID-1"),
                 losses(mapping));
  }

  @Test
  void reportsEveryIdentifierOfTheTaxRepresentative() {
    var listOnly = party("Steuer Vertretung GmbH",
                         LOCAL_1,
                         GLN);
    listOnly.setVATID("ATU99999999");
    assertEquals(List.of(LIST + "=4000001123452 (scheme 0088)",
                         LIST + "=ID-1"),
                 losses(plain().map(mustangInvoice().setTaxRepresentative(listOnly))));
    var imported = imported("Steuer Vertretung GmbH",
                            LOCAL_1,
                            LOCAL_2);
    imported.setVATID("ATU99999999");
    assertEquals(List.of("IZUGFeRDExportableTradeParty.getID=ID-2",
                         LIST + "=ID-1"),
                 losses(plain().map(mustangInvoice().setTaxRepresentative(imported))));
  }

  @Test
  void reportsEntriesThatAreNoPartyIdentifier() {
    // An empty element of the source has no value; a scheme alone has one that is not carried over.
    var mapping = plain().map(withSeller(party("Muster GmbH",
                                               null,
                                               new SchemedID(null,
                                                             ""),
                                               new SchemedID("0088",
                                                             null),
                                               LOCAL_1)));
    assertEquals(List.of("ID-1/null"),
                 identifiers(mapping.invoice()
                                    .seller()));
    assertEquals(List.of(LIST + "=0088"),
                 losses(mapping));

    // The scheme SEPA marks the creditor identifier (BT-90).
    var sepa = plain().map(withSeller(party("Muster GmbH",
                                            new SchemedID("SEPA",
                                                          "DE98ZZZ09999999999"),
                                            LOCAL_1)));
    assertEquals(List.of("ID-1/null"),
                 identifiers(sepa.invoice()
                                 .seller()));
    assertEquals(List.of(LIST + "=DE98ZZZ09999999999 (scheme SEPA)"),
                 losses(sepa));
  }

  @ParameterizedTest
  @EnumSource(value = InvoiceSyntax.class, names = {"CII", "UBL"})
  void keepsEveryIdentifierOfAnImportedSeller(InvoiceSyntax syntax) throws Exception {
    assumeTrue(Arrays.stream(TradeParty.class.getMethods())
                     .anyMatch(method -> method.getName()
                                               .equals("getIdentifiers")),
               "Mustang " + MustangLatestTest.version() + " has no TradeParty.getIdentifiers");
    var source = plain().toInvoice(withSeller(party("Muster GmbH",
                                                    LOCAL_1,
                                                    LOCAL_2,
                                                    GLN,
                                                    DUNS)));
    var importer = new ZUGFeRDInvoiceImporter();
    importer.fromXML(new String(PANIOLO.toBytes(source,
                                                syntax),
                                StandardCharsets.UTF_8));
    var imported = importer.extractInvoice();
    assertEquals("ID-2",
                 imported.getSender()
                         .getID());
    // Mustang reads the name of a party from cac:PartyName only, not from the legal entity.
    ((TradeParty) imported.getSender()).setName("Muster GmbH");
    ((TradeParty) imported.getRecipient()).setName("Kunde GmbH");
    var mapping = plain().map(imported);
    assertTrue(losses(mapping).stream()
                              .noneMatch(loss -> loss.startsWith(LIST) || loss.contains(".getID=") || loss.contains(".getGlobalID")),
               mapping.losses()::toString);
    assertEquals(identifiers(source.seller()),
                 identifiers(mapping.invoice()
                                    .seller()));
    // The setter does not change the list, so the two contradict each other.
    ((TradeParty) imported.getSender()).setID("NEW");
    refused(plain(),
            imported);
  }
}
