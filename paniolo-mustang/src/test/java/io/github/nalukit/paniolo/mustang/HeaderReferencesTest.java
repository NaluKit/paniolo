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
import io.github.nalukit.paniolo.model.common.References;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mustangproject.FileAttachment;
import org.mustangproject.Invoice;
import org.mustangproject.ReferencedDocument;
import org.mustangproject.ZUGFeRD.IReferencedDocument;
import org.mustangproject.ZUGFeRD.Profiles;
import org.mustangproject.ZUGFeRD.ZUGFeRD2PullProvider;
import org.mustangproject.ZUGFeRD.ZUGFeRDInvoiceImporter;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.date;
import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The references of the invoice to other documents of which the model keeps the ID only (BT-12, BT-13,
 * BT-14, BT-16, BT-17) or the ID and its scheme (BT-18): every other value is reported as loss, and what
 * Mustang's setters and its import always set is not. {@link ReceivingAdviceTest} checks BT-15.
 */
class HeaderReferencesTest {
  private static final Paniolo              PANIOLO  = Paniolo.create();
  private static final String               ID       = "REF-4711";
  private static final List<ProcessControl> PROFILES = List.of(ProcessControl.en16931(),
                                                               ProcessControl.xrechnung(),
                                                               ProcessControl.facturXExtended(),
                                                               ProcessControl.facturXExtendedCtcFr("B1"));

  enum Reference {
    PURCHASE_ORDER("getBuyerOrderReferencedDocument",
                   "the purchase order reference",
                   null,
                   Invoice::setBuyerOrderReferencedDocument,
                   References::purchaseOrderReference),
    SALES_ORDER("getSellerOrderReferencedDocument",
                "the sales order reference",
                null,
                Invoice::setSellerOrderReferencedDocument,
                References::salesOrderReference),
    CONTRACT("getContractReferencedDocument",
             "the contract reference",
             null,
             Invoice::setContractReferencedDocument,
             References::contractReference),
    DESPATCH_ADVICE("getDespatchAdviceReferencedDocument",
                    "the despatch advice reference",
                    null,
                    Invoice::setDespatchAdviceReferencedDocument,
                    References::despatchAdviceReference),
    TENDER("getTenderReferencedDocument",
           "the tender or lot reference",
           "50",
           Invoice::setTenderReferencedDocument,
           References::tenderOrLotReference),
    INVOICED_OBJECT("getObjectIdentifierReferencedDocument",
                    "the invoiced object reference",
                    "130",
                    Invoice::setObjectIdentifierReferencedDocument,
                    References::invoicedObjectId);

    private final String                                  getter;
    private final String                                  subject;
    /** The type code that Mustang's setter always sets, or null. */
    private final String                                  typeCode;
    private final BiConsumer<Invoice, ReferencedDocument> setter;
    private final Function<References, String>            mapped;

    Reference(String getter,
              String subject,
              String typeCode,
              BiConsumer<Invoice, ReferencedDocument> setter,
              Function<References, String> mapped) {
      this.getter   = "IExportableTransaction." + getter;
      this.subject  = subject;
      this.typeCode = typeCode;
      this.setter   = setter;
      this.mapped   = mapped;
    }

    private Invoice invoice(ReferencedDocument document) {
      var invoice = mustangInvoice();
      setter.accept(invoice,
                    document);
      return invoice;
    }

    private String id(io.github.nalukit.paniolo.model.Invoice invoice) {
      return invoice.references() == null ?
             null :
             mapped.apply(invoice.references());
    }

    /** The losses of this getter; the purchase order has a second, deprecated getter for its date. */
    private List<MappingLoss> losses(MustangMapping mapping) {
      return mapping.losses()
                    .stream()
                    .filter(loss -> loss.getter()
                                        .equals(getter))
                    .toList();
    }

    private void assertRefused(MustangInvoiceAdapter adapter,
                               Invoice invoice) {
      var refused = assertThrows(IllegalArgumentException.class,
                                 () -> adapter.toInvoice(invoice));
      assertTrue(refused.getMessage()
                        .contains(getter),
                 refused::getMessage);
    }
  }

  private static MustangInvoiceAdapter adapter(ProcessControl target) {
    return MustangInvoiceAdapter.builder()
                                .processControl(target)
                                .zone(ZoneId.of("Europe/Berlin"))
                                .build();
  }

  private static Date day() {
    return date(2026,
                11,
                15);
  }

  private static Invoice imported(byte[] xml) throws Exception {
    var importer = new ZUGFeRDInvoiceImporter();
    importer.fromXML(new String(xml,
                                StandardCharsets.UTF_8));
    var imported = importer.extractInvoice();
    // Mustang reads the name of a party in UBL from cac:PartyName only, not from the legal entity.
    imported.getSender()
            .setName("Muster GmbH");
    imported.getRecipient()
            .setName("Kunde GmbH");
    return imported;
  }

