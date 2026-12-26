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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;

import static io.github.nalukit.paniolo.facturx.RawPdf.FLATE;
import static io.github.nalukit.paniolo.facturx.RawPdf.repeated;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The size of the contents of a PDF whose PDF/A conformance is checked: every use counts.
 */
class PageContentsLimitsTest {
  private static final Duration LIMIT = Duration.ofSeconds(2);

  private static ContentItems count(String content) {
    var items = new ContentItems(1_000,
                                 "too many");
    // Byte by byte and at once is the same.
    byte[] bytes = content.getBytes(StandardCharsets.ISO_8859_1);
    items.write(bytes,
                0,
                bytes.length);
    items.close();
    var single = new ContentItems(1_000,
                                  "too many");
    for (byte b : bytes) {
      single.write(b);
    }
    single.close();
    assertEquals(items.items(),
                 single.items());
    return items;
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|',
             quoteCharacter = '"',
             textBlock = """
                 q Q                        | 2
                 1 0 0 1 5.5 -7 cm          | 7
                 /F1 12 Tf                  | 3
                 (abc) Tj                   | 6
                 (a\\)(b)) Tj               | 9
                 <414243> Tj                | 8
                 [(a) 5 (b)] TJ             | 10
                 /F1<</A/B>>BDC             | 7
                 % q q                      | 3
                 q1Q1                       | 4
                 1-1--1                     | 4
                 0 0 d0 1 0 0 0 1 1d1       | 10
                 q% q q                     | 3
                 [<<4142>>] TJ              | 7
                 <~ab~> Tj                  | 6
                 """)
  void theItemsOfAContentStreamAreCounted(String content,
                                          long expected) {
    assertEquals(expected,
                 count(content).items());
  }

  @Test
  void theUsedResourcesAreCounted() {
    var uses = count("/A Do q /A Do Q /B#20c Do (/D Do) Tj % /E Do\n/F 1 Tf /P scn 0.5 scn /G gs/A Do").uses();
    assertEquals(java.util.Map.of(new ContentItems.Use(ContentItems.Kind.X_OBJECT,
                                                       "A"),
                                  3,
                                  new ContentItems.Use(ContentItems.Kind.X_OBJECT,
                                                       "B c"),
                                  1,
                                  new ContentItems.Use(ContentItems.Kind.PATTERN,
                                                       "P"),
                                  1,
                                  new ContentItems.Use(ContentItems.Kind.GRAPHICS_STATE,
                                                       "G"),
                                  1),
                 uses);
  }

  @Test
  void theShownCharactersAreCounted() {
    var shown = count("(a) Tj /F 1 Tf (ab\\141\\)) Tj q /G 1 Tf <61 6> Tj Q [(a) -1 (\\n)] TJ").shown();
    assertEquals(java.util.Map.of(new ContentItems.Shown("",
                                                         'a'),
                                  1,
                                  new ContentItems.Shown("F",
                                                         'a'),
                                  3,
                                  new ContentItems.Shown("F",
                                                         'b'),
                                  1,
                                  new ContentItems.Shown("F",
                                                         ')'),
                                  1,
                                  new ContentItems.Shown("F",
                                                         '\n'),
                                  1,
                                  new ContentItems.Shown("G",
                                                         'a'),
                                  1,
                                  new ContentItems.Shown("G",
                                                         0x60),
                                  1),
                 shown);
  }

  /**
   * The bytes of an inline image are no operators; the operators behind it count again.
   */
  @ParameterizedTest
  @ValueSource(strings = { "BI /W 1 /H 1 ID /X Do (( EI /A Do",
                           "BI ID /X Do (EI /A Do",
                           "BI IDEI /A Do",
                           "BI ID /X Do EI % comment\n/A Do",
                           "BI ID /X Do EI q /A Do",
                           "BI ID /X Do EI true /A Do",
                           // no operator follows, so the image goes on
                           "BI ID /X Do EI x /X Do EI /A Do",
                           "BI ID /X Do EI xEI /A Do",
                           // the image is not shorter than it states
                           "BI /L 20 ID /X Do EI /X Do 9012 EI /A Do",
                           "BI /Length 20/L 8 ID /X Do EI /A Do",
                           "ID /X Do EI /A Do" })
  void anInlineImageEndsWithItsOperator(String content) {
    var uses = count(content).uses();
    assertEquals(java.util.Map.of(new ContentItems.Use(ContentItems.Kind.X_OBJECT,
                                                       "A"),
                                  1),
                 uses);
  }

