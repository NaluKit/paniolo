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
package io.github.nalukit.paniolo.cli;

import org.apache.pdfbox.Loader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.InputSource;
import tools.jackson.databind.ObjectMapper;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.SimpleFormatter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the commands print for people consists of printable text: a value of a document or a file name
 * stays in its line, and control characters are shown as escapes.
 */
class PrintableOutputTest {
  @TempDir
  static Path dir;

  static String ubl;
  static String cii;
  static String order;
  static String advice;
  static Path   visual;

  record Result(int exitCode, String out, String err) {
    String all() {
      return out + err;
    }
  }

  @BeforeAll
  static void samples()
      throws IOException {
    ubl    = run("to-xml",
                 "-s",
                 "UBL",
                 copy("invoice.json")).out();
    cii    = run("to-xml",
                 "-s",
                 "CII",
                 copy("invoice.json")).out();
    order  = run("order",
                 "to-xml",
                 copy("order.json")).out();
    advice = run("despatch-advice",
                 "to-xml",
                 "-s",
                 "CIDA",
                 copy("despatch-advice.json")).out();
    visual = Path.of(copy("visual.pdf"));
  }

  private static String copy(String name)
      throws IOException {
    Path target = dir.resolve(name);
    try (InputStream input = PrintableOutputTest.class.getResourceAsStream("/samples/" + name)) {
      Files.write(target,
                  input.readAllBytes());
    }
    return target.toString();
  }

  private static Result run(String... args) {
    var out = new ByteArrayOutputStream();
    var err = new ByteArrayOutputStream();
    int exitCode = PanioloCli.execute(new ByteArrayInputStream(new byte[0]),
                                      new PrintStream(out,
                                                      true,
                                                      StandardCharsets.UTF_8),
                                      new PrintStream(err,
                                                      true,
                                                      StandardCharsets.UTF_8),
                                      args);
    return new Result(exitCode,
                      out.toString(StandardCharsets.UTF_8),
                      err.toString(StandardCharsets.UTF_8));
  }

  /**
   * The document as XML 1.1 with another value in the first element of a name.
   */
  private static String with(String xml,
                             String element,
                             String value) {
    int start = xml.indexOf("<" + element);
    assertTrue(start > 0,
               element);
    start = xml.indexOf('>',
                        start) + 1;
    int    end    = xml.indexOf("</" + element,
                                start);
    String result = xml.substring(0,
                                  start) + value + xml.substring(end);
    assertTrue(result.startsWith("<?xml version=\"1.0\""));
    return result.replace("<?xml version=\"1.0\"",
                          "<?xml version=\"1.1\"");
  }

  private static String file(String xml)
      throws IOException {
    return Files.writeString(Files.createTempFile(dir,
                                                  "document",
                                                  ".xml"),
                             xml)
                .toString();
  }

  private static void assertPrintable(String output) {
    for (String line : output.split("\\R")) {
      assertFalse(line.chars()
                      .anyMatch(Character::isISOControl),
                  () -> line.replaceAll("\\p{Cc}",
                                        "<?>"));
    }
    assertFalse(output.contains("\u0085"));
  }

  private static void assertNoLineStartsWith(String start,
                                             String output) {
    assertTrue(output.lines()
                     .noneMatch(line -> line.strip()
                                            .startsWith(start)),
               output);
  }

  @ParameterizedTest
  @CsvSource({ "cbc:InvoiceTypeCode, read inventory",
               "cbc:DocumentCurrencyCode, read",
               "cbc:PayableAmount, read validate",
               "cbc:IssueDate, read validate",
               "cbc:CustomizationID, inventory",
               "cbc:ID, ''" })
  void valuesOfAnInvoiceArePrintable(String element,
                                     String shownBy)
      throws IOException {
    String file = file(with(ubl,
                            element,
                            "&#27;[31mred&#27;[0m&#8;&#127;&#155;2J"));
    for (String command : List.of("read",
                                  "validate",
                                  "inventory")) {
      String output = run(command,
                          file).all();
      assertPrintable(output);
      if (shownBy.contains(command)) {
        assertTrue(output.contains("\\u001B[31mred\\u001B[0m\\u0008\\u007F\\u009B2J"),
                   output);
      }
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "cbc:InvoiceTypeCode",
                           "cbc:DocumentCurrencyCode",
                           "cbc:PayableAmount",
                           "cbc:CustomizationID" })
  void aLineBreakInAValueStartsNoLine(String element)
      throws IOException {
    for (String lineBreak : List.of("&#10;",
                                    "&#13;",
                                    "&#133;",
                                    "&#10;  ")) {
      String file = file(with(ubl,
                              element,
                              "x" + lineBreak + "other.xml: valid"));
      for (String command : List.of("read",
                                    "validate",
                                    "inventory")) {
        assertNoLineStartsWith("other.xml",
                               run(command,
                                   file).all());
      }
    }
  }