  @ParameterizedTest
  @EnumSource
  void keepsTheIdWithoutLoss(Reference reference) {
    for (var target : PROFILES) {
      var source  = reference.invoice(new ReferencedDocument(ID));
      var mapping = adapter(target).map(source);
      assertEquals(List.of(),
                   mapping.losses());
      assertEquals(ID,
                   reference.id(adapter(target).toInvoice(source)));
    }
  }

  @ParameterizedTest
  @EnumSource
  void reportsTheDate(Reference reference) {
    for (var target : PROFILES) {
      var source  = reference.invoice(new ReferencedDocument(ID,
                                                             day()));
      var mapping = adapter(target).map(source);
      var losses  = reference.losses(mapping);
      assertEquals(ID,
                   reference.id(mapping.invoice()));
      assertEquals(1,
                   losses.size(),
                   mapping.losses()::toString);
      assertEquals(LocalDate.of(2026,
                                11,
                                15),
                   losses.getFirst()
                         .value());
      assertEquals(reference.subject + " " + ID,
                   losses.getFirst()
                         .subject());
      reference.assertRefused(adapter(target),
                              source);
    }
  }

  @ParameterizedTest
  @EnumSource
  void reportsEveryOtherValue(Reference reference) {
    var     attachment = new FileAttachment("document.pdf",
                                            "application/pdf",
                                            "Data",
                                            new byte[] {1});
    boolean scheme     = reference == Reference.INVOICED_OBJECT;
    for (var target : PROFILES) {
      var source  = reference.invoice(new ReferencedDocument(ID).setLineID("7")
                                                                .setTypeCode("632")
                                                                .setName("Dokument")
                                                                .setReferenceTypeCode("ALO")
                                                                .setUriID("https://example.org/document")
                                                                .setAttachmentBinaryObject(attachment));
      var mapping = adapter(target).map(source);
      var values  = new ArrayList<Object>(List.of("7",
                                                  "632",
                                                  "Dokument",
                                                  "ALO",
                                                  "https://example.org/document",
                                                  attachment));
      if (reference.typeCode != null) {
        // Mustang's setter replaces it.
        values.remove("632");
      }
      if (scheme) {
        values.remove("ALO");
        assertEquals("ALO",
                     mapping.invoice()
                            .references()
                            .invoicedObjectSchemeId());
      }
      assertEquals(values,
                   reference.losses(mapping)
                            .stream()
                            .map(MappingLoss::value)
                            .toList());
      assertEquals(values.size(),
                   mapping.losses()
                          .size(),
                   mapping.losses()::toString);
      assertTrue(mapping.losses()
                        .stream()
                        .allMatch(loss -> loss.subject()
                                              .equals(reference.subject + " " + ID)),
                 mapping.losses()::toString);
      reference.assertRefused(adapter(target),
                              source);
    }
  }

  /**
   * A document without ID gives no reference, but its values are not dropped silently.
   */
  @ParameterizedTest
  @EnumSource
  void reportsTheValuesOfADocumentWithoutId(Reference reference) {
    var adapter = adapter(ProcessControl.en16931());
    for (String id : new String[] {null, " "}) {
      var empty = adapter.map(reference.invoice(new ReferencedDocument().setIssuerAssignedID(id)));
      assertNull(reference.id(empty.invoice()));
      assertEquals(List.of(),
                   empty.losses());

      var source  = reference.invoice(new ReferencedDocument().setIssuerAssignedID(id)
                                                              .setReferenceTypeCode("ALO")
                                                              .setFormattedIssueDateTime(day()));
      var mapping = adapter.map(source);
      assertNull(reference.id(mapping.invoice()));
      assertEquals(List.of(LocalDate.of(2026,
                                        11,
                                        15),
                           "ALO"),
                   reference.losses(mapping)
                            .stream()
                            .map(MappingLoss::value)
                            .toList());
      assertEquals(reference.subject + " without ID",
                   reference.losses(mapping)
                            .getFirst()
                            .subject());
      reference.assertRefused(adapter,
                              source);
    }
  }