  private static RawPdf document(int pages,
                                 String page) {
    var kids = new StringBuilder();
    var pdf  = new RawPdf().object(1,
                                   "<</Type/Catalog/Pages 2 0 R>>");
    for (int i = 0; i < pages; i++) {
      kids.append(100 + i)
          .append(" 0 R ");
      pdf.object(100 + i,
                 "<</Type/Page/Parent 2 0 R/MediaBox[0 0 100 100]" + page + ">>");
    }
    return pdf.object(2,
                      "<</Type/Pages/Kids[" + kids + "]/Count " + pages + ">>");
  }

  private static byte[] bytes(String content) {
    return content.getBytes(StandardCharsets.ISO_8859_1);
  }

  /**
   * Contents that use a resource several times, which uses the next one, and so on.
   */
  private static RawPdf levels(String use,
                               int times,
                               String kind,
                               String entries) {
    var pdf = document(1,
                       "/Contents 10 0 R/Resources<</" + kind + "<</N 11 0 R>>>>");
    for (int level = 0; level < 7; level++) {
      pdf.stream(10 + level,
                 level == 0 ?
                 "" :
                 entries + "/Resources<</" + kind + "<</N " + (11 + level) + " 0 R>>>>",
                 bytes(use.repeat(times)));
    }
    return pdf.stream(17,
                      entries,
                      bytes("q Q"));
  }

  /**
   * A page with a font that has a large glyph for "a" and a small one for "b".
   */
  private static byte[] glyphs(String contents) {
    return document(1,
                    "/Contents 10 0 R/Resources<</Font<</F 11 0 R/G 14 0 R>>>>").stream(10,
                                                                                        "",
                                                                                        bytes(contents))
                                                                                .object(11,
                                                                                        "<</Type/Font/Subtype/Type3/Encoding<</Differences[97/a/b]>>/CharProcs<</a 12 0 R/b 13 0 R>>>>")
                                                                                .stream(12,
                                                                                        "",
                                                                                        bytes("q Q ".repeat(20_000)))
                                                                                .stream(13,
                                                                                        "",
                                                                                        bytes("1 0 d0 BI /W 64 /H 64 ID " + "x".repeat(500) + " EI"))
                                                                                .object(14,
                                                                                        "<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>")
                                                                                .withTable();
  }

  record Sample(String name, String reason, Supplier<byte[]> pdf) {
    @Override
    public String toString() {
      return name;
    }
  }

