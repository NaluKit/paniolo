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
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.common.PDMetadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.verapdf.pdfa.flavours.PDFAFlavour;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;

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

  /**
   * The conformance level of the template gets into the metadata of the result, so only the levels of PDF/A
   * are taken over, and nothing else is quoted.
   */
  @Test
  void takesOverOnlyAConformanceLevelOfPdfA()
      throws Exception {
    // part, stated level (null for none), expected level (null if refused)
    String[][] cases = { { "1", "A", "A" },
                         { "1", "b", "B" },
                         { "1", "U", null },
                         { "2", "U", "U" },
                         { "2", " B ", "B" },
                         { "3", "A", "A" },
                         { "3", null, "B" },
                         { "3", "", null },
                         { "3", "SECRET", null },
                         { "3", "&lt;SECRET", null },
                         { "3", "B&lt;/pdfaid:conformance&gt;&lt;pdfaid:rev&gt;SECRET&lt;/pdfaid:rev&gt;&lt;pdfaid:conformance&gt;B", null } };
    for (String[] one : cases) {
      byte[] template = declaring(one[0],
                                  one[1]);
      for (Paniolo paniolo : List.of(DEFAULT,
                                     STRICT)) {
        for (Supplier<byte[]> embedding : List.<Supplier<byte[]>>of(() -> paniolo.toFacturX(invoice(),
                                                                                            template,
                                                                                            FacturXProfile.EN16931),
                                                                    () -> paniolo.embedXml(template,
                                                                                           xml(),
                                                                                           FacturXProfile.EN16931)
                                                                                 .pdf())) {
          String name = String.join(" ",
                                    one[0],
                                    one[1],
                                    paniolo == STRICT ?
                                    "strict" :
                                    "default");
          if (one[2] == null) {
            String message = assertThrows(IllegalArgumentException.class,
                                          embedding::get,
                                          name).getMessage();
            assertTrue(message.startsWith("The PDF states an invalid PDF/A conformance level") && !message.contains("SECRET"),
                       name + ": " + message);
          } else if (paniolo == DEFAULT) {
            assertEquals(one[2],
                         conformance(embedding.get()),
                         name);
          } else if (one[1] == null) {
            // The strict check needs the declaration.
            assertNotPdfa("The PDF",
                          embedding::get);
          }
        }
      }
    }
  }

  private static byte[] declaring(String part,
                                  String conformance)
      throws IOException {
    try (var document = Loader.loadPDF(TestPdfs.pdfA2b())) {
      String xmp = "<?xpacket begin=\"\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?><x:xmpmeta xmlns:x=\"adobe:ns:meta/\">" +
                   "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
                   "<rdf:Description rdf:about=\"\" xmlns:pdfaid=\"http://www.aiim.org/pdfa/ns/id/\"><pdfaid:part>" + part + "</pdfaid:part>" +
                   (conformance == null ?
                    "" :
                    "<pdfaid:conformance>" + conformance + "</pdfaid:conformance>") +
                   "</rdf:Description></rdf:RDF></x:xmpmeta><?xpacket end=\"w\"?>";
      document.getDocumentCatalog()
              .setMetadata(new PDMetadata(document,
                                          new ByteArrayInputStream(xmp.getBytes(StandardCharsets.UTF_8))));
      var output = new ByteArrayOutputStream();
      document.save(output);
      return output.toByteArray();
    }
  }

  /**
   * The only conformance level in the metadata, which must be well-formed.
   */
  private static String conformance(byte[] pdf)
      throws Exception {
    try (var document = Loader.loadPDF(pdf);
         var metadata = document.getDocumentCatalog()
                                .getMetadata()
                                .createInputStream()) {
      var factory = DocumentBuilderFactory.newInstance();
      factory.setNamespaceAware(true);
      var levels = factory.newDocumentBuilder()
                          .parse(metadata)
                          .getElementsByTagNameNS("http://www.aiim.org/pdfa/ns/id/",
                                                  "conformance");
      assertEquals(1,
                   levels.getLength());
      return levels.item(0)
                   .getTextContent();
    }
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