  @Test
  void otherDocumentsArePrintable()
      throws IOException {
    String value   = "&#27;[31mred&#10;other";
    String shown   = "\\u001B[31mred\\u000Aother";
    var    outputs = new ArrayList<String>();
    outputs.add(run("order",
                    "read",
                    file(with(order,
                              "ram:TypeCode",
                              value))).all());
    outputs.add(run("inventory",
                    file(with(order,
                              "ram:TypeCode",
                              value))).all());
    outputs.add(run("despatch-advice",
                    "read",
                    file(with(advice,
                              "udt:DateTimeString",
                              value))).all());
    outputs.add(run("validate",
                    file(with(cii,
                              "ram:GrandTotalAmount",
                              value))).all());
    for (String output : outputs) {
      assertPrintable(output);
      assertTrue(output.contains(shown),
                 output);
      assertNoLineStartsWith("other",
                             output);
    }
    assertPrintable(run("quotation",
                        "to-invoice",
                        "--number",
                        "1",
                        file("{\"\\u001b[31mred\" : \u009b }")).all());
  }

  @Test
  void theFindingsOfEmbeddingArePrintable()
      throws IOException {
    String output = run("embed-xml",
                        "--pdf",
                        visual.toString(),
                        "-p",
                        "EN16931",
                        "-o",
                        dir.resolve("embedded.pdf")
                           .toString(),
                        file(with(cii,
                                  "ram:GrandTotalAmount",
                                  "&#27;[31mred"))).all();
    assertPrintable(output);
    // The findings are written without the values.
    assertTrue(output.contains("XSD (cvc-") && !output.contains("[31mred"),
               output);
  }

