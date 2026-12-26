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
import io.github.nalukit.paniolo.config.PdfAttachment;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With paniolo-pdfa on the class path the facade checks PDF/A, container and XML together.
 */
class PdfaValidationTest {
  private static final Paniolo         PANIOLO = Paniolo.create();
  private static final VeraPdfaSupport PDFA    = new VeraPdfaSupport();

  @ParameterizedTest
  @EnumSource(value = FacturXProfile.class,
              names = { "MINIMUM",
                        "BASIC_WL",
                        "EXTENDED_CTC_FR" },
              mode = EnumSource.Mode.EXCLUDE)
  void generatedFacturXPassesAllStages(FacturXProfile profile) {
    byte[] pdf = PANIOLO.toFacturX(FacturXInvoices.invoice(profile,
                                                           InvoiceTypeCode.CODE_380)
                                                  .build(),
                                   TestPdfs.pdfA2b(),
                                   profile);
    var result = PANIOLO.validate(pdf);
    assertTrue(result.isValid(),
               () -> result.messages()
                           .toString());
    assertFalse(result.hasWarnings(),
                () -> result.messages()
                            .toString());
    assertEquals(List.of(),
                 result.messages(ValidationMessage.Stage.PDF_A));
    // Only the information about the producing software.
    assertEquals(List.of("FX-PRODUCER"),
                 result.messages(ValidationMessage.Stage.HYBRID)
                       .stream()
                       .map(ValidationMessage::ruleId)
                       .toList());
  }

  @ParameterizedTest
  @EnumSource(value = FacturXProfile.class,
              names = { "MINIMUM",
                        "BASIC_WL",
                        "EXTENDED_CTC_FR" },
              mode = EnumSource.Mode.EXCLUDE)
  void renderedFacturXPassesAllStages(FacturXProfile profile) {
    byte[] pdf = PANIOLO.toFacturX(FacturXInvoices.invoice(profile,
                                                           InvoiceTypeCode.CODE_380)
                                                  .build(),
                                   profile);
    var result = PANIOLO.validate(pdf);
    assertTrue(result.isValid(),
               () -> result.messages()
                           .toString());
    assertEquals(List.of(),
                 result.messages(ValidationMessage.Stage.PDF_A));
  }

  /**
   * Each file has two entries in the PDF, but they count once: together, they are larger than what other contents
   * may have that are used repeatedly.
   */
  @Test
  void largeAttachmentsAreChecked() {
    int size = 70 * 1024 * 1024;
    var result = PANIOLO.validate(PANIOLO.toFacturX(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                                            InvoiceTypeCode.CODE_380)
                                                                   .build(),
                                                    TestPdfs.pdfA2b(),
                                                    FacturXProfile.EN16931,
                                                    List.of(PdfAttachment.of("a.bin",
                                                                             new byte[size],
                                                                             "application/octet-stream"),
                                                            PdfAttachment.of("b.bin",
                                                                             new byte[size],
                                                                             "application/octet-stream"))));
    assertEquals(List.of(),
                 result.messages(ValidationMessage.Stage.PDF_A));
    assertTrue(result.isValid());
  }

  /**
   * The limit for the contents of a PDF relies on this: veraPDF reads an embedded file once, however many file
   * specifications it has. PDF/A-2 allows only PDF/A documents, so the rule fails for each time it is read.
   */
  @Test
  void anEmbeddedFileIsCheckedOnce()
      throws IOException {
    byte[] pdf;
    try (var document = Loader.loadPDF(TestPdfs.pdfA2b())) {
      var file = new PDEmbeddedFile(document,
                                    new ByteArrayInputStream("no PDF".getBytes(StandardCharsets.UTF_8)));
      file.setSubtype("text/plain");
      var specifications = new COSArray();
      for (int i = 0; i < 3; i++) {
        var specification = new PDComplexFileSpecification();
        specification.setFile("file-" + i + ".txt");
        specification.setFileUnicode("file-" + i + ".txt");
        specification.setEmbeddedFile(file);
        specification.setEmbeddedFileUnicode(file);
        specifications.add(specification);
      }
      document.getDocumentCatalog()
              .getCOSObject()
              .setItem(COSName.getPDFName("AF"),
                       specifications);
      var output = new ByteArrayOutputStream();
      document.save(output);
      pdf = output.toByteArray();
    }
    var checked = PDFA.check(pdf,
                             true)
                      .statistics()
                      .pdfa()
                      .get(0);
    assertEquals("2b",
                 checked.flavour());
    assertEquals(Map.of("6.8-5",
                        1),
                 checked.failedRules());
  }

  @Test
  void reportsPdfaPartOtherThanThree() {
    var findings = PDFA.validate(TestPdfs.pdfA2b());
    assertEquals(List.of("PDFA-PART"),
                 findings.stream()
                         .map(ValidationMessage::ruleId)
                         .toList(),
                 findings::toString);
  }

  @Test
  void reportsDocumentsWithoutPdfaDeclaration() {
    var rules = PDFA.validate(TestPdfs.plainPdf())
                    .stream()
                    .map(ValidationMessage::ruleId)
                    .toList();
    assertTrue(rules.contains("PDFA-NOT-DECLARED"),
               rules::toString);
    // The checks against PDF/A-3b report the concrete violations, e.g. the missing output intent.
    assertTrue(rules.stream()
                    .anyMatch(rule -> rule.startsWith("PDFA-3B-")),
               rules::toString);
  }

  @Test
  void reportsUnreadableDocuments() {
    var findings = PDFA.validate("%PDF-1.7 broken".getBytes());
    assertTrue(findings.stream()
                       .anyMatch(message -> message.ruleId()
                                                   .equals("PDFA-PARSE")),
               findings::toString);
  }
}