  static List<Sample> large() {
    String form    = "/Type/XObject/Subtype/Form/BBox[0 0 1 1]";
    String pattern = "/PatternType 1/PaintType 1/TilingType 1/BBox[0 0 1 1]/XStep 1/YStep 1";
    return List.of(new Sample("one page",
                              "contents of a page",
                              () -> document(1,
                                             "/Contents 10 0 R").stream(10,
                                                                        FLATE,
                                                                        repeated("q Q ",
                                                                                 8))
                                                                .withTable()),
                   new Sample("one page with contents in several streams",
                              "contents of a page",
                              () -> document(1,
                                             "/Contents[" + "10 0 R ".repeat(8) + "]").stream(10,
                                                                                              FLATE,
                                                                                              repeated("q Q ",
                                                                                                       1))
                                                                                      .withTable()),
                   new Sample("a page behind a small image",
                              "contents of a page",
                              () -> document(1,
                                             "/Contents 10 0 R").stream(10,
                                                                        "",
                                                                        bytes("BI /W 1 /H 1 /BPC 8 /CS /G ID xEI " + "q Q ".repeat(2 << 20)))
                                                                .withTable()),
                   new Sample("a text that ends in the second stream",
                              "contents of a page",
                              () -> document(1,
                                             "/Contents[11 0 R 10 0 R]").stream(10,
                                                                                "",
                                                                                bytes("% ) " + "q Q ".repeat(2 << 20)))
                                                                        .stream(11,
                                                                                "",
                                                                                bytes("("))
                                                                        .withTable()),
                   new Sample("operators and numbers without spaces",
                              "contents of a page",
                              () -> document(1,
                                             "/Contents 10 0 R").stream(10,
                                                                        FLATE,
                                                                        repeated("q1Q1",
                                                                                 8))
                                                                .withTable()),
                   new Sample("many pages with the same contents and other resources",
                              "expand to more than",
                              () -> {
                                var kids = new StringBuilder();
                                var pdf  = new RawPdf().object(1,
                                                               "<</Type/Catalog/Pages 2 0 R>>");
                                for (int i = 0; i < 1_000; i++) {
                                  kids.append(100 + i)
                                      .append(" 0 R ");
                                  pdf.object(100 + i,
                                             "<</Type/Page/Parent 2 0 R/MediaBox[0 0 100 100]/Contents 10 0 R/Resources<</Font<<>>>>>>");
                                }
                                return pdf.object(2,
                                                  "<</Type/Pages/Kids[" + kids + "]/Count 1000>>")
                                          .stream(10,
                                                  FLATE,
                                                  repeated("0".repeat(63) + " ",
                                                           1))
                                          .withTable();
                              }),
                   new Sample("the text of one page",
                              "contents of a page",
                              () -> document(1,
                                             "/Contents 10 0 R").stream(10,
                                                                        FLATE,
                                                                        repeated("(abcdefgh) Tj ",
                                                                                 8))
                                                                .withTable()),
                   new Sample("many pages with the same contents",
                              "contents of the pages",
                              () -> document(1_000,
                                             "/Contents 10 0 R").stream(10,
                                                                        FLATE,
                                                                        repeated("q Q ",
                                                                                 1))
                                                                .withTable()),
                   new Sample("forms in forms",
                              "contents of a page",
                              () -> levels("/N Do ",
                                           12,
                                           "XObject",
                                           form).withTable()),
                   new Sample("patterns in patterns",
                              "contents of a page",
                              () -> levels("/N scn ",
                                           12,
                                           "Pattern",
                                           pattern).withTable()),
                   new Sample("glyphs",
                              "contents of a page",
                              () -> glyphs("/F 1 Tf " + "(a) Tj ".repeat(100))),
                   new Sample("glyphs without a font in the contents",
                              "contents of a page",
                              () -> glyphs("(" + "a".repeat(100) + ") Tj")),
                   new Sample("characters of many fonts",
                              "different resources or characters",
                              () -> {
                                var text = new StringBuilder();
                                for (int font = 0; font < 1_100; font++) {
                                  text.append("/F")
                                      .append(font)
                                      .append(" 1 Tf (");
                                  for (int code = 128; code < 228; code++) {
                                    text.append((char) code);
                                  }
                                  text.append(") Tj ");
                                }
                                return glyphs(text.toString());
                              }),
                   new Sample("characters of many fonts in nested forms",
                              "nested contents",
                              () -> {
                                var text = new StringBuilder();
                                for (int font = 0; font < 900; font++) {
                                  text.append("/F")
                                      .append(font)
                                      .append(" 1 Tf (");
                                  for (int code = 128; code < 228; code++) {
                                    text.append((char) code);
                                  }
                                  text.append(") Tj ");
                                }
                                return levels(text + "/N Do ",
                                              1,
                                              "XObject",
                                              form).withTable();
                              }),
                   new Sample("the appearance of an annotation",
                              "contents of a page",
                              () -> document(1,
                                             "/Annots[<</AP<</N 10 0 R>>>>]").stream(10,
                                                                                     form + FLATE,
                                                                                     repeated("q Q ",
                                                                                              8))
                                                                             .withTable()),
                   new Sample("a chain of forms",
                              "100 levels",
                              () -> {
                                var pdf = document(1,
                                                   "/Contents 1000 0 R/Resources<</XObject<</N 1001 0 R>>>>");
                                for (int level = 0; level < 200; level++) {
                                  pdf.stream(1000 + level,
                                             form + "/Resources<</XObject<</N " + (1001 + level) + " 0 R>>>>",
                                             bytes("/N Do"));
                                }
                                return pdf.withTable();
                              }),
                   new Sample("a font program of many fonts",
                              "uses repeatedly",
                              () -> {
                                var pdf = document(1,
                                                   "").stream(10,
                                                              FLATE,
                                                              repeated(" ",
                                                                       10));
                                for (int font = 0; font < 20; font++) {
                                  pdf.object(200 + font,
                                             "<</Type/FontDescriptor/FontFile2 10 0 R>>");
                                }
                                return pdf.withTable();
                              }),
                   new Sample("an embedded file that is a font program as well",
                              "uses repeatedly",
                              () -> embedded(100,
                                             1,
                                             "/F 10 0 R/UF 10 0 R").object(300,
                                                                           "<</Type/FontDescriptor/FontFile2 10 0 R>>")
                                                                   .object(301,
                                                                           "<</Type/FontDescriptor/FontFile2 10 0 R>>")
                                                                   .withTable()),
                   new Sample("a font program among the entries of an embedded file",
                              "uses repeatedly",
                              () -> embedded(100,
                                             3,
                                             "/FontFile2 10 0 R").withTable()),
                   new Sample("entries of an embedded file that are resources as well",
                              "uses repeatedly",
                              () -> {
                                var pdf = document(1,
                                                   "").stream(10,
                                                              FLATE,
                                                              repeated(" ",
                                                                       100));
                                for (int file = 0; file < 3; file++) {
                                  pdf.object(200 + file,
                                             "<</F 10 0 R>>")
                                     .object(300 + file,
                                             "<</Type/Filespec/EF " + (200 + file) + " 0 R>>")
                                     .object(400 + file,
                                             "<</XObject " + (200 + file) + " 0 R>>");
                                }
                                return pdf.withTable();
                              }),
                   new Sample("embedded files beyond the limit of all contents",
                              "contents of the PDF expand",
                              () -> {
                                var pdf = document(1,
                                                   "");
                                for (int file = 0; file < 6; file++) {
                                  pdf.stream(10 + file,
                                             FLATE,
                                             repeated(" ",
                                                      100))
                                     .object(200 + file,
                                             "<</Type/Filespec/EF<</F " + (10 + file) + " 0 R/UF " + (10 + file) + " 0 R>>>>");
                                }
                                return pdf.withTable();
                              }));
  }

