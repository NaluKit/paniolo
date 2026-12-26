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
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static io.github.nalukit.paniolo.pdfa.RawPdf.FLATE;
import static io.github.nalukit.paniolo.pdfa.RawPdf.deflated;
import static io.github.nalukit.paniolo.pdfa.RawPdf.repeated;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The PDF/A check of a PDF whose contents expand beyond the heap of this test or are nested too
 * deeply: the validation reports the document and stays usable.
 */
class PdfaContentLimitsTest {
  private static final Paniolo  PANIOLO  = Paniolo.create();
  private static final Duration LIMIT    = Duration.ofSeconds(2);
  private static final byte[]   CONTENT  = repeated("q Q ",
                                                    600);
  private static final byte[]   SPACES   = repeated(" ",
                                                    600);
  private static final String   IMAGE    = "/Type/XObject/Subtype/Image/Width 1/Height 1" + FLATE;
  private static final String   METADATA = """
      <x:xmpmeta xmlns:x='adobe:ns:meta/'><rdf:RDF xmlns:rdf='http://www.w3.org/1999/02/22-rdf-syntax-ns#'>
      <rdf:Description rdf:about='' xmlns:pdfaid='http://www.aiim.org/pdfa/ns/id/'>
      <pdfaid:part>3</pdfaid:part><pdfaid:conformance>B</pdfaid:conformance>@</rdf:Description></rdf:RDF></x:xmpmeta>""";

  /**
   * Control: a valid invoice passes, and the small PDF of these tests is checked. It also compiles
   * the rules before time is measured.
   */
  @BeforeAll
  static void otherPdfsAreChecked() {
    assertTheValidInvoicePasses();
    assertTrue(pdfaRules(page("/Contents 5 0 R",
                              "/Metadata 4 0 R").stream(5,
                                                        FLATE,
                                                        deflated("q Q".getBytes(StandardCharsets.ISO_8859_1)))
                                                .withTable()).stream()
                                                             .noneMatch(rule -> rule.equals("PDFA-LIMIT") || rule.equals("PDFA-PARSE") || rule.equals("PDFA-MEMORY")));
  }

