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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mustangproject.FileAttachment;
import org.mustangproject.Invoice;
import org.mustangproject.ReferencedDocument;
import org.mustangproject.TradeParty;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableItem;
import org.mustangproject.ZUGFeRD.ZUGFeRDInvoiceImporter;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.date;
import static io.github.nalukit.paniolo.mustang.MustangInvoiceAdapterTest.mustangInvoice;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The receiving advice reference (BT-15). {@code getReceivingAdviceReferencedDocument} does not exist in
 * Mustang 2.27.0 (Mustang pull request 1424), so {@link ReceivedInvoice} reproduces it; the test of the
 * import runs with a Mustang version that has it.
 */
class ReceivingAdviceTest {
  private static final Paniolo PANIOLO   = Paniolo.create();
  private static final String  GETTER    = "IExportableTransaction.getReceivingAdviceReferencedDocument";
  private static final String  REFERENCE = "RAR123456789";

  /**
   * An invoice of a newer Mustang version. Without @Override: Mustang 2.27.0 does not have the getter.
   */
  public static final class ReceivedInvoice
      extends Invoice {
    private ReferencedDocument receivingAdvice;
    private RuntimeException   failure;

    public ReferencedDocument getReceivingAdviceReferencedDocument() {
      if (failure != null) {
        throw failure;
      }
      return receivingAdvice;
    }
  }

  /**
   * The getter with another type than the adapter expects.
   */
  public static final class TextInvoice
      extends Invoice {
    public String getReceivingAdviceReferencedDocument() {
      return REFERENCE;
    }
  }

  static List<ProcessControl> profiles() {
    return List.of(ProcessControl.en16931(),
                   ProcessControl.xrechnung(),
                   ProcessControl.facturXExtended(),
                   ProcessControl.facturXExtendedCtcFr("B1"));
  }

  private static MustangInvoiceAdapter adapter(ProcessControl target) {
    return MustangInvoiceAdapter.builder()
                                .processControl(target)
                                .zone(ZoneId.of("Europe/Berlin"))
                                .build();
  }

  static <T extends Invoice> T fill(T invoice) {
    var source = mustangInvoice();
    invoice.setNumber(source.getNumber())
           .setIssueDate(source.getIssueDate())
           .setDueDate(source.getDueDate())
           .setDeliveryDate(source.getDeliveryDate())
           .setReferenceNumber(source.getReferenceNumber())
           .setSender((TradeParty) source.getSender())
           .setRecipient((TradeParty) source.getRecipient());
    for (IZUGFeRDExportableItem item : source.getZFItems()) {
      invoice.addItem(item);
    }
    return invoice;
  }

  private static ReceivedInvoice invoice(ReferencedDocument receivingAdvice) {
    var invoice = fill(new ReceivedInvoice());
    invoice.receivingAdvice = receivingAdvice;
    return invoice;
  }

  private static String reference(io.github.nalukit.paniolo.model.Invoice invoice) {
    return invoice.references() == null ?
           null :
           invoice.references()
                  .receivingAdviceReference();
  }

  private static void assertRefused(Invoice invoice) {
    var refused = assertThrows(IllegalArgumentException.class,
                               () -> adapter(ProcessControl.en16931()).toInvoice(invoice));
    assertTrue(refused.getMessage()
                      .contains(GETTER),
               refused::getMessage);
  }

  @ParameterizedTest
  @MethodSource("profiles")
  void keepsTheReceivingAdviceReference(ProcessControl target) {
    for (String type : List.of("380",
                               "381")) {
      var source = invoice(new ReferencedDocument(REFERENCE));
      source.setDocumentCode(type);
      source.setDespatchAdviceReferencedDocument(new ReferencedDocument("DESADV-4711"));
      var mapped = adapter(target).toInvoice(source);
      assertEquals(REFERENCE,
                   reference(mapped));
      assertEquals("DESADV-4711",
                   mapped.references()
                         .despatchAdviceReference());
      // The reference of the invoice is not one of its lines.
      assertTrue(mapped.lines()
                       .stream()
                       .allMatch(line -> line.extended() == null || line.extended()
                                                                        .receivingAdviceReference() == null));
      for (var syntax : target.isExtended() ?
                        List.of(InvoiceSyntax.CII) :
                        List.of(InvoiceSyntax.CII,
                                InvoiceSyntax.UBL)) {
        byte[] xml    = PANIOLO.toBytes(mapped,
                                        syntax);
        var    result = PANIOLO.validate(xml);
        assertTrue(result.isValid(),
                   () -> type + " " + syntax + ": " + result);
        assertEquals(mapped,
                     PANIOLO.read(xml));
      }
    }
  }

  /**
   * BASIC has no BT-15: the writer refuses the invoice instead of dropping the reference.
   */
  @Test
  void isNotDroppedInAProfileWithoutTheReference() {
    var mapped  = adapter(ProcessControl.facturXBasic()).toInvoice(invoice(new ReferencedDocument(REFERENCE)));
    assertEquals(REFERENCE,
                 reference(mapped));
    var refused = assertThrows(IllegalArgumentException.class,
                               () -> PANIOLO.toXml(mapped,
                                                   InvoiceSyntax.CII));
    assertTrue(refused.getMessage()
                      .contains("receiving advice reference (BT-15)"),
               refused::getMessage);
  }

