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
package io.github.nalukit.paniolo.facturx;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.config.PdfAttachment;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.xml.ReadMode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.function.Executable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A PDF with several different invoices is refused by every method that returns one of them and
 * reported by the validation, wherever the PDF lists them and by whichever name.
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class InvoiceFilesLimitsTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  NAME    = "factur-x.xml";
  private static final byte[]  XML     = PANIOLO.toBytes(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                                                 InvoiceTypeCode.CODE_380)
                                                                        .build(),
                                                         InvoiceSyntax.CII);
  private static final byte[]  OTHER   = PANIOLO.toBytes(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                                                 InvoiceTypeCode.CODE_380)
                                                                        .number("R-2")
                                                                        .build(),
                                                         InvoiceSyntax.CII);

  private static final Duration LIMIT       = Duration.ofSeconds(3);
  private static final String   ALTERNATIVE = "/AFRelationship/Alternative";

  /**
   * One listed file: key of the name tree (null for none), names in the specification, contents for
   * {@code /UF} and {@code /F}, and whether {@code /AF} refers to it.
   */
  private record Listed(String key, String unicodeName, String name, byte[] unicodeContent, byte[] content, boolean associated) {
    static Listed of(String key,
                     String name,
                     byte[] content,
                     boolean associated) {
      return new Listed(key,
                        name,
                        name,
                        content,
                        content,
                        associated);
    }
  }

  /**
   * A Factur-X PDF whose lists of embedded files are replaced by the given ones.
   */
  private static byte[] pdf(Listed... files)
      throws Exception {
    byte[] source = PANIOLO.embedXml(TestPdfs.pdfA2b(),
                                     XML,
                                     FacturXProfile.EN16931)
                           .pdf();
    try (PDDocument document = Loader.loadPDF(source)) {
      var associated = new COSArray();
      var names      = new COSArray();
      for (var file : files) {
        var specification = new PDComplexFileSpecification();
        specification.setFile(file.name());
        specification.setFileUnicode(file.unicodeName());
        specification.setEmbeddedFile(embedded(document,
                                               file.content()));
        specification.setEmbeddedFileUnicode(embedded(document,
                                                      file.unicodeContent()));
        specification.getCOSObject()
                     .setName(COSName.getPDFName("AFRelationship"),
                              "Alternative");
        if (file.associated()) {
          associated.add(specification.getCOSObject());
        }
        if (file.key() != null) {
          names.add(new COSString(file.key()));
          names.add(specification.getCOSObject());
        }
      }
      var tree = new COSDictionary();
      tree.setItem(COSName.NAMES,
                   names);
      var root = new COSDictionary();
      root.setItem(COSName.EMBEDDED_FILES,
                   tree);
      var catalog = document.getDocumentCatalog()
                            .getCOSObject();
      catalog.setItem(COSName.NAMES,
                      root);
      catalog.setItem(COSName.AF,
                      associated);
      var out = new ByteArrayOutputStream();
      document.save(out);
      return out.toByteArray();
    }
  }

  private static PDEmbeddedFile embedded(PDDocument document,
                                         byte[] content)
      throws Exception {
    var result = new PDEmbeddedFile(document,
                                    new ByteArrayInputStream(content),
                                    COSName.FLATE_DECODE);
    result.setSubtype("text/xml");
    return result;
  }

  private static boolean reported(byte[] pdf) {
    var result = PANIOLO.validate(pdf);
    return !result.isValid() && result.messages()
                                      .stream()
                                      .anyMatch(message -> "FX-MULTIPLE-INVOICES".equals(message.ruleId()));
  }

  private static void assertRefused(byte[] pdf,
                                    String... names) {
    for (var e : List.of(assertThrows(IllegalArgumentException.class,
                                      () -> PANIOLO.extractXml(pdf)),
                         assertThrows(IllegalArgumentException.class,
                                      () -> PANIOLO.read(pdf)),
                         assertThrows(IllegalArgumentException.class,
                                      () -> PANIOLO.read(pdf,
                                                         ReadMode.LENIENT)),
                         assertThrows(IllegalArgumentException.class,
                                      () -> PANIOLO.importInvoice(pdf,
                                                                  ReadMode.LENIENT)))) {
      assertTrue(e.getMessage()
                  .contains("several different invoices"),
                 e.getMessage());
      for (String name : names) {
        assertTrue(e.getMessage()
                    .contains(name),
                   e.getMessage());
      }
    }
    assertTrue(reported(pdf));
    assertDoesNotThrow(() -> PANIOLO.isEInvoice(pdf));
  }

  private static void assertRead(byte[] pdf) {
    assertArrayEquals(XML,
                      PANIOLO.extractXml(pdf));
    assertEquals("R-1",
                 PANIOLO.read(pdf)
                        .number());
    assertTrue(PANIOLO.isEInvoice(pdf));
    assertFalse(reported(pdf));
  }

  @Test
  void anotherInvoiceOnlyInTheAssociatedFilesIsRefused()
      throws Exception {
    assertRefused(pdf(Listed.of(NAME,
                                NAME,
                                XML,
                                false),
                      Listed.of(null,
                                NAME,
                                OTHER,
                                true)),
                  NAME);
  }

  @Test
  void anotherInvoiceUnderAnotherKeyIsRefused()
      throws Exception {
    assertRefused(pdf(Listed.of(NAME,
                                NAME,
                                XML,
                                true),
                      Listed.of("zz-factur-x.xml",
                                NAME,
                                OTHER,
                                false)),
                  NAME);
  }

  @Test
  void anotherInvoiceUnderTheSameKeyIsRefused()
      throws Exception {
    assertRefused(pdf(Listed.of(NAME,
                                NAME,
                                XML,
                                false),
                      Listed.of(NAME,
                                NAME,
                                OTHER,
                                false)),
                  NAME);
  }

  @Test
  void anotherInvoiceUnderAnotherInvoiceNameIsRefused()
      throws Exception {
    assertRefused(pdf(Listed.of(NAME,
                                NAME,
                                XML,
                                true),
                      Listed.of("xrechnung.xml",
                                "xrechnung.xml",
                                OTHER,
                                true)),
                  NAME,
                  "xrechnung.xml");
  }

  @Test
  void anInvoiceNameInOnlyOneOfTheTwoNamesIsEnough()
      throws Exception {
    assertRefused(pdf(Listed.of(NAME,
                                NAME,
                                XML,
                                true),
                      new Listed("a.xml",
                                 "a.xml",
                                 NAME,
                                 OTHER,
                                 OTHER,
                                 true)),
                  NAME);
  }

  @Test
  void oneFileWithTwoDifferentContentsIsRefused()
      throws Exception {
    assertRefused(pdf(new Listed(NAME,
                                 NAME,
                                 NAME,
                                 XML,
                                 OTHER,
                                 true)),
                  NAME);
  }

  /**
   * Controls: the usual PDF, whose file is in both lists, and copies of one invoice.
   */
  @Test
  void oneInvoiceIsReadHoweverOftenItIsListed()
      throws Exception {
    assertRead(PANIOLO.embedXml(TestPdfs.pdfA2b(),
                                XML,
                                FacturXProfile.EN16931)
                      .pdf());
    assertRead(pdf(Listed.of(NAME,
                             NAME,
                             XML,
                             true)));
    assertRead(pdf(Listed.of(NAME,
                             NAME,
                             XML,
                             true),
                   Listed.of(NAME,
                             NAME,
                             XML,
                             true)));
    assertRead(pdf(Listed.of(NAME,
                             NAME,
                             XML,
                             false),
                   Listed.of(null,
                             NAME,
                             XML,
                             true)));
  }

  @Test
  void otherAttachmentsDoNotMatter()
      throws Exception {
    byte[] pdf = PANIOLO.embedXml(TestPdfs.pdfA2b(),
                                  XML,
                                  FacturXProfile.EN16931,
                                  List.of(PdfAttachment.of("other.xml",
                                                           OTHER,
                                                           "text/xml"),
                                          PdfAttachment.of("notes.txt",
                                                           "Notes".getBytes(StandardCharsets.UTF_8),
                                                           "text/plain")))
                        .pdf();
    assertRead(pdf);
    assertEquals(2,
                 PANIOLO.attachments(pdf)
                        .size());
  }

  /**
   * An invoice that only its specification names is found, and it is no attachment.
   */
  @Test
  void theNameInTheSpecificationIsEnough()
      throws Exception {
    byte[] pdf = pdf(Listed.of("0001",
                               NAME,
                               XML,
                               false));
    assertArrayEquals(XML,
                      PANIOLO.extractXml(pdf));
    assertEquals(List.of(),
                 PANIOLO.attachments(pdf));
  }

  /**
   * Replacing the invoice also removes one that is listed under another key.
   */
  @Test
  void theReplacedInvoiceIsTheOnlyOne()
      throws Exception {
    byte[] replaced = new PdfBoxFacturXSupport().replaceInvoice(pdf(Listed.of("0001",
                                                                              NAME,
                                                                              OTHER,
                                                                              true)),
                                                                XML,
                                                                FacturXProfile.EN16931);
    assertRead(replaced);
  }

  /**
   * A PDF that lists files with the name of an invoice, each with contents of its own.
   */
  private static byte[] files(int count,
                              String relationship,
                              String filter,
                              byte[] content) {
    var names = new StringBuilder();
    var pdf   = new RawPdf().object(2,
                                    "<</Type/Pages/Kids[3 0 R]/Count 1>>")
                            .object(3,
                                    "<</Type/Page/Parent 2 0 R/MediaBox[0 0 100 100]>>");
    for (int i = 0; i < count; i++) {
      int file = 10 + 2 * i;
      names.append("(factur-x.xml)")
           .append(file)
           .append(" 0 R ");
      pdf.object(file,
                 "<</Type/Filespec/F(factur-x.xml)/UF(factur-x.xml)" + relationship + "/EF<</F " + (file + 1) + " 0 R>>>>")
         .stream(file + 1,
                 "/Type/EmbeddedFile/Subtype/text#2Fxml" + filter,
                 content);
    }
    return pdf.object(1,
                      "<</Type/Catalog/Pages 2 0 R/AF[10 0 R]/Names<</EmbeddedFiles<</Names[" + names + "]>>>>>>")
              .withTable();
  }

  private static ValidationMessage finding(byte[] pdf,
                                           String rule) {
    var result = assertTimeoutPreemptively(LIMIT,
                                           () -> PANIOLO.validate(pdf));
    assertFalse(result.isValid());
    return result.messages()
                 .stream()
                 .filter(message -> rule.equals(message.ruleId()))
                 .findFirst()
                 .orElseThrow(() -> new AssertionError(result.messages()
                                                             .toString()));
  }

  private static void assertTooMany(byte[] pdf,
                                    String reason) {
    for (Executable call : List.<Executable>of(() -> PANIOLO.extractXml(pdf),
                                               () -> PANIOLO.read(pdf),
                                               () -> PANIOLO.importInvoice(pdf,
                                                                           ReadMode.LENIENT))) {
      var refused = assertTimeoutPreemptively(LIMIT,
                                              () -> assertThrows(IllegalArgumentException.class,
                                                                 call));
      assertTrue(refused.getMessage()
                        .contains(reason),
                 refused::getMessage);
    }
    var finding = finding(pdf,
                          "FX-MULTIPLE-INVOICES");
    assertEquals(Severity.FATAL,
                 finding.severity());
    assertTrue(finding.message()
                      .contains(reason),
               finding::message);
    assertTimeoutPreemptively(LIMIT,
                              () -> PANIOLO.isEInvoice(pdf));
  }

  @Test
  void manyInvoiceFilesAreRefused() {
    byte[] large = RawPdf.deflated(RawPdf.repeated(" ",
                                                   19));
    for (int count : List.of(11,
                             200,
                             2_000)) {
      assertTooMany(files(count,
                          ALTERNATIVE,
                          "/Filter[/FlateDecode/FlateDecode]",
                          large),
                    "more than 10 files");
    }
  }

  @Test
  void largeInvoiceFilesAreRefusedTogether() {
    assertTooMany(files(10,
                        ALTERNATIVE,
                        RawPdf.FLATE,
                        RawPdf.repeated(" ",
                                        19)),
                  "exceed " + 3L * Paniolo.maxXmlBytes() + " bytes together");
  }

  @Test
  void tenCopiesOfAnInvoiceAreRead() {
    assertRead(files(10,
                     ALTERNATIVE,
                     RawPdf.FLATE,
                     RawPdf.deflated(XML)));
  }

  @Test
  void aMissingRelationshipIsReported() {
    var finding = finding(files(1,
                                "",
                                RawPdf.FLATE,
                                RawPdf.deflated(XML)),
                          "FX-AF-RELATIONSHIP");
    assertEquals(Severity.ERROR,
                 finding.severity());
    assertTrue(finding.message()
                      .endsWith("but is missing"),
               finding::message);
  }

  @Test
  void aTooLargeInvoiceIsReported() {
    byte[] large = RawPdf.repeated(" ",
                                   600);
    for (int count : List.of(1,
                             10)) {
      byte[] pdf     = files(count,
                             ALTERNATIVE,
                             RawPdf.FLATE,
                             large);
      var    finding = finding(pdf,
                               "FX-NOT-READABLE");
      assertEquals(Severity.FATAL,
                   finding.severity());
      assertTrue(finding.message()
                        .contains("exceeds " + Paniolo.maxXmlBytes() + " bytes"),
                 finding::message);
      assertTimeoutPreemptively(LIMIT,
                                () -> assertThrows(IllegalArgumentException.class,
                                                   () -> PANIOLO.extractXml(pdf)));
    }
  }
}
