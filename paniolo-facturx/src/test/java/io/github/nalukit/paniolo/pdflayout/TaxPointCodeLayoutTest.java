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
import io.github.nalukit.paniolo.model.common.value.DateTimeQualifier;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.verapdf.gf.foundry.VeraGreenfieldFoundryProvider;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * BT-8, the event that makes the VAT due, is shown by its meaning in every language, apart from
 * the tax point date BT-7.
 */
class TaxPointCodeLayoutTest {
  private static final Paniolo PANIOLO = Paniolo.create();

  @BeforeAll
  static void verapdf() {
    VeraGreenfieldFoundryProvider.initialise();
  }

  private static String text(byte[] pdf) {
    try (var document = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(document)
                                  .replace(' ', ' ');
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void showsTheMeaningOfTheCodeInEveryLanguage() {
    var codes = List.of(DateTimeQualifier.CODE_3, DateTimeQualifier.CODE_35, DateTimeQualifier.CODE_432);
    var expected = List.of(List.of("de", "Steuerzeitpunkt", "Rechnungsdatum", "Lieferdatum", "Zahlungsdatum"),
                           List.of("en", "Tax point basis", "Invoice date", "Delivery date", "Payment date"),
                           List.of("fr", "Exigibilité de la TVA", "Date de facture", "Date de livraison", "Date de paiement"));
    for (var language : expected) {
      var layout = PdfLayout.of(Locale.forLanguageTag(language.get(0)));
      for (int i = 0; i < codes.size(); i++) {
        var invoice = TestInvoices.simple("BT8-" + i)
                                  .taxPointDateCode(codes.get(i))
                                  .build();
        String text = text(PANIOLO.toPdf(invoice, layout));
        String label = language.get(0) + " " + codes.get(i).getCode();
        assertTrue(text.contains(language.get(1)), label + " label");
        assertTrue(text.contains(language.get(2 + i)), label + " meaning");
      }
    }
  }

  @Test
  void showsNothingWithoutTheCode() {
    var invoice = TestInvoices.simple("BT8-none")
                              .build();
    assertFalse(text(PANIOLO.toPdf(invoice, PdfLayout.of(Locale.GERMAN))).contains("Steuerzeitpunkt"));
  }
}