  /**
   * One file with several file specifications.
   */
  private static RawPdf embedded(int megabytes,
                                 int specifications,
                                 String entries) {
    var pdf = document(1,
                       "").stream(10,
                                  FLATE,
                                  repeated(" ",
                                           megabytes));
    for (int i = 0; i < specifications; i++) {
      pdf.object(200 + i,
                 "<</Type/Filespec/EF<<" + entries + ">>>>");
    }
    return pdf;
  }

  @ParameterizedTest
  @MethodSource("large")
  void contentsBeyondTheLimitAreRefused(Sample sample) {
    byte[] pdf      = sample.pdf()
                            .get();
    var    findings = assertTimeoutPreemptively(LIMIT,
                                                () -> new PdfBoxFacturXSupport().checkBeforePdfa(pdf));
    assertEquals(1,
                 findings.size());
    assertTrue(findings.get(0)
                       .message()
                       .contains(sample.reason()),
               () -> findings.get(0)
                             .message());
  }

  /**
   * An image of three megabytes with every byte value, in which the end of an image seems to occur.
   */
  private static byte[] largeImage() {
    byte[] data = new byte[3 << 20];
    new java.util.Random(1).nextBytes(data);
    byte[] end = bytes(" EI x");
    for (int i = 0; i < data.length - end.length; i += 100_000) {
      System.arraycopy(end,
                       0,
                       data,
                       i,
                       end.length);
    }
    var content = new java.io.ByteArrayOutputStream();
    content.writeBytes(bytes("q BI /W 1024 /H 1024 /BPC 8 /CS /RGB ID "));
    content.writeBytes(data);
    content.writeBytes(bytes(" EI Q"));
    return content.toByteArray();
  }