  @Test
  void theStackTraceIsPrintable()
      throws IOException {
    String output = run("--verbose",
                        "read",
                        file(with(ubl,
                                  "cbc:PayableAmount",
                                  "&#27;[31mred&#10;other"))).err()
                                                              .replace("\t",
                                                                       "");
    assertPrintable(output);
    assertTrue(output.contains("Exception: Invalid decimal \"\\u001B[31mred\\u000Aother\""),
               output);
    assertNoLineStartsWith("other",
                           output);
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void namesOfFilesArePrintable()
      throws IOException {
    Path directory = Files.createTempDirectory(dir,
                                               "names");
    Path invoice = Files.writeString(directory.resolve("a\u001b[31m\nother.xml"),
                                     ubl);
    Path broken = Files.writeString(directory.resolve("b\u001b[31m\nother.xml"),
                                    "no document");
    for (String[] args : List.of(new String[] { "validate",
                                                directory.toString() },
                                 new String[] { "inventory",
                                                directory.toString() },
                                 new String[] { "read",
                                                invoice + ".missing" },
                                 new String[] { "validate",
                                                invoice + ".missing" },
                                 new String[] { "read",
                                                "--\u001b[31m\nother.xml",
                                                broken.toString() },
                                 new String[] { "validate",
                                                Files.createDirectory(directory.resolve("c\u001b[31m\nother"))
                                                     .toString() })) {
      String output = run(args).all();
      assertPrintable(output);
      assertTrue(output.contains("\\u001B[31m\\u000Aother"),
                 output);
      assertNoLineStartsWith("other",
                             output);
    }
  }

  @Test
  @DisabledOnOs(OS.WINDOWS)
  void attachmentsAndProducersArePrintable()
      throws IOException {
    Path attachment = Files.writeString(dir.resolve("a\u001b[31m\n\tother.txt"),
                                        "text");
    String pdf = dir.resolve("attachment.pdf")
                    .toString();
    assertEquals(0,
                 run("to-facturx",
                     "-p",
                     "EN16931",
                     "-a",
                     attachment.toString(),
                     "-o",
                     pdf,
                     file(ubl)).exitCode());
    String list = run("attachments",
                      pdf).all();
    assertEquals(1,
                 list.lines()
                     .count());
    assertEquals("a\\u001B[31m\\u000A\\u0009other.txt",
                 list.split("\t")[0]);

    String produced = dir.resolve("produced.pdf")
                         .toString();
    try (var document = Loader.loadPDF(visual.toFile())) {
      document.getDocumentInformation()
              .setCreator("a\u001b[31m\nother");
      document.save(produced);
    }
    for (String command : List.of("producer",
                                  "inventory")) {
      String output = run(command,
                          produced).all();
      assertPrintable(output);
      assertTrue(output.contains("a\\u001B[31m\\u000Aother"),
                 output);
    }
  }

  @Test
  void jsonKeepsTheContent()
      throws IOException {
    var    mapper = new ObjectMapper();
    String file   = file(with(ubl,
                              "cbc:ID",
                              "R-\u00c4&#27;&#127;&#155;"));
    var    result = run("read",
                        file);
    assertPrintable(result.out());
    assertTrue(mapper.readTree(result.out())
                     .toString()
                     .contains("R-\u00c4\\u001B\u007f\u009b"),
               result.all());
    file = file(with(ubl,
                     "cbc:InvoiceTypeCode",
                     "&#27;&#127;&#155;"));
    result = run("inventory",
                 "-f",
                 "json",
                 file);
    assertPrintable(result.out());
    assertEquals("\u001b\u007f\u009b",
                 mapper.readTree(result.out()
                                       .lines()
                                       .findFirst()
                                       .orElseThrow())
                       .get("typeCode")
                       .asString());
    file = file(with(ubl,
                     "cbc:PayableAmount",
                     "&#27;&#127;&#155;"));
    result = run("validate",
                 "-f",
                 "json",
                 file);
    assertPrintable(result.out());
    assertTrue(mapper.readTree(result.out())
                     .get("messages")
                     .valueStream()
                     .anyMatch(message -> message.get("message")
                                                 .asString()
                                                 .contains("\u001b\u007f\u009b")));
  }

  @Test
  void reportsAreWrittenForEveryDocument()
      throws Exception {
    String file = file(with(cii,
                            "ram:GrandTotalAmount",
                            "&#27;[31mred"));
    var xml = run("validate",
                  "-f",
                  "xml",
                  file);
    assertEquals(1,
                 xml.exitCode(),
                 xml.err());
    assertTrue(DocumentBuilderFactory.newInstance()
                                     .newDocumentBuilder()
                                     .parse(new InputSource(new StringReader(xml.out())))
                                     .getDocumentElement()
                                     .getTextContent()
                                     .contains("'\\u001B[31mred'"),
               xml.out());
    for (String[] args : List.of(new String[] { "validate",
                                                "-f",
                                                "pdf",
                                                "-o",
                                                dir.resolve("report.pdf")
                                                   .toString(),
                                                file },
                                 new String[] { "visualize",
                                                "--validate",
                                                "-o",
                                                dir.resolve("page.html")
                                                   .toString(),
                                                file })) {
      var result = run(args);
      assertEquals("visualize".equals(args[0]) ?
                   0 :
                   1,
                   result.exitCode(),
                   result.err());
    }
  }

  @Test
  void otherCharactersStayAsTheyAre()
      throws IOException {
    String text = "\u00c4\u00f6\u00df\u20ac \u00a0\ud83d\ude00 \u05d0\u0627 \\u001B";
    assertEquals(text,
                 Printable.value(text));
    assertEquals(text,
                 Printable.message(text));
    assertEquals(text,
                 Printable.json(text));
    assertTrue(run("inventory",
                   file(with(ubl,
                             "cbc:InvoiceTypeCode",
                             text))).out()
                                    .contains("type " + text));
  }

  @Test
  void anIndentedLineOfAMessageStays() {
    String message = "[BR-CL-21]-The identifier MUST belong to the\n      code list";
    assertEquals(message,
                 Printable.message(message));
    assertEquals("a\\u000A    b\\u000A",
                 Printable.message("a\n    b\n"));
    assertEquals("a\\u000A      b",
                 Printable.value("a\n      b"));
  }

  @Test
  void logRecordsArePrintable() {
    var normal = new LogRecord(Level.SEVERE,
                               "text \u00c4");
    normal.setThrown(new IllegalStateException("reason"));
    assertEquals(new SimpleFormatter().format(normal),
                 new Printable.LogFormatter().format(normal));
    var entry = new LogRecord(Level.SEVERE,
                              "{0}");
    entry.setParameters(new Object[] { "a\u001b\nother" });
    entry.setThrown(new IllegalStateException("b\u001b\nother",
                                              new IOException("b\u001b\nother c\u009b")));
    String output = new Printable.LogFormatter().format(entry);
    assertPrintable(output.replace("\t",
                                   ""));
    assertTrue(output.contains("a\\u001B\\u000Aother"),
               output);
    assertTrue(output.contains("b\\u001B\\u000Aother c\\u009B"),
               output);
    assertNoLineStartsWith("other",
                           output);
  }
}
