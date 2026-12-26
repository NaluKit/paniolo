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

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.PdfAttachment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The commands read no more of a file or of standard input than its limit allows.
 */
class InputLimitsTest {
  private static final int LIMIT = 20_000;

  @TempDir
  Path dir;

  @AfterEach
  void clearLimits() {
    System.clearProperty(Paniolo.MAX_XML_BYTES);
    System.clearProperty(Io.MAX_FILE_BYTES);
  }

  private static void limit(String property) {
    System.setProperty(property,
                       Integer.toString(LIMIT));
  }

  @Test
  void xmlIsNotReadBeyondTheLimit() {
    limit(Paniolo.MAX_XML_BYTES);
    for (String command : new String[] { "validate", "read", "detect", "to-pdf", "migrate-zugferd1" }) {
      var in = new Endless(command.equals("migrate-zugferd1") ?
                           "<rsm:CrossIndustryDocument xmlns:rsm=\"urn:ferd:CrossIndustryDocument:invoice:1p0\">" :
                           "<Invoice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2\">");
      var result = run(in,
                       command,
                       "-");
      assertEquals(LIMIT + 1,
                   in.count,
                   command);
      if (!command.equals("detect")) {
        assertTrue(result.exitCode() != PanioloCli.EXIT_OK && result.text()
                                                                    .contains("larger than " + LIMIT + " bytes"),
                   command + ": " + result);
      }
    }
  }

  @Test
  void validateReportsTooLargeXmlAsFinding()
      throws IOException {
    limit(Paniolo.MAX_XML_BYTES);
    Path file = Files.writeString(dir.resolve("large.xml"),
                                  "<Invoice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2\">" + " ".repeat(LIMIT) + "</Invoice>");
    var result = run(InputStream.nullInputStream(),
                     "validate",
                     file.toString());
    assertEquals(PanioloCli.EXIT_INVALID,
                 result.exitCode(),
                 result.toString());
    assertTrue(result.out()
                     .contains("XML-PARSE") && result.out()
                                                     .contains(Paniolo.MAX_XML_BYTES),
               result.toString());
  }

  @Test
  void visualizeWritesNoIncompleteDocument() {
    limit(Paniolo.MAX_XML_BYTES);
    Path output = dir.resolve("page.html");
    var result = run(new Endless("<Invoice>"),
                     "visualize",
                     "-",
                     "-o",
                     output.toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 result.exitCode(),
                 result.toString());
    assertTrue(result.err()
                     .contains(Paniolo.MAX_XML_BYTES),
               result.toString());
    assertFalse(Files.exists(output));
  }

  @Test
  void embedXmlRefusesTooLargeXml()
      throws IOException {
    limit(Paniolo.MAX_XML_BYTES);
    Path pdf = dir.resolve("visual.pdf");
    try (InputStream input = InputLimitsTest.class.getResourceAsStream("/samples/visual.pdf")) {
      Files.copy(input,
                 pdf);
    }
    Path output = dir.resolve("embedded.pdf");
    var result = run(new Endless("<rsm:CrossIndustryInvoice xmlns:rsm=\"urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100\">"),
                     "embed-xml",
                     "-",
                     "--pdf",
                     pdf.toString(),
                     "--profile",
                     "EN16931",
                     "-o",
                     output.toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 result.exitCode(),
                 result.toString());
    assertTrue(result.err()
                     .contains("larger than " + LIMIT + " bytes"),
               result.toString());
    assertFalse(Files.exists(output));
  }

  /**
   * The files are missing, so an attempt to read one of them would be the error.
   */
  @Test
  void tooManyAttachmentsAreNotRead() {
    var files = Collections.nCopies(1_001,
                                    dir.resolve("missing.txt"));
    assertEquals("There are 1001 attachments, more than 1000",
                 refusedAttachments(InputStream.nullInputStream(),
                                    files,
                                    LIMIT,
                                    LIMIT,
                                    true));
  }

