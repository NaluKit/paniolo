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
package io.github.nalukit.paniolo.pdfa;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.verapdf.pdfa.flavours.PDFAFlavour;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With {@link Paniolo.Builder#strictPdfTemplates(boolean)}, a visual PDF is not taken at its word that it
 * is PDF/A.
 */
class StrictPdfTemplatesTest {
  private static final Paniolo DEFAULT = Paniolo.create();
  private static final Paniolo STRICT  = Paniolo.builder()
                                                .strictPdfTemplates(true)
                                                .build();
  /**
   * Declares PDF/A-1b but is PDF 1.7 and violates other rules of part 1.
   */
  private static final byte[]  DECLARED_ONLY = TestPdfs.pdfA(1,
                                                             "B");

  private static Invoice invoice() {
    return FacturXInvoices.invoice(FacturXProfile.EN16931,
                                   InvoiceTypeCode.CODE_380)
                          .build();
  }

  private static byte[] xml() {
    return DEFAULT.toBytes(invoice(),
                           InvoiceSyntax.CII);
  }

  private static void assertNotPdfa(String document,
                                    Executable call) {
    String message = assertThrows(IllegalArgumentException.class,
                                  call).getMessage();
    assertTrue(message.startsWith(document + " does not conform to PDF/A: PDFA-"),
               message);
  }

  @Test
  void embedsIntoAConformingPdf() {
    for (byte[] template : List.of(TestPdfs.pdfA2b(),
                                   TestPdfs.pdfA(3,
                                                 "U"))) {
      byte[] facturX = STRICT.toFacturX(invoice(),
                                        template,
                                        FacturXProfile.EN16931);
      assertTrue(DEFAULT.validate(facturX)
                        .isValid());
      var embedded = STRICT.embedXml(template,
                                     xml(),
                                     FacturXProfile.EN16931);
      assertTrue(embedded.isValid());
    }
    assertEquals(List.of(),
                 TestPdfs.pdfaFailures(STRICT.toFacturX(invoice(),
                                                        TestPdfs.pdfA2b(),
                                                        FacturXProfile.EN16931),
                                       PDFAFlavour.PDFA_3_B));
  }

  @Test
  void refusesAPdfThatOnlyDeclaresPdfA() {
    // Without the option the declaration is sufficient.
    DEFAULT.toFacturX(invoice(),
                      DECLARED_ONLY,
                      FacturXProfile.EN16931);
    assertNotPdfa("The PDF",
                  () -> STRICT.toFacturX(invoice(),
                                         DECLARED_ONLY,
                                         FacturXProfile.EN16931));
    assertNotPdfa("The PDF",
                  () -> STRICT.embedXml(DECLARED_ONLY,
                                        xml(),
                                        FacturXProfile.EN16931));
  }

  @Test
  void rejectsWhatIsRejectedWithoutTheOption() {
    assertTrue(assertThrows(IllegalArgumentException.class,
                            () -> STRICT.toFacturX(invoice(),
                                                   TestPdfs.plainPdf(),
                                                   FacturXProfile.EN16931)).getMessage()
                                                                           .contains("not a PDF/A document"));
  }

  /**
   * The option is about the PDF; violations of the rules by the XML stay findings.
   */
  @Test
  void reportsAnInvalidInvoice() {
    byte[] invalid = new String(xml(),
                                StandardCharsets.UTF_8).replace("<ram:DuePayableAmount>",
                                                                "<ram:DuePayableAmount>1")
                                                       .getBytes(StandardCharsets.UTF_8);
    var result = STRICT.embedXml(TestPdfs.pdfA2b(),
                                 invalid,
                                 FacturXProfile.EN16931);
    assertFalse(result.isValid());
    assertTrue(Paniolo.isPdf(result.pdf()));
  }
}
