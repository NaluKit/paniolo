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
import io.github.nalukit.paniolo.config.PdfAttachment;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Embedded files of a received PDF: large, cyclic, encrypted, or oddly named ones do no harm. The
 * content of the large file has 2 GB and would not fit in the heap of this test.
 */
@Timeout(value = 30, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class PdfContentLimitsTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final byte[]  LARGE   = deflatedZeros(2_000);

  private static byte[] deflatedZeros(int megabytes) {
    var out      = new ByteArrayOutputStream();
    var deflater = new Deflater();
    try (var deflate = new DeflaterOutputStream(out,
                                                deflater,
                                                1 << 16)) {
      byte[] zeros = new byte[1_000_000];
      for (int i = 0; i < megabytes; i++) {
        deflate.write(zeros);
      }
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    } finally {
      deflater.end();
    }
    return out.toByteArray();
  }

  /**
   * A valid PDF with the attachment, after a change to the document.
   */
  private static byte[] pdf(String attachment,
                            Consumer<PDDocument> change)
      throws Exception {
    byte[] source = PANIOLO.toFacturX(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                              InvoiceTypeCode.CODE_380)
                                                     .build(),
                                      TestPdfs.pdfA2b(),
                                      FacturXProfile.EN16931,
                                      List.of(PdfAttachment.of(attachment,
                                                               "Notes".getBytes(StandardCharsets.UTF_8),
                                                               "text/plain")));
    try (PDDocument document = Loader.loadPDF(source)) {
      change.accept(document);
      var out = new ByteArrayOutputStream();
      document.save(out);
      return out.toByteArray();
    }
  }

  private static COSDictionary file(PDDocument document,
                                    String name) {
    COSArray files = document.getDocumentCatalog()
                             .getCOSObject()
                             .getCOSArray(COSName.AF);
    for (int i = 0; i < files.size(); i++) {
      if (files.getObject(i) instanceof COSDictionary file && name.equals(file.getString(COSName.UF))) {
        return file;
      }
    }
    throw new AssertionError("no file " + name);
  }

  private static Consumer<PDDocument> enlarge(String name) {
    return document -> {
      COSStream stream = new PDComplexFileSpecification(file(document,
                                                             name)).getEmbeddedFile()
                                                                   .getCOSObject();
      try (var raw = stream.createRawOutputStream()) {
        raw.write(LARGE);
      } catch (java.io.IOException e) {
        throw new java.io.UncheckedIOException(e);
      }
    };
  }

  /**
   * Control: the unchanged PDF is valid and its attachment is returned.
   */
  @Test
  void theUnchangedPdfIsRead()
      throws Exception {
    byte[] pdf = pdf("notes.txt",
                     document -> {
                     });
    assertEquals("R-1",
                 PANIOLO.read(pdf)
                        .number());
    assertTrue(PANIOLO.validate(pdf)
                      .isValid());
    assertEquals(List.of("notes.txt"),
                 PANIOLO.attachments(pdf)
                        .stream()
                        .map(PdfAttachment::fileName)
                        .toList());
  }

  @Test
  void aLargeInvoiceIsRefusedWhileItIsDecoded()
      throws Exception {
    byte[] pdf = pdf("notes.txt",
                     enlarge("factur-x.xml"));
    assertTrue(pdf.length < 3_000_000);
    var e = assertThrows(IllegalArgumentException.class,
                         () -> PANIOLO.read(pdf));
    assertTrue(e.getMessage()
                .contains("exceeds 20971520 bytes"),
               e.getMessage());
    assertFalse(PANIOLO.isEInvoice(pdf));
  }

  @Test
  void aLargeAttachmentIsRefusedAndTheInvoiceStillRead()
      throws Exception {
    byte[] pdf = pdf("notes.txt",
                     enlarge("notes.txt"));
    assertTrue(pdf.length < 3_000_000);
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.attachments(pdf));
    assertEquals("R-1",
                 PANIOLO.read(pdf)
                        .number());
  }

  @Test
  void aNameTreeThatRefersToItselfIsRefused()
      throws Exception {
    byte[] pdf = pdf("notes.txt",
                     document -> {
                       var tree = document.getDocumentCatalog()
                                          .getCOSObject()
                                          .getCOSDictionary(COSName.NAMES)
                                          .getCOSDictionary(COSName.EMBEDDED_FILES);
                       var kids = new COSArray();
                       kids.add(tree);
                       tree.setItem(COSName.KIDS,
                                    kids);
                     });
    var e = assertThrows(IllegalArgumentException.class,
                         () -> PANIOLO.read(pdf));
    assertTrue(e.getMessage()
                .contains("refers to itself"),
               e.getMessage());
    assertFalse(PANIOLO.validate(pdf)
                       .isValid());
  }

  @Test
  void aPdfWithAPasswordIsRefused() throws Exception {
    byte[] pdf;
    try (PDDocument document = Loader.loadPDF(TestPdfs.pdfA2b())) {
      document.protect(new org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy("owner",
                                                                                         "user",
                                                                                         new org.apache.pdfbox.pdmodel.encryption.AccessPermission()));
      var out = new ByteArrayOutputStream();
      document.save(out);
      pdf = out.toByteArray();
    }
    var e = assertThrows(IllegalArgumentException.class,
                         () -> PANIOLO.read(pdf));
    assertTrue(e.getMessage()
                .contains("Password"),
               e.getMessage());
    assertFalse(PANIOLO.isEInvoice(pdf));
    assertFalse(PANIOLO.validate(pdf)
                       .isValid());
  }

  @Test
  void theNameOfAnAttachmentHasNoPath()
      throws Exception {
    for (String path : List.of("../../../../tmp/page.html",
                               "..\\..\\page.html",
                               "/tmp/page.html")) {
      byte[] pdf = pdf("notes.txt",
                       document -> {
                         var file = file(document,
                                         "notes.txt");
                         file.setString(COSName.UF,
                                        path);
                         file.setString(COSName.F,
                                        path);
                       });
      assertEquals(List.of("page.html"),
                   PANIOLO.attachments(pdf)
                          .stream()
                          .map(PdfAttachment::fileName)
                          .toList(),
                   path);
    }
  }
}
