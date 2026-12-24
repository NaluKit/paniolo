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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The description of a type code without a title of its own is the title of the PDF, on the page and in
 * the metadata (issue #79).
 */
class TypeCodeTitleTest {

  @ParameterizedTest
  @CsvSource({
      "532, Forwarder's credit note, Credit note no.",
      "553, Forwarder's invoice discrepancy report, Invoice no."})
  void titleIsTheDescriptionOnThePageAndInTheMetadata(String code,
                                                      String title,
                                                      String numberLabel)
      throws IOException {
    Paniolo paniolo = Paniolo.create();
    var invoice = paniolo.read(new UblInvoiceWriter().toXml(TestInvoices.simple("F-1")
                                                                        .typeCode(InvoiceTypeCode.of(code))
                                                                        .build()));
    assertEquals(code, invoice.typeCode().getCode());
    try (var document = Loader.loadPDF(paniolo.toPdf(invoice, PdfLayout.of(Locale.ENGLISH)))) {
      String text = new PDFTextStripper().getText(document);
      assertTrue(text.contains(title), text);
      assertTrue(text.contains(numberLabel + " F-1"), text);
      assertEquals(title + " F-1", document.getDocumentInformation().getTitle());
    }
  }
}