  @Test
  void inventsNoReference() {
    for (var document : Arrays.asList(null,
                                      new ReferencedDocument(),
                                      new ReferencedDocument(" "))) {
      var mapped = adapter(ProcessControl.en16931()).toInvoice(invoice(document));
      assertNull(reference(mapped));
      for (var syntax : List.of(InvoiceSyntax.CII,
                                InvoiceSyntax.UBL)) {
        String xml = PANIOLO.toXml(mapped,
                                   syntax);
        assertFalse(xml.contains("ReceivingAdviceReferencedDocument") || xml.contains("ReceiptDocumentReference"),
                    xml);
      }
    }
    // The same invoice without the getter.
    assertEquals(adapter(ProcessControl.en16931()).toInvoice(fill(new Invoice())),
                 adapter(ProcessControl.en16931()).toInvoice(invoice(null)));
  }

  /**
   * The model has the ID only, so that every other value is a loss, in every profile.
   */
  @ParameterizedTest
  @MethodSource("profiles")
  void reportsWhatTheModelDoesNotKeep(ProcessControl target) {
    var attachment = new FileAttachment("advice.pdf",
                                        "application/pdf",
                                        "Data",
                                        new byte[] {1});
    var document   = new ReferencedDocument(REFERENCE,
                                            date(2026,
                                                 11,
                                                 15)).setLineID("7")
                                                     .setTypeCode("632")
                                                     .setName("Wareneingang")
                                                     .setReferenceTypeCode("ALO")
                                                     .setUriID("https://example.org/advice")
                                                     .setAttachmentBinaryObject(attachment);
    var mapping    = adapter(target).map(invoice(document));
    assertEquals(REFERENCE,
                 reference(mapping.invoice()));
    assertEquals(List.of(LocalDate.of(2026,
                                      11,
                                      15),
                         "7",
                         "632",
                         "Wareneingang",
                         "ALO",
                         "https://example.org/advice",
                         attachment),
                 mapping.losses()
                        .stream()
                        .map(MappingLoss::value)
                        .toList());
    assertTrue(mapping.losses()
                      .stream()
                      .allMatch(loss -> loss.getter()
                                            .equals(GETTER) && loss.subject()
                                                                   .equals("the receiving advice reference " + REFERENCE)),
               mapping.losses()::toString);
    assertRefused(invoice(document));
  }

  @Test
  void reportsTheDateOfAReferenceWithoutId() {
    var source  = invoice(new ReferencedDocument().setFormattedIssueDateTime(date(2026,
                                                                                  11,
                                                                                  15)));
    var mapping = adapter(ProcessControl.en16931()).map(source);
    assertNull(reference(mapping.invoice()));
    assertEquals(1,
                 mapping.losses()
                        .size(),
                 mapping.losses()::toString);
    assertRefused(source);
  }

  @Test
  void reportsAGetterThatCannotBeRead() {
    var failing = invoice(null);
    failing.failure = new IllegalStateException("not available");
    for (var source : List.of(failing,
                              fill(new TextInvoice()))) {
      var mapping = adapter(ProcessControl.en16931()).map(source);
      assertNull(reference(mapping.invoice()));
      assertEquals(List.of(GETTER),
                   mapping.losses()
                          .stream()
                          .map(MappingLoss::getter)
                          .toList());
      assertTrue(mapping.losses()
                        .getFirst()
                        .reason()
                        .contains(source == failing ?
                                  "cannot be read" :
                                  "expects IReferencedDocument"),
                 mapping.losses()::toString);
      assertRefused(source);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"380", "381"})
  void keepsTheImportedReference(String type) throws Exception {
    assumeTrue(Arrays.stream(Invoice.class.getMethods())
                     .anyMatch(method -> method.getName()
                                               .equals("getReceivingAdviceReferencedDocument")),
               "Mustang " + MustangLatestTest.version() + " has no Invoice.getReceivingAdviceReferencedDocument");
    var source = invoice(new ReferencedDocument(REFERENCE));
    source.setDocumentCode(type);
    var adapter = adapter(ProcessControl.en16931());
    var written = adapter.toInvoice(source);
    for (var syntax : List.of(InvoiceSyntax.CII,
                              InvoiceSyntax.UBL)) {
      var importer = new ZUGFeRDInvoiceImporter();
      importer.fromXML(new String(PANIOLO.toBytes(written,
                                                  syntax),
                                  StandardCharsets.UTF_8));
      var mapped = adapter.toInvoice(importer.extractInvoice());
      for (var target : List.of(InvoiceSyntax.CII,
                                InvoiceSyntax.UBL)) {
        byte[] xml    = PANIOLO.toBytes(mapped,
                                        target);
        var    result = PANIOLO.validate(xml);
        assertTrue(result.isValid(),
                   () -> syntax + " to " + target + ": " + result);
        assertEquals(REFERENCE,
                     reference(PANIOLO.read(xml)));
      }
    }
  }
}