  @Test
  void attachmentsAreNotReadBeyondTheirLimits()
      throws IOException {
    Path first   = Files.write(dir.resolve("first.bin"),
                               new byte[LIMIT]);
    Path second  = Files.write(dir.resolve("second.bin"),
                               new byte[LIMIT]);
    Path missing = dir.resolve("missing.bin");
    var  io      = new Io(InputStream.nullInputStream(),
                          new PrintStream(OutputStream.nullOutputStream()));
    assertEquals(List.of(LIMIT,
                         LIMIT),
                 io.attachments(List.of(first,
                                        second),
                                LIMIT,
                                2L * LIMIT)
                   .stream()
                   .map(PdfAttachment::size)
                   .toList());
    // Each file is small enough; the last one is not opened any more.
    assertEquals("The attachments are larger than " + (2 * LIMIT - 1) + " bytes together",
                 refusedAttachments(InputStream.nullInputStream(),
                                    List.of(first,
                                            second,
                                            missing),
                                    LIMIT,
                                    2 * LIMIT - 1,
                                    false));
    // One byte more than what is left is read.
    var endless = new Endless("");
    assertEquals("The attachments are larger than " + (LIMIT + 5_000) + " bytes together",
                 refusedAttachments(endless,
                                    List.of(first,
                                            Path.of("-")),
                                    LIMIT,
                                    LIMIT + 5_000,
                                    false));
    assertEquals(5_001,
                 endless.count);
    endless = new Endless("");
    assertEquals("- is larger than " + LIMIT + " bytes, the most for an attachment",
                 refusedAttachments(endless,
                                    List.of(Path.of("-")),
                                    LIMIT,
                                    2 * LIMIT,
                                    false));
    assertEquals(LIMIT + 1,
                 endless.count);
  }

  private static String refusedAttachments(InputStream in,
                                           List<Path> files,
                                           int maxBytes,
                                           long maxTotalBytes,
                                           boolean defaults) {
    var io = new Io(in,
                    new PrintStream(OutputStream.nullOutputStream()));
    return assertThrows(IllegalArgumentException.class,
                        () -> {
                          if (defaults) {
                            io.attachments(files);
                          } else {
                            io.attachments(files,
                                           maxBytes,
                                           maxTotalBytes);
                          }
                        }).getMessage();
  }

  /**
   * Neither the PDF nor the report of an earlier run is replaced.
   */
  @Test
  void embedXmlWritesNothingWithTooLargeAttachments()
      throws IOException {
    var files = new ArrayList<Path>();
    for (String name : List.of("a.bin",
                               "b.bin",
                               "c.bin")) {
      Path file = dir.resolve(name);
      try (var content = new RandomAccessFile(file.toFile(),
                                              "rw")) {
        content.setLength(90L * 1024 * 1024);
      }
      files.add(file);
    }
    Path xml    = Files.writeString(dir.resolve("invoice.xml"),
                                    "<rsm:CrossIndustryInvoice xmlns:rsm=\"urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100\"/>");
    Path pdf    = Files.writeString(dir.resolve("visual.pdf"),
                                    "%PDF-1.7");
    Path report = Files.writeString(dir.resolve("report.xml"),
                                    "old report");
    Path output = Files.writeString(dir.resolve("embedded.pdf"),
                                    "old pdf");
    var arguments = new ArrayList<>(List.of("embed-xml",
                                            xml.toString(),
                                            "--pdf",
                                            pdf.toString(),
                                            "--profile",
                                            "EN16931",
                                            "--report",
                                            report.toString(),
                                            "-o",
                                            output.toString()));
    for (Path file : files) {
      arguments.add("--attach");
      arguments.add(file.toString());
    }
    var result = run(InputStream.nullInputStream(),
                     arguments.toArray(String[]::new));
    assertEquals(PanioloCli.EXIT_ERROR,
                 result.exitCode(),
                 result.toString());
    assertTrue(result.err()
                     .contains("The attachments are larger than 268435456 bytes together"),
               result.toString());
    assertEquals("old report",
                 Files.readString(report));
    assertEquals("old pdf",
                 Files.readString(output));
  }