  private static void assertTheValidInvoicePasses() {
    var result = PANIOLO.validate(PANIOLO.toFacturX(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                                            InvoiceTypeCode.CODE_380)
                                                                   .build(),
                                                    FacturXProfile.EN16931));
    assertTrue(result.isValid(),
               () -> result.messages()
                           .toString());
  }

  private static List<String> pdfaRules(byte[] pdf) {
    return PANIOLO.validate(pdf)
                  .messages(ValidationMessage.Stage.PDF_A)
                  .stream()
                  .map(ValidationMessage::ruleId)
                  .toList();
  }

  private static RawPdf page(String page,
                             String catalog) {
    return new RawPdf().object(1,
                               "<</Type/Catalog/Pages 2 0 R" + catalog + ">>")
                       .object(2,
                               "<</Type/Pages/Kids[3 0 R]/Count 1>>")
                       .object(3,
                               "<</Type/Page/Parent 2 0 R/MediaBox[0 0 100 100]" + page + ">>")
                       .stream(4,
                               "/Type/Metadata/Subtype/XML",
                               metadata(""));
  }

  private static byte[] metadata(String more) {
    return metadataText(more).getBytes(StandardCharsets.UTF_8);
  }

  private static String metadataText(String more) {
    return METADATA.replace("@",
                            more);
  }

  private static byte[] contents(String page,
                                 String entries) {
    return page(page,
                "/Metadata 4 0 R").stream(5,
                                          entries,
                                          CONTENT)
                                  .object(7,
                                          "[5 0 R]")
                                  .withTable();
  }

  record Sample(String name, Supplier<byte[]> pdf) {
    @Override
    public String toString() {
      return name;
    }
  }

  static List<Sample> large() {
    return List.of(new Sample("page contents",
                              () -> contents("/Contents 5 0 R",
                                             FLATE)),
                   new Sample("page contents compressed twice",
                              () -> page("/Contents 5 0 R",
                                         "/Metadata 4 0 R").stream(5,
                                                                   "/Filter[/FlateDecode/FlateDecode]",
                                                                   deflated(CONTENT))
                                                           .withTable()),
                   new Sample("page contents that say they are an image",
                              () -> contents("/Contents 5 0 R",
                                             IMAGE)),
                   new Sample("the same in an array",
                              () -> contents("/Contents[5 0 R]",
                                             IMAGE)),
                   new Sample("the same, also used as an image",
                              () -> contents("/Contents 5 0 R/Resources<</XObject<</I 5 0 R>>>>",
                                             IMAGE)),
                   new Sample("the same with the page as its own resources",
                              () -> contents("/Contents 5 0 R/Resources<</XObject 3 0 R>>",
                                             IMAGE)),
                   new Sample("the same with one array for contents and resources",
                              () -> contents("/Contents 7 0 R/Resources<</XObject 7 0 R>>",
                                             IMAGE)),
                   new Sample("metadata",
                              () -> page("",
                                         "/Metadata 5 0 R").stream(5,
                                                                   "/Type/Metadata/Subtype/XML" + FLATE,
                                                                   SPACES)
                                                           .withTable()),
                   new Sample("metadata that say they are an image",
                              () -> page("/Resources<</XObject<</I 5 0 R>>>>",
                                         "/Metadata 5 0 R").stream(5,
                                                                   IMAGE,
                                                                   SPACES)
                                                           .withTable()),
                   new Sample("a predictor with large rows",
                              () -> page("/Contents 5 0 R",
                                         "/Metadata 4 0 R").stream(5,
                                                                   "/DecodeParms<</Predictor 12/Columns 2000000000>>" + FLATE,
                                                                   deflated(new byte[100]))
                                                           .withTable()));
  }

  static List<Sample> full() {
    return List.of(new Sample("a page with 8 MB of operators",
                              () -> page("/Contents 5 0 R",
                                         "/Metadata 4 0 R").stream(5,
                                                                   FLATE,
                                                                   repeated("q Q ",
                                                                            8))
                                                           .withTable()),
                   new Sample("a page with 8 MB of numbers",
                              () -> page("/Contents 5 0 R",
                                         "/Metadata 4 0 R").stream(5,
                                                                   FLATE,
                                                                   repeated("1 ",
                                                                            8))
                                                           .withTable()));
  }

  static List<Sample> metadata() {
    String list = metadataText("<pdfaid:x><rdf:Bag>" + "<rdf:li>a</rdf:li>".repeat(300_000) + "</rdf:Bag></pdfaid:x>");
    return List.of(new Sample("metadata with a long list",
                              () -> metadata(list,
                                             StandardCharsets.UTF_8)),
                   new Sample("the same in UTF-16",
                              () -> metadata("\uFEFF" + list,
                                             StandardCharsets.UTF_16BE)),
                   new Sample("metadata of many objects",
                              () -> {
                                var kids = page("",
                                                "/Metadata 5 0 R").stream(5,
                                                                          "/Type/Metadata/Subtype/XML" + FLATE,
                                                                          deflated(metadata("<pdfaid:x><rdf:Bag>" + "<rdf:li>a</rdf:li>".repeat(5_000) + "</rdf:Bag></pdfaid:x>")));
                                for (int object = 10; object < 30; object++) {
                                  kids.object(object,
                                              "<</Metadata 5 0 R>>");
                                }
                                return kids.withTable();
                              }));
  }

  private static byte[] metadata(String text,
                                 java.nio.charset.Charset encoding) {
    return page("",
                "/Metadata 5 0 R").stream(5,
                                          "/Type/Metadata/Subtype/XML" + FLATE,
                                          deflated(text.getBytes(encoding)))
                                  .withTable();
  }

  static List<Sample> nested() {
    int levels = 200_000;
    return List.of(new Sample("an array",
                              () -> page("/X 5 0 R",
                                         "/Metadata 4 0 R").object(5,
                                                                   "[".repeat(levels) + "]".repeat(levels))
                                                           .withTable()),
                   new Sample("resources",
                              () -> page("/Resources 5 0 R",
                                         "/Metadata 4 0 R").object(5,
                                                                   "<</A ".repeat(levels) + "1" + ">>".repeat(levels))
                                                           .withTable()),
                   new Sample("page contents",
                              () -> page("/Contents 5 0 R",
                                         "/Metadata 4 0 R").stream(5,
                                                                   "",
                                                                   ("[".repeat(levels) + "]".repeat(levels) + " 0 d").getBytes(StandardCharsets.ISO_8859_1))
                                                           .withTable()));
  }

  @ParameterizedTest
  @MethodSource({ "large",
                  "full",
                  "metadata" })
  void aPdfBeyondALimitIsInvalid(Sample sample) {
    assertCannotBeChecked(sample,
                          "PDFA-LIMIT");
  }

  @ParameterizedTest
  @MethodSource("nested")
  void aPdfWithNestedContentIsInvalid(Sample sample) {
    assertCannotBeChecked(sample,
                          "PDFA-PARSE");
  }

  private static void assertCannotBeChecked(Sample sample,
                                            String rule) {
    byte[] pdf    = sample.pdf()
                          .get();
    var    result = assertTimeoutPreemptively(LIMIT,
                                              () -> PANIOLO.validate(pdf));
    assertFalse(result.isValid());
    assertTrue(result.messages(ValidationMessage.Stage.PDF_A)
                     .stream()
                     .anyMatch(message -> message.ruleId()
                                                 .equals(rule) && message.severity() == Severity.FATAL),
               () -> result.messages()
                           .toString());
    assertFalse(PANIOLO.isEInvoice(pdf));
  }

  /**
   * Depending on the Java version, the XML parser refuses the metadata or veraPDF gives up reading
   * them; the PDF is invalid either way.
   */
  @Test
  void aPdfWithNestedMetadataIsInvalid() {
    byte[] pdf = page("",
                      "/Metadata 5 0 R").stream(5,
                                                "/Type/Metadata/Subtype/XML",
                                                metadata("<pdfaid:x>" + "<rdf:Bag><rdf:li>".repeat(20_000) + "</rdf:li></rdf:Bag>".repeat(20_000) + "</pdfaid:x>"))
                                        .withTable();
    var result = assertTimeoutPreemptively(LIMIT,
                                           () -> PANIOLO.validate(pdf));
    var rules = result.messages(ValidationMessage.Stage.PDF_A)
                      .stream()
                      .map(ValidationMessage::ruleId)
                      .toList();
    assertFalse(result.isValid());
    assertTrue(rules.contains("PDFA-LIMIT") || rules.contains("PDFA-PARSE") || rules.contains("PDFA-NOT-DECLARED"),
               rules::toString);
  }

  /**
   * Contents within the limit can still need more memory than is left, because veraPDF keeps an
   * object for each operator.
   */
  @Test
  void aCheckWithoutEnoughMemoryIsReported() {
    var runtime = Runtime.getRuntime();
    assumeTrue(runtime.maxMemory() <= 1L << 30,
               "needs the small heap of the limit tests");
    byte[] pdf = page("/Contents 5 0 R",
                      "/Metadata 4 0 R").stream(5,
                                                FLATE,
                                                repeated("q Q ",
                                                         3))
                                        .withTable();
    assertFalse(pdfaRules(pdf).contains("PDFA-MEMORY"));
    System.gc();
    var used = new ArrayList<byte[]>();
    while (runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory() > 60L << 20) {
      used.add(new byte[1 << 20]);
    }
    var rules = assertTimeoutPreemptively(Duration.ofSeconds(20),
                                          () -> pdfaRules(pdf));
    assertTrue(rules.contains("PDFA-MEMORY"),
               () -> rules + " with " + used.size() + " MB in use");
    used.clear();
    assertTheValidInvoicePasses();
  }

  /**
   * Five images of 143 MB each, as in a scan at a high resolution.
   */
  @Test
  void aLargeScanIsChecked() {
    byte[] pixels = repeated("\0",
                             143);
    var    names  = new StringBuilder();
    var    pdf    = page("/Contents 5 0 R/Resources 6 0 R",
                         "/Metadata 4 0 R");
    for (int image = 10; image < 15; image++) {
      names.append("/I")
           .append(image)
           .append(' ')
           .append(image)
           .append(" 0 R");
      pdf.stream(image,
                 "/Type/XObject/Subtype/Image/ColorSpace/DeviceGray/BitsPerComponent 8/Width 16384/Height 9152" + FLATE,
                 pixels);
    }
    byte[] scan = pdf.stream(5,
                             "",
                             "/I10 Do /I11 Do /I12 Do /I13 Do /I14 Do".getBytes(StandardCharsets.ISO_8859_1))
                     .object(6,
                             "<</XObject<<" + names + ">>>>")
                     .withTable();
    var rules = assertTimeoutPreemptively(Duration.ofSeconds(60),
                                          () -> pdfaRules(scan));
    assertEquals(List.of(),
                 rules.stream()
                      .filter(rule -> rule.equals("PDFA-LIMIT") || rule.equals("PDFA-PARSE") || rule.equals("PDFA-MEMORY"))
                      .toList());
    assertTrue(rules.stream()
                    .anyMatch(rule -> rule.startsWith("PDFA-3B-")),
               rules::toString);
  }
}
