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
package io.github.nalukit.paniolo.pdflayout;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.PdfLayout;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.xml.ubl.UblInvoiceWriter;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every credit note and debit note type code has its own title and number label in each language, so it
 * is never shown as an invoice.
 */
class CreditNoteLabelsTest {

  /**
   * The type codes of the UBL CreditNote document. Code 81 is also valid in the Invoice document, but
   * is a credit note by its meaning.
   */
  private static final String[] CREDIT_NOTES = {"81", "83", "261", "262", "296", "308", "381", "396", "420", "458", "502", "503", "532"};

  private static String text(byte[] pdf)
      throws IOException {
    try (var document = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(document)
                                  .replace('\u00a0', ' ')
                                  .replace('\u202f', ' ');
    }
  }

  @Test
  void coversEveryCreditNoteCodeOfTheModel() {
    Set<String> expected = new TreeSet<>(Set.of("81"));
    Arrays.stream(InvoiceTypeCode.values())
          .filter(InvoiceTypeCode::isCreditNote)
          .map(InvoiceTypeCode::getCode)
          .forEach(expected::add);
    assertEquals(expected, new TreeSet<>(Set.of(CREDIT_NOTES)));
  }

  @Test
  void creditNotesAreNotTitledAsInvoice() {
    String[][] expected = {
        {"de", "Rechnung", "Rechnungsnummer"},
        {"en", "Invoice", "Invoice no."},
        {"fr", "Facture", "N° de facture"}};
    for (String[] lang : expected) {
      Texts texts = new Texts(Locale.forLanguageTag(lang[0]));
      InvoiceTypeCode invoice = InvoiceTypeCode.of("380");
      assertEquals(lang[1], texts.title(invoice));
      for (String code : CREDIT_NOTES) {
        InvoiceTypeCode type = InvoiceTypeCode.of(code);
        assertNotEquals(lang[1], texts.title(type), lang[0] + " title " + code);
        assertNotEquals(texts.label("number"), texts.label(texts.typedKey("number", type)), lang[0] + " number " + code);
      }
    }
  }

  @Test
  void frenchCreditNotesAreAvoir() {
    Texts fr = new Texts(Locale.FRENCH);
    for (String code : CREDIT_NOTES) {
      String title = fr.title(InvoiceTypeCode.of(code));
      assertEquals(true, title.startsWith("Avoir"), code + ": " + title);
    }
  }

  @Test
  void germanCreditNotesHaveACreditNoteDate() {
    Texts de = new Texts(Locale.GERMAN);
    for (String code : CREDIT_NOTES) {
      assertEquals("Gutschriftsdatum", de.label(de.typedKey("issueDate", InvoiceTypeCode.of(code))), code);
    }
  }

  @Test
  void ublCreditNotesAreRenderedAsCreditNote()
      throws IOException {
    Paniolo paniolo = Paniolo.create();
    // Written with code 381 and changed in the XML: the writer states code 81 as an Invoice.
    String xml = new UblInvoiceWriter().toXml(TestInvoices.simple("G-1")
                                                          .typeCode(InvoiceTypeCode.CODE_381)
                                                          .build());
    String typeCode = "CreditNoteTypeCode>381<";
    assertTrue(xml.contains(typeCode), xml);
    for (String code : CREDIT_NOTES) {
      var invoice = paniolo.read(xml.replace(typeCode, "CreditNoteTypeCode>" + code + "<"));
      assertEquals(code, invoice.typeCode().getCode());

      String french = text(paniolo.toPdf(invoice, PdfLayout.of(Locale.FRENCH)));
      assertTrue(french.contains("Avoir"), code + ":\n" + french);
      assertTrue(french.contains("N° d'avoir G-1"), code + ":\n" + french);
      assertFalse(french.contains("Facture G-1"), code + ":\n" + french);
      assertFalse(french.contains("N° de facture"), code + ":\n" + french);

      String german = text(paniolo.toPdf(invoice, PdfLayout.of(Locale.GERMAN)));
      assertTrue(german.contains("Gutschriftsnummer G-1"), code + ":\n" + german);
      assertFalse(german.contains("Rechnungsnummer"), code + ":\n" + german);
      assertFalse(german.contains("Rechnungsdatum"), code + ":\n" + german);

      String english = text(paniolo.toPdf(invoice, PdfLayout.of(Locale.ENGLISH)));
      assertTrue(english.contains("Credit note no. G-1"), code + ":\n" + english);
      assertFalse(english.contains("Invoice no."), code + ":\n" + english);
    }
  }

  @Test
  void debitNotesAreRenderedAsDebitNote()
      throws IOException {
    Paniolo paniolo = Paniolo.create();
    var debitNotes = Arrays.stream(InvoiceTypeCode.values())
                           .filter(InvoiceTypeCode::isDebitNote)
                           .toList();
    assertFalse(debitNotes.isEmpty());
    for (InvoiceTypeCode type : debitNotes) {
      var invoice = paniolo.read(new UblInvoiceWriter().toXml(TestInvoices.simple("B-1")
                                                                          .typeCode(type)
                                                                          .build()));
      assertEquals(type, invoice.typeCode());
      String code = type.getCode();

      String french = text(paniolo.toPdf(invoice, PdfLayout.of(Locale.FRENCH)));
      assertEquals("Note de débit", new Texts(Locale.FRENCH).title(type), code);
      assertTrue(french.contains("N° de note de débit B-1"), code + ":\n" + french);
      assertFalse(french.contains("N° de facture"), code + ":\n" + french);

      String german = text(paniolo.toPdf(invoice, PdfLayout.of(Locale.GERMAN)));
      assertTrue(german.contains("Belastungsnummer B-1"), code + ":\n" + german);
      assertTrue(german.contains("Belastungsdatum"), code + ":\n" + german);
      assertFalse(german.contains("Rechnungsnummer"), code + ":\n" + german);
      assertFalse(german.contains("Rechnungsdatum"), code + ":\n" + german);

      String english = text(paniolo.toPdf(invoice, PdfLayout.of(Locale.ENGLISH)));
      assertTrue(english.contains("Debit note no. B-1"), code + ":\n" + english);
      assertFalse(english.contains("Invoice no."), code + ":\n" + english);
    }
  }
}