  static List<Sample> usual() {
    String form = "/Type/XObject/Subtype/Form/BBox[0 0 1 1]";
    return List.of(new Sample("a large image in the contents",
                              "",
                              () -> document(1,
                                             "/Contents 10 0 R").stream(10,
                                                                        "",
                                                                        largeImage())
                                                                .withTable()),
                   new Sample("a full page",
                              "",
                              () -> document(1,
                                             "/Contents 10 0 R").stream(10,
                                                                        FLATE,
                                                                        repeated("q Q ",
                                                                                 3))
                                                                .withTable()),
                   new Sample("a hundred pages with the same contents",
                              "",
                              () -> document(90,
                                             "/Contents 10 0 R").stream(10,
                                                                        FLATE,
                                                                        repeated("q Q ",
                                                                                 1))
                                                                .withTable()),
                   new Sample("a form on many pages",
                              "",
                              () -> document(800,
                                             "/Contents 10 0 R/Resources<</XObject<</N 11 0 R>>>>").stream(10,
                                                                                                           "",
                                                                                                           bytes("/N Do"))
                                                                                                   .stream(11,
                                                                                                           form,
                                                                                                           bytes("q Q ".repeat(10_000)))
                                                                                                   .withTable()),
                   new Sample("a page of small glyphs",
                              "",
                              () -> glyphs("/F 1 Tf (a) Tj " + ("/F 1 Tf (" + "b".repeat(80) + ") Tj ").repeat(100) + "/G 1 Tf (" + "a".repeat(8_000) + ") Tj")),
                   new Sample("a form that uses itself",
                              "",
                              () -> document(1,
                                             "/Contents 10 0 R/Resources<</XObject<</N 11 0 R>>>>").stream(10,
                                                                                                           "",
                                                                                                           bytes("/N Do"))
                                                                                                   .stream(11,
                                                                                                           form,
                                                                                                           bytes("/N Do /N Do"))
                                                                                                   .withTable()),
                   new Sample("a page tree with a cycle",
                              "",
                              () -> document(1,
                                             "").object(100,
                                                        "<</Type/Pages/Kids[2 0 R]>>")
                                                .withTable()),
                   new Sample("a large embedded file with many specifications",
                              "",
                              () -> embedded(200,
                                             50,
                                             "/F 10 0 R/UF 10 0 R").withTable()),
                   new Sample("an image on many pages",
                              "",
                              () -> document(800,
                                             "/Contents 10 0 R/Resources<</XObject<</N 11 0 R>>>>").stream(10,
                                                                                                           "",
                                                                                                           bytes("/N Do"))
                                                                                                   .stream(11,
                                                                                                           "/Type/XObject/Subtype/Image/Width 1024/Height 8192/BitsPerComponent 8/ColorSpace/DeviceGray" + FLATE,
                                                                                                           repeated("\0",
                                                                                                                    8))
                                                                                                   .withTable()));
  }

  @ParameterizedTest
  @MethodSource("usual")
  void contentsWithinTheLimitArePassedOn(Sample sample) {
    byte[] pdf = sample.pdf()
                       .get();
    assertEquals(List.of(),
                 assertTimeoutPreemptively(LIMIT,
                                           () -> new PdfBoxFacturXSupport().checkBeforePdfa(pdf)));
  }

  @Test
  void aContentStreamIsNotReadBeyondTheLimit() {
    var    items = new ContentItems(1_000,
                                    "too many");
    byte[] part  = bytes("q ".repeat(600));
    items.write(part,
                0,
                part.length);
    assertEquals("too many",
                 assertThrows(StreamTooLargeException.class,
                              () -> items.write(part,
                                                0,
                                                part.length)).getMessage());
  }
}
