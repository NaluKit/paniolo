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

import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static io.github.nalukit.paniolo.pdfa.RawPdf.FLATE;
import static io.github.nalukit.paniolo.pdfa.RawPdf.deflated;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The PDF/A check of documents whose fonts, character maps or references between objects are of an
 * unusual extent, which is a finding, and of documents that use them in the usual way.
 */
class PdfaWorkLimitsTest {
  private static final VeraPdfaSupport PDFA    = new VeraPdfaSupport();
  private static final Duration        LIMIT   = Duration.ofSeconds(5);
  private static final String          LOOPS   = "0 1 9999 { 0 1 9999 { 0 1 9999 { pop } for pop } for pop } for";
  private static final String          FANOUT  = "20 0 R ".repeat(10);
  private static final String          TEXT    = "BT /F 10 Tf (AB) Tj ET";
  private static final byte            END     = 14;
  private static final byte            RETURN  = 11;
  private static final byte            CALL    = 29;

  record Sample(String name, Supplier<byte[]> pdf) {
    @Override
    public String toString() {
      return name;
    }
  }

  /**
   * Compiles the rules before time is measured.
   */
  @BeforeAll
  static void compileTheRules() {
    assertChecked(document("",
                           "",
                           TEXT,
                           3).withTable());
  }

  private static List<String> rules(byte[] pdf) {
    return PDFA.validate(pdf)
               .stream()
               .map(ValidationMessage::ruleId)
               .toList();
  }

  private static void assertChecked(byte[] pdf) {
    var findings = PDFA.validate(pdf);
    assertTrue(findings.stream()
                       .noneMatch(finding -> finding.severity() == Severity.FATAL),
               findings::toString);
  }