  /**
   * The type codes 50 and 130 follow from the business term; any other code of an application's own invoice
   * is a loss. Mustang's setters replace it, so the getters state it here.
   */
  @Test
  void reportsAnotherTypeCodeOfTenderAndInvoicedObject() {
    var adapter = adapter(ProcessControl.en16931());
    for (String typeCode : new String[] {null, "", "50", "130", "916"}) {
      var source = new Invoice() {
        @Override
        public IReferencedDocument getTenderReferencedDocument() {
          return new ReferencedDocument("TENDER-1",
                                        typeCode,
                                        null);
        }

        @Override
        public IReferencedDocument getObjectIdentifierReferencedDocument() {
          return new ReferencedDocument("OBJECT-1",
                                        typeCode,
                                        "ALO");
        }
      };
      var mapping = adapter.map(ReceivingAdviceTest.fill(source));
      assertEquals("TENDER-1",
                   Reference.TENDER.id(mapping.invoice()));
      assertEquals("OBJECT-1",
                   Reference.INVOICED_OBJECT.id(mapping.invoice()));
      for (var reference : List.of(Reference.TENDER,
                                   Reference.INVOICED_OBJECT)) {
        assertEquals(typeCode == null || typeCode.isEmpty() || typeCode.equals(reference.typeCode) ?
                     List.of() :
                     List.of(typeCode),
                     reference.losses(mapping)
                              .stream()
                              .map(MappingLoss::value)
                              .toList());
      }
    }
  }

  /**
   * The deprecated getter of the despatch advice ID, if the document does not state the same.
   */
  @Test
  void keepsTheDeprecatedDespatchAdviceId() {
    var adapter = adapter(ProcessControl.en16931());
    for (var document : new ReferencedDocument[] {null, new ReferencedDocument()}) {
      var mapping = adapter.map(despatch(document));
      assertEquals(List.of(),
                   mapping.losses());
      assertEquals("LEGACY-1",
                   Reference.DESPATCH_ADVICE.id(mapping.invoice()));
    }
    var source  = despatch(new ReferencedDocument(ID));
    var mapping = adapter.map(source);
    assertEquals(ID,
                 Reference.DESPATCH_ADVICE.id(mapping.invoice()));
    assertEquals(List.of("LEGACY-1"),
                 mapping.losses()
                        .stream()
                        .map(MappingLoss::value)
                        .toList());
    assertEquals("IExportableTransaction.getDespatchAdviceReferencedDocumentID",
                 mapping.losses()
                        .getFirst()
                        .getter());
  }

  private static Invoice despatch(ReferencedDocument document) {
    return ReceivingAdviceTest.fill(new Invoice() {
      @Override
      public ReferencedDocument getDespatchAdviceReferencedDocument() {
        return document;
      }

      @Override
      public String getDespatchAdviceReferencedDocumentID() {
        return "LEGACY-1";
      }
    });
  }

  /**
   * Invoices that Mustang itself imports are not refused, whatever its import sets besides the ID, e.g. the
   * type codes 50 and 130.
   */
  @Test
  void acceptsTheImportedReferences() throws Exception {
    for (var target : List.of(ProcessControl.en16931(),
                              ProcessControl.xrechnung(),
                              ProcessControl.facturXExtended())) {
      var source = mustangInvoice();
      for (var reference : Reference.values()) {
        reference.setter.accept(source,
                                new ReferencedDocument(reference.name()));
      }
      source.setObjectIdentifierReferencedDocument(Reference.INVOICED_OBJECT.name(),
                                                   "ALO");
      var adapter = adapter(target);
      var written = adapter.toInvoice(source);
      for (var syntax : target.isExtended() ?
                        List.of(InvoiceSyntax.CII) :
                        List.of(InvoiceSyntax.CII,
                                InvoiceSyntax.UBL)) {
        var mapped = adapter.toInvoice(imported(PANIOLO.toBytes(written,
                                                                syntax)));
        for (var reference : Reference.values()) {
          // Mustang 2.27.0 does not read the contract (BT-12) and the invoiced object (BT-18) from UBL.
          if (syntax == InvoiceSyntax.CII || reference != Reference.CONTRACT && reference != Reference.INVOICED_OBJECT) {
            assertEquals(reference.name(),
                         reference.id(mapped),
                         syntax::toString);
          }
        }
        if (syntax == InvoiceSyntax.CII) {
          assertEquals("ALO",
                       mapped.references()
                             .invoicedObjectSchemeId());
        }
      }
    }
  }

  /**
   * EXTENDED states dates of references, which Mustang writes and reads, and the model does not keep.
   */
  @ParameterizedTest
  @EnumSource
  void reportsTheImportedDate(Reference reference) throws Exception {
    var export = new ZUGFeRD2PullProvider();
    export.setProfile(Profiles.getByName("EXTENDED"));
    export.generateXML(reference.invoice(new ReferencedDocument(ID,
                                                                day())));
    var source  = imported(export.getXML());
    var mapping = adapter(ProcessControl.facturXExtended()).map(source);
    assertEquals(ID,
                 reference.id(mapping.invoice()));
    assertEquals(List.of(LocalDate.of(2026,
                                      11,
                                      15)),
                 reference.losses(mapping)
                          .stream()
                          .map(MappingLoss::value)
                          .toList());
    reference.assertRefused(adapter(ProcessControl.facturXExtended()),
                            source);
  }
}