  @Test
  void pdfAndJsonAreNotReadBeyondTheLimitOfFiles() {
    limit(Io.MAX_FILE_BYTES);
    for (String start : new String[] { "%PDF-1.7\n", "{\"number\":\"" }) {
      var in     = new Endless(start);
      var result = run(in,
                       "to-xml",
                       "-",
                       "--syntax",
                       "CII");
      assertEquals(LIMIT + 1,
                   in.count,
                   start);
      assertEquals(PanioloCli.EXIT_ERROR,
                   result.exitCode(),
                   result.toString());
      assertTrue(result.err()
                       .contains("larger than " + LIMIT + " bytes (system property " + Io.MAX_FILE_BYTES + ")"),
                 result.toString());
    }
  }

  @Test
  void expectationsAreReadUpToTheLimitOfFiles()
      throws IOException {
    limit(Io.MAX_FILE_BYTES);
    Path   document = Files.writeString(dir.resolve("unknown.xml"),
                                        "<Order xmlns=\"urn:example\"/>");
    Path   list     = dir.resolve("expected.txt");
    String line     = "invalid unknown.xml\n";
    String[] arguments = { "--unknown-documents", "REPORT_INVALID", "validate", document.toString(), "--expectations", list.toString() };

    Files.writeString(list,
                      line + "#".repeat(LIMIT - line.length()));
    var complete = run(InputStream.nullInputStream(),
                       arguments);
    assertEquals(PanioloCli.EXIT_OK,
                 complete.exitCode(),
                 complete.toString());

    Files.writeString(list,
                      line + "#".repeat(LIMIT - line.length() + 1));
    var tooLarge = run(InputStream.nullInputStream(),
                       arguments);
    assertEquals(2,
                 tooLarge.exitCode(),
                 tooLarge.toString());
    assertTrue(tooLarge.err()
                       .contains("Cannot read --expectations") && tooLarge.err()
                                                                          .contains(Io.MAX_FILE_BYTES),
               tooLarge.toString());

    Files.write(list,
                new byte[] { (byte) 0xFF });
    var notUtf8 = run(InputStream.nullInputStream(),
                      arguments);
    assertEquals(2,
                 notUtf8.exitCode(),
                 notUtf8.toString());
  }

  @Test
  void aTooLargeFileDoesNotStopTheOthers()
      throws IOException {
    limit(Io.MAX_FILE_BYTES);
    Path folder = Files.createDirectories(dir.resolve("batch"));
    Files.write(folder.resolve("a-large.pdf"),
                new Endless("%PDF-1.7\n").readNBytes(LIMIT + 1));
    Files.writeString(folder.resolve("b-broken.xml"),
                      "<unclosed>");
    var result = run(InputStream.nullInputStream(),
                     "inventory",
                     folder.toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 result.exitCode(),
                 result.toString());
    assertTrue(result.out()
                     .contains("a-large.pdf: error (") && result.out()
                                                                .contains("b-broken.xml: MALFORMED"),
               result.toString());
  }

  @Test
  void contentUpToTheLimitIsReadCompletely()
      throws IOException {
    limit(Io.MAX_FILE_BYTES);
    limit(Paniolo.MAX_XML_BYTES);
    for (String start : new String[] { "%PDF-1.7\n", "{", "<a>" }) {
      for (int size : new int[] { 500, 1023, 1024, 1025, LIMIT }) {
        byte[] content = new Endless(start).readNBytes(size);
        Path   file    = Files.write(dir.resolve("file"),
                                     content);
        var io = new Io(new ByteArrayInputStream(content),
                        System.out);
        assertArrayEquals(content,
                          io.readDocument(file));
        assertArrayEquals(content,
                          io.read(file));
        assertArrayEquals(content,
                          io.readDocument(Path.of(Io.STANDARD_STREAM)));
      }
    }
  }

  private static Result run(InputStream in,
                            String... args) {
    var out = new ByteArrayOutputStream();
    var err = new ByteArrayOutputStream();
    int exitCode = PanioloCli.execute(in,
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

  private record Result(int exitCode,
                        String out,
                        String err) {
    String text() {
      return out + err;
    }
  }

  /**
   * A stream without end that counts the bytes read from it.
   */
  private static final class Endless
      extends InputStream {
    private final byte[] start;
    private       int    count;

    Endless(String start) {
      this.start = start.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public int read() {
      int position = count++;
      return position < start.length ?
             start[position] :
             ' ';
    }
  }
}