  private static RawPdf document(String catalog,
                                 String resources,
                                 String content,
                                 int part) {
    String metadata = """
        <x:xmpmeta xmlns:x='adobe:ns:meta/'><rdf:RDF xmlns:rdf='http://www.w3.org/1999/02/22-rdf-syntax-ns#'>
        <rdf:Description rdf:about='' xmlns:pdfaid='http://www.aiim.org/pdfa/ns/id/'>
        <pdfaid:part>@</pdfaid:part><pdfaid:conformance>U</pdfaid:conformance></rdf:Description></rdf:RDF></x:xmpmeta>""".replace("@",
                                                                                                                                String.valueOf(part));
    return new RawPdf().object(1,
                               "<</Type/Catalog/Pages 2 0 R/Metadata 4 0 R" + catalog + ">>")
                       .object(2,
                               "<</Type/Pages/Kids[3 0 R]/Count 1>>")
                       .object(3,
                               "<</Type/Page/Parent 2 0 R/MediaBox[0 0 100 100]/Contents 5 0 R/Resources<<" + resources + ">>>>")
                       .stream(4,
                               "/Type/Metadata/Subtype/XML",
                               bytes(metadata))
                       .stream(5,
                               FLATE,
                               deflated(bytes(content)));
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.ISO_8859_1);
  }

  private static byte[] join(byte[]... parts) {
    var out = new ByteArrayOutputStream();
    for (byte[] part : parts) {
      out.writeBytes(part);
    }
    return out.toByteArray();
  }

  /**
   * A simple font with a program.
   */
  private static RawPdf font(String key,
                             String subtype,
                             byte[] program,
                             String more,
                             String content) {
    return document("",
                    "/Font<</F 6 0 R>>",
                    content,
                    3).object(6,
                              "<</Type/Font/Subtype/" + (key.equals("FontFile2") ?
                                                         "TrueType" :
                                                         "Type1") + "/BaseFont/ABCDEF+T/FirstChar 65/LastChar 66/Widths[500 500]" +
                              "/FontDescriptor 7 0 R/Encoding/WinAnsiEncoding" + more + ">>")
                      .object(7,
                              "<</Type/FontDescriptor/FontName/ABCDEF+T/Flags 32/FontBBox[0 0 1 1]/ItalicAngle 0/Ascent 1" +
                              "/Descent 0/CapHeight 1/StemV 1/" + key + " 8 0 R>>")
                      .stream(8,
                              subtype + FLATE,
                              deflated(program));
  }

  private static byte[] type1(String program,
                              String privatePart) {
    byte[] clear = bytes("\0\0\0\0" + privatePart);
    int    r     = 55_665;
    for (int i = 0; i < clear.length; i++) {
      int encrypted = (clear[i] & 0xFF) ^ r >> 8;
      r        = (encrypted + r) * 52_845 + 22_719 & 0xFFFF;
      clear[i] = (byte) encrypted;
    }
    return join(bytes("%!PS-AdobeFont-1.0: T\n" + program + "\ncurrentfile eexec\n"),
                clear,
                bytes("\n" + "0".repeat(64) + "\ncleartomark\n"));
  }

  private static byte[] type1(String program) {
    return type1(program,
                 "/CharStrings 0 dict dup begin");
  }

  /**
   * A font whose glyphs call the first of its global subroutines.
   */
  private static byte[] cff(byte[]... subroutines) {
    byte[] glyph   = call(0);
    byte[] start   = join(new byte[] {1,
                                      0,
                                      4,
                                      4},
                          index(bytes("ABCDEF+T")));
    byte[] end     = join(index(),
                          index(subroutines));
    int    glyphs  = start.length + index(new byte[6]).length + end.length;
    byte[] top     = join(new byte[] {29},
                          ByteBuffer.allocate(4)
                                    .putInt(glyphs)
                                    .array(),
                          new byte[] {17});
    return join(start,
                index(top),
                end,
                index(glyph,
                      glyph));
  }

  private static byte[] call(int subroutine) {
    return new byte[] {(byte) (subroutine - 107 + 139),
                       CALL};
  }

  private static byte[] index(byte[]... entries) {
    if (entries.length == 0) {
      return new byte[2];
    }
    var out    = new ByteArrayOutputStream();
    int offset = 1;
    out.writeBytes(ByteBuffer.allocate(7)
                             .putShort((short) entries.length)
                             .put((byte) 4)
                             .putInt(offset)
                             .array());
    for (byte[] entry : entries) {
      offset += entry.length;
      out.writeBytes(ByteBuffer.allocate(4)
                               .putInt(offset)
                               .array());
    }
    return join(out.toByteArray(),
                join(entries));
  }

  /**
   * A chain of subroutines, each of which calls the next one ten times.
   */
  private static byte[][] fanOut(int levels) {
    byte[][] result = new byte[levels + 1][];
    for (int i = 0; i < levels; i++) {
      byte[] call = call(i + 1);
      result[i] = join(call,
                       call,
                       call,
                       call,
                       call,
                       call,
                       call,
                       call,
                       call,
                       call);
    }
    result[levels] = new byte[] {RETURN};
    return result;
  }

  private static byte[] trueType(byte[] characters,
                                 byte[] names) {
    byte[]   metrics = {1, (byte) 0xF4, 0, 0, 1, (byte) 0xF4, 0, 0};
    byte[]   head    = new byte[54];
    byte[]   hhea    = new byte[36];
    head[18] = 4;
    hhea[35] = 2;
    String[] tags    = {"cmap", "head", "hhea", "hmtx", "maxp", "post"};
    byte[][] tables  = {characters, head, hhea, metrics, {0, 1, 0, 0, (byte) 0xFF, (byte) 0xFF}, names};
    var      header  = ByteBuffer.allocate(12 + 16 * tags.length)
                                 .putInt(0x10000)
                                 .putShort((short) tags.length)
                                 .position(12);
    int      offset  = header.capacity();
    for (int i = 0; i < tags.length; i++) {
      header.put(bytes(tags[i]))
            .putInt(0)
            .putInt(offset)
            .putInt(tables[i].length);
      offset += tables[i].length;
    }
    return join(header.array(),
                join(tables));
  }

  /**
   * Character tables that are all the same one, with ranges of all characters.
   */
  private static byte[] characters(int tables,
                                   int ranges) {
    var out = ByteBuffer.allocate(4 + 8 * tables + 16 + 8 * ranges);
    out.putShort((short) 0)
       .putShort((short) tables);
    for (int i = 0; i < tables; i++) {
      out.putShort((short) 3)
         .putShort((short) 1)
         .putInt(4 + 8 * tables);
    }
    out.putShort((short) 4)
       .putInt(0)
       .putShort((short) (2 * ranges))
       .position(out.position() + 6);
    for (int i = 0; i < ranges; i++) {
      out.putShort((short) 0xFFFF);
    }
    return out.array();
  }

  /**
   * 65,535 glyphs with the same name out of a list.
   */
  private static byte[] names(int name,
                              int count) {
    var out = ByteBuffer.allocate(34 + 2 * 65_535 + count);
    out.putInt(0x20000)
       .position(32);
    out.putShort((short) 65_535);
    for (int i = 0; i < 65_535; i++) {
      out.putShort((short) (258 + name));
    }
    return out.array();
  }

  /**
   * A font with a character map to Unicode.
   */
  private static byte[] unicode(String map,
                                String content) {
    return font("FontFile3",
                "/Subtype/Type1C",
                cff(new byte[] {END}),
                "/ToUnicode 9 0 R",
                content).stream(9,
                                FLATE,
                                deflated(bytes("begincmap /CMapName /X def " + map + " endcmap")))
                        .withTable();
  }

  private static String ranges(int count) {
    return count + " beginbfrange " + IntStream.range(1000,
                                                      1000 + count)
                                               .mapToObj(i -> String.format("<%06x><%06x><0041>",
                                                                            i,
                                                                            i))
                                               .collect(Collectors.joining()) + " endbfrange";
  }

  /**
   * Fifteen objects that all refer to the next one ten times.
   */
  private static byte[] tree(String catalog,
                             String before,
                             String after) {
    var pdf = document(catalog,
                       "/ColorSpace<</C[/Separation/X/DeviceGray 20 0 R]>>",
                       "/C cs 1 scn 0 0 1 1 re f",
                       3).object(19,
                                 "<</Type/StructTreeRoot/K 20 0 R>>");
    for (int i = 20; i < 34; i++) {
      pdf.object(i,
                 before + ((i + 1) + " 0 R ").repeat(10) + after);
    }
    return pdf.object(34,
                      "<</Type/OCG/Name(x)/FunctionType 2/Domain[0 1]/N 1>>")
              .withTable();
  }

  private static byte[] single(String catalog,
                               String object) {
    return document(catalog,
                    "",
                    "q Q",
                    3).object(20,
                              object)
                      .withTable();
  }

  static List<Sample> unusual() {
    return List.of(new Sample("subroutines that call each other very often",
                              () -> font("FontFile3",
                                         "/Subtype/Type1C",
                                         cff(fanOut(12)),
                                         "",
                                         TEXT).withTable()),
                   new Sample("a subroutine that calls itself",
                              () -> font("FontFile3",
                                         "/Subtype/Type1C",
                                         cff(call(0)),
                                         "",
                                         TEXT).withTable()),
                   new Sample("loops in a Type 1 font",
                              () -> font("FontFile",
                                         "",
                                         type1(LOOPS),
                                         "",
                                         TEXT).withTable()),
                   new Sample("a stack that doubles",
                              () -> font("FontFile",
                                         "",
                                         type1("1 " + "count copy ".repeat(40)),
                                         "",
                                         TEXT).withTable()),
                   new Sample("a subroutine with a negative length",
                              () -> font("FontFile",
                                         "",
                                         type1("",
                                               "dup /Private 8 dict dup begin /Subrs 2000000000 array dup 0 -11 RD "),
                                         "",
                                         TEXT).withTable()),
                   new Sample("character tables that overlap",
                              () -> font("FontFile2",
                                         "",
                                         trueType(characters(60_000,
                                                             30_000),
                                                  new byte[34]),
                                         "",
                                         TEXT).withTable()),
                   new Sample("names from the middle of a long list",
                              () -> font("FontFile2",
                                         "",
                                         trueType(characters(1,
                                                             1),
                                                  names(32_000,
                                                        65_000)),
                                         "",
                                         TEXT).withTable()),
                   new Sample("loops in a character map",
                              () -> unicode(LOOPS,
                                            TEXT)),
                   new Sample("a character map with very many ranges",
                              () -> unicode(ranges(210_000),
                                            TEXT)),
                   new Sample("many texts and many ranges",
                              () -> unicode(ranges(100_000),
                                            "BT /F 10 Tf (" + "AB".repeat(50_000) + ") Tj ET")),
                   new Sample("a character map that uses others again and again",
                              () -> unicode("/UniJIS-UTF16-H usecmap ".repeat(2000),
                                            TEXT)),
                   new Sample("a structure tree with shared elements",
                              () -> tree("/MarkInfo<</Marked true>>/StructTreeRoot 19 0 R",
                                         "<</Type/StructElem/S/Span/P 19 0 R/K[",
                                         "]>>")),
                   new Sample("shared arrays of layers",
                              () -> tree("/OCProperties<</OCGs[34 0 R]/D<</Order[" + FANOUT + "]>>>>",
                                         "[",
                                         "]")),
                   new Sample("shared functions",
                              () -> tree("",
                                         "<</FunctionType 3/Domain[0 1]/Bounds[.1 .2 .3 .4 .5 .6 .7 .8 .9]/Encode[" + "0 1 ".repeat(10) + "]/Functions[",
                                         "]>>")),
                   new Sample("a page tree that is its own parent",
                              () -> new RawPdf().object(1,
                                                        "<</Type/Catalog/Pages 2 0 R>>")
                                                .object(2,
                                                        "<</Type/Pages/Kids[3 0 R]/Count 1/Parent 2 0 R>>")
                                                .object(3,
                                                        "<</Type/Page/Parent 2 0 R>>")
                                                .withTable()),
                   new Sample("a structure element below itself",
                              () -> single("/MarkInfo<</Marked true>>/StructTreeRoot<</Type/StructTreeRoot/K 20 0 R>>",
                                           "<</Type/StructElem/S/P/K 20 0 R>>")),
                   new Sample("an action that follows itself",
                              () -> single("/OpenAction<</S/URI/URI(x)/Next 20 0 R>>",
                                           "[<</S/URI/URI(x)/Next 20 0 R>><</S/URI/URI(x)/Next 20 0 R>>]")),
                   new Sample("an embedded document with such a font",
                              () -> embedding(font("FontFile3",
                                                   "/Subtype/Type1C",
                                                   cff(fanOut(12)),
                                                   "",
                                                   TEXT).withTable())));
  }

  /**
   * A PDF/A-2 document with an embedded one, which has to conform to PDF/A-1 or PDF/A-2 as well.
   */
  private static byte[] embedding(byte[] document) {
    // Without an identifier the check of the embedded document would end before its fonts.
    String embedded = new String(document,
                                 StandardCharsets.ISO_8859_1).replace("<pdfaid:part>3<",
                                                                      "<pdfaid:part>2<")
                                                             .replace("<pdfaid:conformance>U<",
                                                                      "<pdfaid:conformance>B<")
                                                             .replace("/Size 1000/Root",
                                                                      "/ID[<00><00>]/Size 1000/Root");
    return document("/Names<</EmbeddedFiles<</Names[(a.pdf) 20 0 R]>>>>",
                    "",
                    "q Q",
                    2).object(20,
                              "<</Type/Filespec/F(a.pdf)/UF(a.pdf)/EF<</F 21 0 R>>>>")
                      .stream(21,
                              "/Type/EmbeddedFile/Subtype/application#2Fpdf" + FLATE,
                              deflated(bytes(embedded)))
                      .withTable();
  }

  @ParameterizedTest
  @MethodSource("unusual")
  void anUnusualExtentIsAFinding(Sample sample) {
    byte[] pdf      = sample.pdf()
                            .get();
    var    findings = assertTimeoutPreemptively(LIMIT,
                                                () -> PDFA.validate(pdf));
    assertTrue(findings.stream()
                       .anyMatch(finding -> finding.ruleId()
                                                   .equals("PDFA-PARSE") && finding.severity() == Severity.FATAL),
               findings::toString);
  }

  static List<Sample> usual() {
    return List.of(new Sample("ten levels of subroutines",
                              () -> font("FontFile3",
                                         "/Subtype/Type1C",
                                         cff(IntStream.range(0,
                                                             11)
                                                      .mapToObj(i -> i == 10 ?
                                                                     new byte[] {END} :
                                                                     call(i + 1))
                                                      .toArray(byte[][]::new)),
                                         "",
                                         TEXT).withTable()),
                   new Sample("the loop that fills an encoding",
                              () -> font("FontFile",
                                         "",
                                         type1("/Encoding 256 array 0 1 255 {1 index exch /.notdef put} for " +
                                               "dup 65 /A put ".repeat(256) + "readonly def"),
                                         "",
                                         TEXT).withTable()),
                   new Sample("tables for all characters",
                              () -> font("FontFile2",
                                         "",
                                         trueType(characters(4,
                                                             1),
                                                  names(0,
                                                        1)),
                                         "",
                                         TEXT).withTable()),
                   new Sample("a character map with all characters",
                              () -> unicode("1 begincodespacerange <0000><ffff> endcodespacerange " + ranges(20_000),
                                            TEXT)),
                   new Sample("a predefined character map",
                              () -> unicode("/UniJIS-UTF16-H usecmap",
                                            TEXT)),
                   new Sample("functions in functions",
                              () -> document("",
                                             "/ColorSpace<</C[/Separation/X/DeviceGray 20 0 R]>>",
                                             "/C cs 1 scn 0 0 1 1 re f",
                                             3).object(20,
                                                       "<</FunctionType 3/Domain[0 1]/Bounds[.5]/Encode[0 1 0 1]/Functions[21 0 R 21 0 R]>>")
                                               .object(21,
                                                       "<</FunctionType 2/Domain[0 1]/N 1/C0[0]/C1[1]>>")
                                               .withTable()),
                   new Sample("a structure tree whose elements refer to their parents",
                              () -> document("/MarkInfo<</Marked true>>/StructTreeRoot 19 0 R",
                                             "",
                                             "q Q",
                                             3).object(19,
                                                       "<</Type/StructTreeRoot/K 20 0 R>>")
                                               .object(20,
                                                       "<</Type/StructElem/S/Document/P 19 0 R/K[21 0 R 22 0 R]>>")
                                               .object(21,
                                                       "<</Type/StructElem/S/P/P 20 0 R/Pg 3 0 R/K 0>>")
                                               .object(22,
                                                       "<</Type/StructElem/S/P/P 20 0 R/Pg 3 0 R/K[<</Type/MCR/Pg 3 0 R/MCID 1>>]>>")
                                               .withTable()),
                   new Sample("an embedded document",
                              () -> embedding(font("FontFile3",
                                                   "/Subtype/Type1C",
                                                   cff(new byte[] {END}),
                                                   "",
                                                   TEXT).withTable())),
                   new Sample("an embedded file that is no PDF",
                              () -> embedding(bytes("<a/>"))));
  }

  @ParameterizedTest
  @MethodSource("usual")
  void theUsualUseIsChecked(Sample sample) {
    assertChecked(sample.pdf()
                        .get());
  }

  @Test
  void anUnusualDocumentDoesNotAffectTheNextCheck() {
    byte[] pdf    = document("",
                             "",
                             "q Q",
                             3).withTable();
    var    before = rules(pdf);
    for (Sample sample : unusual()) {
      rules(sample.pdf()
                  .get());
      assertEquals(before,
                   rules(pdf),
                   sample.name());
    }
  }

  @Test
  void theWorkOfAFontCountsForEveryFontThatUsesIt() {
    var budget = new WorkBudget();
    CffWork.count(cff(fanOut(5)),
                  budget);
    long once  = WorkBudget.MAX_STEPS - budget.left();
    int  often = (int) (WorkBudget.MAX_STEPS / once) + 1;
    var  pdf   = font("FontFile3",
                      "/Subtype/Type1C",
                      cff(fanOut(5)),
                      "",
                      TEXT);
    assertChecked(pdf.withTable());
    var many = font("FontFile3",
                    "/Subtype/Type1C",
                    cff(fanOut(5)),
                    "",
                    TEXT);
    for (int i = 0; i < often; i++) {
      many.object(100 + i,
                  "<</Type/Font/Subtype/Type1/BaseFont/ABCDEF+T/FontDescriptor 7 0 R>>");
    }
    assertEquals(List.of("PDFA-PARSE"),
                 assertTimeoutPreemptively(LIMIT,
                                           () -> rules(many.withTable())));
  }
}
