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

import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Every credit note type code the layout supports has its own title and number label in each language,
 * so it is never shown as an invoice.
 */
class CreditNoteLabelsTest {

  private static final String[] CREDIT_NOTES = {"261", "262", "381", "396", "502", "503"};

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
}
