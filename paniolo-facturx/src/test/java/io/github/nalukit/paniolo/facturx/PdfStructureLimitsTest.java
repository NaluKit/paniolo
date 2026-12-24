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
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.xml.ReadMode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static io.github.nalukit.paniolo.facturx.RawPdf.FLATE;
import static io.github.nalukit.paniolo.facturx.RawPdf.deflated;
import static io.github.nalukit.paniolo.facturx.RawPdf.repeated;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The streams with the structure of a PDF, object streams and cross-reference streams, are decoded
 * when it is opened. A small file whose structure expands beyond the heap of this test is refused by
 * every method, also if the file is damaged and PDFBox repairs it.
 */
class PdfStructureLimitsTest {
  private static final Paniolo  PANIOLO = Paniolo.create();
  private static final int      LARGE   = 600;
  private static final byte[]   XML     = PANIOLO.toBytes(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                                                  InvoiceTypeCode.CODE_380)
                                                                         .build(),
                                                          InvoiceSyntax.CII);

  /**
   * Control: the same file with a small structure is an invoice, whatever way it is written. It also
   * loads the classes before time is measured.
   */
  @BeforeAll
  static void theSmallPdfIsAnInvoice() {
    for (byte[] pdf : List.of(invoice(true).withTable(),
                              invoice(true).withStream("/Type/XRef",
                                                       Map.of()),
                              invoice(true).withStream("",
                                                       Map.of()),
                              catalogInStream(new byte[0]),
                              invoice(true).write("startxref\n7\n%%EOF\n")
                                           .bytes())) {
      assertTrue(PANIOLO.isEInvoice(pdf));
      assertArrayEquals(XML,
                        PANIOLO.extractXml(pdf));
      assertFalse(PANIOLO.validate(pdf)
                         .messages()
                         .stream()
                         .anyMatch(message -> message.ruleId()
                                                     .equals("FX-NOT-PDF")));
    }
  }

  private static final String CATALOG = "<</Type/Catalog/Pages 2 0 R/AF[4 0 R]/Names<</EmbeddedFiles<</Names[(factur-x.xml)4 0 R]>>>>>>";

  /**
   * A PDF with an embedded invoice, up to the last object; the catalog is left out on demand.
   */
  private static RawPdf invoice(boolean catalog) {
    var pdf = new RawPdf();
    if (catalog) {
      pdf.object(1,
                 CATALOG);
    }
    return pdf.object(2,
                      "<</Type/Pages/Kids[3 0 R]/Count 1>>")
              .object(3,
                      "<</Type/Page/Parent 2 0 R/MediaBox[0 0 100 100]>>")
              .object(4,
                      "<</Type/Filespec/F(factur-x.xml)/UF(factur-x.xml)/AFRelationship/Alternative/EF<</F 5 0 R/UF 5 0 R>>>>")
              .stream(5,
                      "/Type/EmbeddedFile/Subtype/text#2Fxml" + FLATE,
                      deflated(XML));
  }

  private static byte[] catalogInStream(byte[]... rest) {
    byte[][] parts = new byte[rest.length + 1][];
    parts[0] = ("1 0 " + CATALOG).getBytes(StandardCharsets.ISO_8859_1);
    System.arraycopy(rest,
                     0,
                     parts,
                     1,
                     rest.length);
    return invoice(false).stream(6,
                                 "/Type/ObjStm/N 1/First 4" + FLATE,
                                 deflated(parts))
                         .withStream("/Type/XRef",
                                     Map.of(1,
                                            6));
  }

  /**
   * A megabyte again and again; the array holds the same block, so it needs no memory.
   */
  private static byte[][] large(String text,
                                int megabytes) {
    byte[][] parts = new byte[megabytes][];
    java.util.Arrays.fill(parts,
                          text.repeat((1 << 20) / text.length())
                              .getBytes(StandardCharsets.ISO_8859_1));
    return parts;
  }

  /**
   * An array of many elements in each of several object streams, which the catalog refers to.
   */
  private static byte[] dense(String element,
                              int streams,
                              int megabytes) {
    var references = new StringBuilder();
    var compressed = new java.util.HashMap<Integer, Integer>();
    var parts      = new ArrayList<byte[]>();
    var pdf        = new RawPdf();
    for (int i = 0; i < streams; i++) {
      references.append(20 + i)
                .append(" 0 R ");
      parts.clear();
      parts.add(((20 + i) + " 0 [").getBytes(StandardCharsets.ISO_8859_1));
      parts.addAll(List.of(large(element,
                                 megabytes)));
      parts.add("]".getBytes(StandardCharsets.ISO_8859_1));
      pdf.stream(10 + i,
                 "/Type/ObjStm/N 1/First 5" + FLATE,
                 deflated(parts.toArray(byte[][]::new)));
      compressed.put(20 + i,
                     10 + i);
    }
    return pdf.object(1,
                      "<</Type/Catalog/Pages 2 0 R/AF[" + references + "]>>")
              .object(2,
                      "<</Type/Pages/Kids[]/Count 0>>")
              .withStream("/Type/XRef",
                          compressed);
  }

  record Sample(String name, Supplier<byte[]> pdf) {
    @Override
    public String toString() {
      return name;
    }
  }

  static List<Sample> large() {
    return List.of(new Sample("object stream with the catalog",
                              () -> catalogInStream(large(" ",
                                                          LARGE))),
                   new Sample("object stream with an associated file",
                              () -> dense(" ",
                                          1,
                                          LARGE)),
                   new Sample("cross-reference stream",
                              () -> invoice(true).withStream("/Type/XRef",
                                                             Map.of(),
                                                             large("\0",
                                                                   LARGE))),
                   new Sample("object stream of a file without cross-references",
                              () -> invoice(true).stream(6,
                                                         "/Type/ObjStm/N 1/First 4" + FLATE,
                                                         repeated("7 0 ",
                                                                  LARGE))
                                                 .write("startxref\n7\n%%EOF\n")
                                                 .bytes()));
  }

  static List<Sample> dense() {
    return List.of(new Sample("many small dictionaries",
                              () -> dense("<<>>",
                                          4,
                                          15)),
                   new Sample("many small numbers",
                              () -> dense("1.5 ",
                                          8,
                                          7)),
                   new Sample("many object streams below the limit of one",
                              () -> dense("300 ",
                                          8,
                                          15)));
  }

  @ParameterizedTest
  @MethodSource("large")
  void aLargeStructureIsRefused(Sample sample) {
    assertRefused(sample,
                  Duration.ofSeconds(1));
  }

  /**
   * Below the limit for the size of one stream, but the objects would fill the heap.
   */
  @ParameterizedTest
  @MethodSource("dense")
  void aStructureOfTooManyObjectsIsRefused(Sample sample) {
    assertRefused(sample,
                  Duration.ofSeconds(20));
  }

  private static void assertRefused(Sample sample,
                                    Duration limit) {
    byte[] pdf = sample.pdf()
                       .get();
    assertTrue(pdf.length < 1_500_000,
               () -> pdf.length + " bytes");
    assertFalse(assertTimeoutPreemptively(limit,
                                          () -> PANIOLO.isEInvoice(pdf)));
    for (Executable call : List.<Executable>of(() -> PANIOLO.read(pdf),
                                               () -> PANIOLO.importInvoice(pdf,
                                                                           ReadMode.LENIENT),
                                               () -> PANIOLO.extractXml(pdf),
                                               () -> PANIOLO.attachments(pdf))) {
      var refused = assertTimeoutPreemptively(limit,
                                              () -> assertThrows(IllegalArgumentException.class,
                                                                 call));
      assertTrue(refused.getMessage()
                        .startsWith("The structure of the PDF "),
                 refused::getMessage);
    }
    var result = assertTimeoutPreemptively(limit,
                                           () -> PANIOLO.validate(pdf));
    assertFalse(result.isValid());
    assertTrue(result.messages()
                     .stream()
                     .anyMatch(message -> message.severity() == Severity.FATAL && message.message()
                                                                                        .startsWith("The structure of the PDF ")),
               () -> result.messages()
                           .toString());
  }

  /**
   * A predictor allocates its rows before it writes a byte; such a stream counts as damaged.
   */
  @Test
  void aLargePredictorRowOfTheStructureIsRefused() {
    byte[] pdf = invoice(false).stream(6,
                                       "/Type/ObjStm/N 1/First 4/DecodeParms<</Predictor 12/Columns 2000000000>>" + FLATE,
                                       deflated(("1 0 " + CATALOG).getBytes(StandardCharsets.ISO_8859_1)))
                               .withStream("/Type/XRef",
                                           Map.of(1,
                                                  6));
    assertFalse(assertTimeoutPreemptively(Duration.ofSeconds(1),
                                          () -> PANIOLO.isEInvoice(pdf)));
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.read(pdf));
  }

  /**
   * The end of these streams is searched for up to the end of the file.
   */
  @Test
  void aPdfWithManyStreamsWithoutEndIsRefused() {
    var pdf = new StringBuilder("%PDF-1.7\n");
    for (int number = 1; number <= 130_000; number++) {
      pdf.append(number)
         .append(" 0 obj\n<<>>\nstream\n");
    }
    byte[] content = pdf.toString()
                        .getBytes(StandardCharsets.ISO_8859_1);
    var limit = Duration.ofSeconds(3);
    assertFalse(assertTimeoutPreemptively(limit,
                                          () -> PANIOLO.isEInvoice(content)));
    assertTimeoutPreemptively(limit,
                              () -> assertThrows(IllegalArgumentException.class,
                                                 () -> PANIOLO.extractXml(content)));
    assertFalse(assertTimeoutPreemptively(limit,
                                          () -> PANIOLO.validate(content))
                    .isValid());
  }

  /**
   * Control: a damaged file whose streams have a wrong length is repaired.
   */
  @Test
  void aPdfWithoutTheLengthsOfItsStreamsIsRead() {
    byte[] pdf = new String(invoice(true).bytes(),
                            StandardCharsets.ISO_8859_1).replaceAll("/Length \\d+",
                                                                    "/Length 1")
                                                        .getBytes(StandardCharsets.ISO_8859_1);
    assertArrayEquals(XML,
                      PANIOLO.extractXml(pdf));
  }

  @Test
  void aFileSpecificationWithoutNameIsIgnored() {
    byte[] pdf = new RawPdf().object(1,
                                     "<</Type/Catalog/Pages 2 0 R/AF[<<>>]>>")
                             .object(2,
                                     "<</Type/Pages/Kids[]/Count 0>>")
                             .withTable();
    assertFalse(PANIOLO.isEInvoice(pdf));
    assertEquals(List.of(),
                 PANIOLO.attachments(pdf));
    assertFalse(PANIOLO.validate(pdf)
                       .isValid());
  }

  /**
   * PDFBox keeps the names of all PDFs in a static map. Without emptying it, these documents would
   * fill the heap of this test.
   */
  @Test
  void theNamesOfClosedDocumentsDoNotFillTheMemory() {
    for (int document = 0; document < 8; document++) {
      var names = new StringBuilder("[");
      for (int i = 0; i < 500_000; i++) {
        names.append("/N")
             .append(document)
             .append('x')
             .append(i);
      }
      byte[] pdf = invoice(true).object(7,
                                        "<</X " + names.append(']') + ">>")
                                .withTable();
      assertEquals(List.of(),
                   new PdfBoxFacturXSupport().checkBeforePdfa(pdf));
    }
  }
}
