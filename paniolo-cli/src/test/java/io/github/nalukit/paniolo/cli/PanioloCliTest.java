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

import tools.jackson.databind.ObjectMapper;
import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.validation.ValidatedDocument;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the commands in process with the samples in {@code src/test/resources/samples}: a Factur-X
 * EN 16931 invoice, an Order-X BASIC order and a CIDA despatch advice as JSON, and a PDF/A-2b page.
 */
class PanioloCliTest {
  @TempDir
  static Path dir;

  static Path invoiceJson;
  static Path orderJson;
  static Path adviceJson;
  static Path visualPdf;

  @BeforeAll
  static void samples()
      throws IOException {
    invoiceJson = copy("invoice.json");
    orderJson   = copy("order.json");
    adviceJson  = copy("despatch-advice.json");
    visualPdf   = copy("visual.pdf");
  }

  private static Path copy(String name)
      throws IOException {
    Path target = dir.resolve(name);
    try (InputStream input = PanioloCliTest.class.getResourceAsStream("/samples/" + name)) {
      Files.write(target,
                  input.readAllBytes());
    }
    return target;
  }

  private static Result run(String... args) {
    return run(new ByteArrayInputStream(new byte[0]),
               args);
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

  /**
   * An output stream that accepts a number of bytes and then fails on every write.
   */
  private static final class FailingOutput extends java.io.OutputStream {
    private int left;

    FailingOutput(int accepted) {
      this.left = accepted;
    }

    @Override
    public void write(int b) throws IOException {
      write(new byte[] { (byte) b },
            0,
            1);
    }

    @Override
    public void write(byte[] b,
                      int off,
                      int len) throws IOException {
      if (len > left) {
        throw new IOException("closed pipe");
      }
      left -= len;
    }
  }

  private static final class Tracking extends java.io.FilterOutputStream {
    int closed;

    Tracking(java.io.OutputStream out) {
      super(out);
    }

    @Override
    public void close() throws IOException {
      closed++;
      super.close();
    }
  }

  private static Result runWith(java.io.OutputStream stdout,
                                String... args) {
    return runWith(stdout,
                   false,
                   args);
  }

  private static Result runWith(java.io.OutputStream stdout,
                                boolean autoFlush,
                                String... args) {
    var err = new ByteArrayOutputStream();
    int exitCode = PanioloCli.execute(new ByteArrayInputStream(new byte[0]),
                                      new PrintStream(stdout,
                                                      autoFlush,
                                                      StandardCharsets.UTF_8),
                                      new PrintStream(err,
                                                      true,
                                                      StandardCharsets.UTF_8),
                                      args);
    return new Result(exitCode,
                      "",
                      err.toString(StandardCharsets.UTF_8));
  }

  private Path brokenXml() throws IOException {
    Path broken = dir.resolve("broken-out.xml");
    // well-formed, but no valid invoice: the exit code is 1 and the report goes to standard output
    Files.writeString(broken,
                      "<rsm:CrossIndustryInvoice xmlns:rsm=\"urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100\"/>");
    return broken;
  }

  @Test
  void aFailedWriteToStandardOutputIsExitCodeThree() throws IOException {
    // the first write fails: the report of a command that would exit with 1
    assertEquals(PanioloCli.EXIT_INVALID,
                 run("validate",
                     "--format",
                     "json",
                     brokenXml().toString()).exitCode());
    var report = runWith(new FailingOutput(0),
                         "validate",
                         "--format",
                         "json",
                         brokenXml().toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 report.exitCode(),
                 report.err());
    assertTrue(report.err()
                     .contains("cannot write to standard output"),
               report.err());
    // a command that would exit with 0, through the writer of the command line library
    var version = runWith(new FailingOutput(0),
                          "--version");
    assertEquals(PanioloCli.EXIT_ERROR,
                 version.exitCode());
    assertTrue(version.err()
                      .contains("cannot write to standard output"),
               version.err());
  }

  @Test
  void aPartialOutputIsNoSuccess() throws IOException {
    var result = runWith(new FailingOutput(5),
                         true,
                         "validate",
                         "--format",
                         "json",
                         brokenXml().toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 result.exitCode(),
                 result.err());
  }

  @Test
  void aFailureOnlyAtFlushIsExitCodeThree() throws IOException {
    // nothing reaches the failing stream before the flush
    var result = runWith(new java.io.BufferedOutputStream(new FailingOutput(0),
                                                          1 << 20),
                         "--version");
    assertEquals(PanioloCli.EXIT_ERROR,
                 result.exitCode(),
                 result.err());
  }

  @Test
  void aWorkingStandardOutputKeepsTheExitCodesAndBytes() throws IOException {
    var broken = run("validate",
                     "--format",
                     "json",
                     brokenXml().toString());
    assertEquals(PanioloCli.EXIT_INVALID,
                 broken.exitCode());
    assertEquals("",
                 broken.err());
    assertEquals(PanioloCli.EXIT_OK,
                 run("--version").exitCode());
    assertEquals(PanioloCli.EXIT_ERROR,
                 run("validate",
                     dir.resolve("does-not-exist.xml").toString()).exitCode());
  }

  @Test
  void executeDoesNotCloseThePassedStreams() throws IOException {
    var out = new Tracking(new ByteArrayOutputStream());
    var err = new Tracking(new ByteArrayOutputStream());
    boolean[] inClosed = new boolean[1];
    var in = new ByteArrayInputStream(new byte[0]) {
      @Override
      public void close() throws IOException {
        inClosed[0] = true;
        super.close();
      }
    };
    PanioloCli.execute(in,
                       new PrintStream(out,
                                       true,
                                       StandardCharsets.UTF_8),
                       new PrintStream(err,
                                       true,
                                       StandardCharsets.UTF_8),
                       "validate",
                       "--format",
                       "json",
                       brokenXml().toString());
    assertEquals(0,
                 out.closed);
    assertEquals(0,
                 err.closed);
    assertEquals(false,
                 inClosed[0]);
  }

  @Test
  void printsHelpAndVersion() {
    var help = run("--help");
    assertEquals(PanioloCli.EXIT_OK,
                 help.exitCode());
    assertTrue(help.out()
                   .contains("validate"),
               help.out());
    var version = run("--version");
    assertEquals(PanioloCli.EXIT_OK,
                 version.exitCode());
    assertTrue(version.out()
                      .startsWith("Paniolo "),
               version.out());
  }

  @Test
  void writesValidatesAndReadsInvoiceXml()
      throws IOException {
    Path xml = dir.resolve("invoice-cii.xml");
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-xml",
                     invoiceJson.toString(),
                     "--syntax",
                     "cii",
                     "-o",
                     xml.toString()).exitCode());
    assertEquals("CII\n",
                 run("detect",
                     xml.toString()).out());

    var valid = run("validate",
                    "--profile",
                    "EN16931",
                    xml.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 valid.exitCode(),
                 valid.out());
    assertTrue(valid.out()
                    .contains(": valid ("),
               valid.out());

    var json = run("read",
                   xml.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 json.exitCode(),
                 json.err());
    assertEquals(new ObjectMapper().readTree(invoiceJson.toFile()),
                 new ObjectMapper().readTree(json.out()));
  }

  /**
   * A line amount that is not quantity x net price: --lenient recalculates the net price and says so
   * on standard error, --keep-line-values rejects the document instead of changing the price.
   */
  @Test
  void keepsTheLineValuesOnRequest()
      throws IOException {
    Path xml = dir.resolve("deviating-line.xml");
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-xml",
                     invoiceJson.toString(),
                     "--syntax",
                     "cii",
                     "-o",
                     xml.toString()).exitCode());
    String content = Files.readString(xml);
    var    matcher = java.util.regex.Pattern.compile("<ram:LineTotalAmount>([0-9.]+)<")
                                             .matcher(content);
    assertTrue(matcher.find(),
               content);
    String changed = content.substring(0,
                                       matcher.start(1)) +
                     new java.math.BigDecimal(matcher.group(1)).add(new java.math.BigDecimal("10.00"))
                                                               .toPlainString() +
                     content.substring(matcher.end(1));
    Files.writeString(xml,
                      changed);

    var lenient = run("read",
                      "--lenient",
                      xml.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 lenient.exitCode(),
                 lenient.err());
    assertTrue(lenient.err()
                      .contains("READ-LINE-NET-PRICE"),
               lenient.err());

    var kept = run("read",
                   "--keep-line-values",
                   xml.toString());
    assertTrue(kept.exitCode() != PanioloCli.EXIT_OK,
               kept.err());
    assertTrue(kept.err()
                   .contains("LENIENT_KEEP_LINES"),
               kept.err());

    // Deviations are printed, not only warnings, and can be refused without writing a result.
    assertTrue(lenient.err()
                      .contains("deviation BT-146"),
               lenient.err());
    var refused = run("read",
                      "--lenient",
                      "--fail-on-deviation",
                      xml.toString());
    assertEquals(PanioloCli.EXIT_INVALID,
                 refused.exitCode(),
                 refused.err());
    assertEquals("",
                 refused.out());
    assertTrue(refused.err()
                      .contains("--fail-on-deviation"),
               refused.err());

    // to-xml reads strictly: the document is rejected instead of being converted with other amounts.
    assertTrue(run("to-xml",
                   xml.toString(),
                   "--syntax",
                   "ubl").exitCode() != PanioloCli.EXIT_OK);
  }

  /**
   * A specification identifier that states XRechnung but is not supported makes the document
   * invalid (Mustang issue 1343), which the exit code and the XML report show.
   */
  @Test
  void reportsAnUnsupportedXrechnungIdentifierThroughTheExitCode()
      throws IOException {
    for (var syntax : new String[] { "UBL", "CII" }) {
      var written = run("to-xml",
                        invoiceJson.toString(),
                        "-s",
                        syntax);
      assertEquals(PanioloCli.EXIT_OK,
                   written.exitCode(),
                   written.err());
      Path valid = dir.resolve("en16931-" + syntax + ".xml");
      Files.writeString(valid,
                        written.out());
      assertEquals(PanioloCli.EXIT_OK,
                   run("validate",
                       "-q",
                       valid.toString()).exitCode());
      for (var id : new String[] { "urn:cen.eu:en16931:2017#compliant#urn:xoev-de:kosit:standard:xrechnung_3.0",
                                   "urn:cen.eu:en16931:2017#compliant#urn:xeinkauf.de:kosit:xrechnung_9.9",
                                   "urn:cen.eu:en16931:2017#compliant#urn:xeinkauf.de:kosit:xrechnung_3.0#garbage" }) {
        Path invalid = dir.resolve("unsupported-" + syntax + ".xml");
        Files.writeString(invalid,
                          written.out()
                                 .replace(">urn:cen.eu:en16931:2017<",
                                          ">" + id + "<"));
        var xml = run("validate",
                      "-f",
                      "xml",
                      invalid.toString());
        assertEquals(PanioloCli.EXIT_INVALID,
                     xml.exitCode(),
                     xml.out());
        assertTrue(xml.out()
                      .contains("rule=\"XR-SPECIFICATION-UNSUPPORTED\""),
                   xml.out());
        assertTrue(xml.out()
                      .contains(id),
                   xml.out());
      }
    }
  }

  @Test
  void convertsBetweenSyntaxesThroughStandardStreams() {
    var ubl = run("to-xml",
                  invoiceJson.toString(),
                  "-s",
                  "UBL");
    assertEquals(PanioloCli.EXIT_OK,
                 ubl.exitCode(),
                 ubl.err());
    var cii = run(new ByteArrayInputStream(ubl.out()
                                              .getBytes(StandardCharsets.UTF_8)),
                  "to-xml",
                  "-s",
                  "CII",
                  "-");
    assertEquals(PanioloCli.EXIT_OK,
                 cii.exitCode(),
                 cii.err());
    assertTrue(cii.out()
                  .contains("CrossIndustryInvoice"),
               cii.out());
  }

  @Test
  void reportsInvalidDocumentsThroughTheExitCode()
      throws IOException {
    Path broken = dir.resolve("broken.xml");
    Files.writeString(broken,
                      "<rsm:CrossIndustryInvoice xmlns:rsm=\"urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100\"/>");
    var quiet = run("validate",
                    "-q",
                    broken.toString());
    assertEquals(PanioloCli.EXIT_INVALID,
                 quiet.exitCode());
    assertEquals("",
                 quiet.out());

    var json = run("validate",
                   "--format",
                   "json",
                   broken.toString());
    assertEquals(PanioloCli.EXIT_INVALID,
                 json.exitCode());
    var report = new ObjectMapper().readTree(json.out());
    assertEquals(false,
                 report.get("valid")
                       .asBoolean());
    assertTrue(report.get("messages")
                     .size() > 0);

    var xml = run("validate",
                  "-f",
                  "xml",
                  broken.toString());
    assertTrue(xml.out()
                  .contains("urn:io:github:nalukit:paniolo:validation-report:1"),
               xml.out());
  }

  /**
   * An EXTENDED invoice with an information line of another VAT category: ZUGFeRD 2.5 requires a VAT
   * breakdown for it, ZUGFeRD 2.6 rejects one.
   */
  @Test
  void writesAndValidatesForTheSelectedFacturXVersion()
      throws IOException {
    Path invoice = dir.resolve("extended-information-line.json");
    Files.writeString(invoice,
                      Files.readString(invoiceJson)
                           .replace("\"urn:cen.eu:en16931:2017\"",
                                    "\"urn:cen.eu:en16931:2017#conformant#urn:factur-x.eu:1p0:extended\"")
                           .replace("\"lines\": [",
                                    """
                                    "lines": [
                                        {
                                          "id": "2",
                                          "name": "Hinweis",
                                          "quantity": 1,
                                          "unitCode": "H87",
                                          "netUnitPrice": 0.00,
                                          "priceBaseQuantity": 1,
                                          "tax": { "code": "E", "rate": 0, "exemptionReason": "Umsatzsteuerfrei" },
                                          "extended": { "subtype": "INFORMATION" }
                                        },"""));
    Path previous = dir.resolve("zugferd-2.5.xml");
    Path current  = dir.resolve("zugferd-2.6.xml");
    var written = run("to-xml",
                      invoice.toString(),
                      "--syntax",
                      "CII",
                      "--facturx-version",
                      "zugferd_2_5",
                      "-o",
                      previous.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 written.exitCode(),
                 written.err());
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-xml",
                     invoice.toString(),
                     "--syntax",
                     "CII",
                     "-o",
                     current.toString()).exitCode());
    var accepted = run("--facturx-version",
                       "ZUGFERD_2_5",
                       "validate",
                       previous.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 accepted.exitCode(),
                 accepted.out());
    assertEquals(PanioloCli.EXIT_OK,
                 run("validate",
                     current.toString()).exitCode());
    assertEquals(PanioloCli.EXIT_INVALID,
                 run("validate",
                     previous.toString()).exitCode());
    assertEquals(PanioloCli.EXIT_INVALID,
                 run("validate",
                     "--facturx-version",
                     "ZUGFERD_2_5",
                     current.toString()).exitCode());
  }

  /**
   * A PDF with more files than Paniolo embeds.
   */
  static void writeManyFiles(Path target)
      throws IOException {
    try (var document = new PDDocument()) {
      document.addPage(new PDPage());
      var embedded = new PDEmbeddedFile(document,
                                        new ByteArrayInputStream(new byte[] { 'x' }));
      var files    = new TreeMap<String, PDComplexFileSpecification>();
      for (int i = 0; i < 1_001; i++) {
        var file = new PDComplexFileSpecification();
        file.setFile("many-" + i + ".txt");
        file.setEmbeddedFile(embedded);
        files.put(file.getFile(),
                  file);
      }
      var tree = new PDEmbeddedFilesNameTreeNode();
      tree.setNames(files);
      var names = new PDDocumentNameDictionary(document.getDocumentCatalog());
      names.setEmbeddedFiles(tree);
      document.getDocumentCatalog()
              .setNames(names);
      document.save(target.toFile());
    }
  }

  @Test
  void attachmentsRejectsAPdfWithTooManyFilesWithExitCodeThree()
      throws IOException {
    var args = new java.util.ArrayList<String>(java.util.List.of("to-facturx",
                                                                 invoiceJson.toString(),
                                                                 "--pdf",
                                                                 visualPdf.toString(),
                                                                 "--profile",
                                                                 "en16931"));
    for (int i = 0; i < 1_001; i++) {
      Path file = dir.resolve("many-" + i + ".txt");
      Files.writeString(file,
                        "x");
      args.add("--attach");
      args.add(file.toString());
    }
    Path pdf = dir.resolve("many.pdf");
    args.add("-o");
    args.add(pdf.toString());
    var embedded = run(args.toArray(String[]::new));
    assertEquals(PanioloCli.EXIT_ERROR,
                 embedded.exitCode());
    assertTrue(embedded.err()
                       .contains("There are 1001 attachments, more than 1000"),
               embedded.err());
    assertFalse(Files.exists(pdf));
    writeManyFiles(pdf);

    var listed = run("attachments",
                     pdf.toString());

    assertEquals(PanioloCli.EXIT_ERROR,
                 listed.exitCode());
    assertEquals("",
                 listed.out());
    assertTrue(listed.err()
                     .contains("more than 1000 attachments"),
               listed.err());
  }

  @Test
  void createsAndInspectsFacturXPdf()
      throws IOException {
    Path pdf = dir.resolve("factur-x.pdf");
    var created = run("to-facturx",
                      invoiceJson.toString(),
                      "--pdf",
                      visualPdf.toString(),
                      "--profile",
                      "en16931",
                      "--attach",
                      orderJson.toString(),
                      "-o",
                      pdf.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 created.exitCode(),
                 created.err());
    assertTrue(Paniolo.isPdf(Files.readAllBytes(pdf)));

    var valid = run("validate",
                    pdf.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 valid.exitCode(),
                 valid.out());
    assertEquals("PDF\n",
                 run("detect",
                     pdf.toString()).out());
    assertTrue(run("extract-xml",
                   pdf.toString()).out()
                                  .contains("CrossIndustryInvoice"));
    assertTrue(run("producer",
                   pdf.toString()).out()
                                  .contains("Paniolo"));

    Path extracted = dir.resolve("attachments");
    var attachments = run("attachments",
                          pdf.toString(),
                          "--extract",
                          extracted.toString());
    assertTrue(attachments.out()
                          .startsWith("order.json\t"),
               attachments.out());
    assertArrayEquals(Files.readAllBytes(orderJson),
                      Files.readAllBytes(extracted.resolve("order.json")));
  }

  @Test
  void extractsAttachmentsWithoutOverwriting()
      throws IOException {
    Files.writeString(dir.resolve("proof.txt"),
                      "first");
    Path pdf = dir.resolve("one.pdf");
    var created = run("to-facturx",
                      invoiceJson.toString(),
                      "--pdf",
                      visualPdf.toString(),
                      "--profile",
                      "en16931",
                      "--attach",
                      dir.resolve("proof.txt").toString(),
                      "-o",
                      pdf.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 created.exitCode(),
                 created.err());

    Path out = dir.resolve("out");
    var extracted = run("attachments",
                        pdf.toString(),
                        "--extract",
                        out.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 extracted.exitCode(),
                 extracted.err());
    assertTrue(extracted.out()
                        .startsWith("proof.txt\t"));
    assertEquals("first",
                 Files.readString(out.resolve("proof.txt")));

    // A second run finds the file and changes nothing.
    Files.writeString(out.resolve("proof.txt"),
                      "mine");
    var again = run("attachments",
                    pdf.toString(),
                    "--extract",
                    out.toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 again.exitCode());
    assertTrue(again.err()
                    .contains("--overwrite"),
               again.err());
    assertEquals("mine",
                 Files.readString(out.resolve("proof.txt")));

    assertEquals(PanioloCli.EXIT_OK,
                 run("attachments",
                     pdf.toString(),
                     "--extract",
                     out.toString(),
                     "--overwrite").exitCode());
    assertEquals("first",
                 Files.readString(out.resolve("proof.txt")));
  }

  @Test
  void equalAttachmentNamesGetDistinctFiles()
      throws IOException {
    var io = new Io(new ByteArrayInputStream(new byte[0]),
                    new PrintStream(new ByteArrayOutputStream()));
    // PDFs of other producers may hold a/proof.txt and b/proof.txt, both read as proof.txt.
    assertEquals(java.util.List.of("proof.txt",
                                   "Proof-2.txt",
                                   "PROOF-3.TXT",
                                   "noext",
                                   "NOEXT-2"),
                 io.extractionNames(dir.resolve("none"),
                                    java.util.List.of("proof.txt",
                                                      "Proof.txt",
                                                      "PROOF.TXT",
                                                      "noext",
                                                      "NOEXT"),
                                    false));
  }

  @Test
  void namesThatDifferOnlyInUnicodeFormOrCaseGetDistinctFiles() {
    var io = new Io(new ByteArrayInputStream(new byte[0]),
                    new PrintStream(new ByteArrayOutputStream()));
    // NFC and NFD of the same name are one file on macOS; case folding combines with it
    assertEquals(java.util.List.of("\u00e9.txt",
                                   "e\u0301-2.txt",
                                   "\u00c9-3.TXT",
                                   "E\u0301-4.txt"),
                 io.extractionNames(dir.resolve("none"),
                                    java.util.List.of("\u00e9.txt",
                                                      "e\u0301.txt",
                                                      "\u00c9.TXT",
                                                      "E\u0301.txt"),
                                    true));
  }

  @Test
  void multiCharacterAndFinalCaseFoldingsGetDistinctFiles() {
    var io = new Io(new ByteArrayInputStream(new byte[0]),
                    new PrintStream(new ByteArrayOutputStream()));
    // a file system with full case folding keeps each pair in one file
    assertEquals(java.util.List.of("\u00df.txt",
                                   "ss-2.txt",
                                   "SS-3.TXT",
                                   "\u03a3.txt",
                                   "\u03c2-2.txt",
                                   "\u03c3-3.txt",
                                   "\ufb01.txt",
                                   "fi-2.txt"),
                 io.extractionNames(dir.resolve("none"),
                                    java.util.List.of("\u00df.txt",
                                                      "ss.txt",
                                                      "SS.TXT",
                                                      "\u03a3.txt",
                                                      "\u03c2.txt",
                                                      "\u03c3.txt",
                                                      "\ufb01.txt",
                                                      "fi.txt"),
                                    true));
  }

  @Test
  void extractionNeverFollowsSymbolicLinks()
      throws IOException {
    Files.writeString(dir.resolve("note.txt"),
                      "attached");
    Path pdf = dir.resolve("note.pdf");
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-facturx",
                     invoiceJson.toString(),
                     "--pdf",
                     visualPdf.toString(),
                     "--profile",
                     "en16931",
                     "--attach",
                     dir.resolve("note.txt").toString(),
                     "-o",
                     pdf.toString()).exitCode());
    Path target = dir.resolve("precious.txt");
    Files.writeString(target,
                      "keep");
    Path out = dir.resolve("linked");
    Files.createDirectories(out);
    try {
      Files.createSymbolicLink(out.resolve("note.txt"),
                               target);
    } catch (UnsupportedOperationException | IOException e) {
      org.junit.jupiter.api.Assumptions.assumeTrue(false,
                                                   "no symbolic links here");
    }
    for (String[] extra : new String[][] { {},
                                           { "--overwrite" } }) {
      var args = new java.util.ArrayList<>(java.util.List.of("attachments",
                                                              pdf.toString(),
                                                              "--extract",
                                                              out.toString()));
      args.addAll(java.util.List.of(extra));
      var result = run(args.toArray(String[]::new));
      assertEquals(PanioloCli.EXIT_ERROR,
                   result.exitCode());
      assertTrue(result.err()
                       .contains("symbolic link"),
                 result.err());
      assertEquals("keep",
                   Files.readString(target));
    }
  }

  @Test
  void strictTemplatesWriteOnlyPdfA()
      throws IOException {
    Path strict = dir.resolve("strict.pdf");
    var created = run("to-facturx",
                      invoiceJson.toString(),
                      "--pdf",
                      visualPdf.toString(),
                      "--profile",
                      "en16931",
                      "--strict-pdf-templates",
                      "-o",
                      strict.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 created.exitCode(),
                 created.err());

    // The metadata still declare PDF/A, but a page uses a font that is not embedded.
    Path declaredOnly = dir.resolve("declared-only.pdf");
    try (var document = org.apache.pdfbox.Loader.loadPDF(visualPdf.toFile())) {
      var page = document.getPage(0);
      try (var content = new org.apache.pdfbox.pdmodel.PDPageContentStream(document,
                                                                           page,
                                                                           org.apache.pdfbox.pdmodel.PDPageContentStream.AppendMode.APPEND,
                                                                           true,
                                                                           true)) {
        content.beginText();
        content.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA),
                        10);
        content.showText("x");
        content.endText();
      }
      document.save(declaredOnly.toFile());
    }
    Path refused = dir.resolve("refused.pdf");
    var rejected = run("to-facturx",
                       invoiceJson.toString(),
                       "--pdf",
                       declaredOnly.toString(),
                       "--profile",
                       "en16931",
                       "--strict-pdf-templates",
                       "-o",
                       refused.toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 rejected.exitCode());
    assertTrue(rejected.err()
                       .contains("The PDF does not conform to PDF/A: PDFA-"),
               rejected.err());
    assertTrue(Files.notExists(refused));
  }

  @Test
  void embedsExistingXmlUnchanged()
      throws IOException {
    Path xml = dir.resolve("received.xml");
    var written = run("to-xml",
                      invoiceJson.toString(),
                      "--syntax",
                      "CII",
                      "-o",
                      xml.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 written.exitCode(),
                 written.err());
    // XML of another producer: the comment would be lost by to-facturx.
    Files.writeString(xml,
                      Files.readString(xml)
                           .replace("<rsm:ExchangedDocument>",
                                    "<!-- other producer --><rsm:ExchangedDocument>"));
    Path pdf = dir.resolve("embedded.pdf");
    var embedded = run("embed-xml",
                       xml.toString(),
                       "--pdf",
                       visualPdf.toString(),
                       "--profile",
                       "en16931",
                       "-o",
                       pdf.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 embedded.exitCode(),
                 embedded.err());
    assertArrayEquals(Files.readAllBytes(xml),
                      Paniolo.create()
                             .extractXml(Files.readAllBytes(pdf)));

    // A profile conflict is rejected before anything is written.
    var conflict = run("embed-xml",
                       xml.toString(),
                       "--pdf",
                       visualPdf.toString(),
                       "--profile",
                       "basic",
                       "-o",
                       dir.resolve("conflict.pdf")
                          .toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 conflict.exitCode());
    assertTrue(conflict.err()
                       .contains("requires specification identifier"),
               conflict.err());
    assertTrue(Files.notExists(dir.resolve("conflict.pdf")));

    // An invalid XML is embedded, but reported with exit code 1.
    Path invalid = dir.resolve("invalid.xml");
    Files.writeString(invalid,
                      Files.readString(xml)
                           .replace("<ram:DuePayableAmount>",
                                    "<ram:DuePayableAmount>1"));
    var reported = run("embed-xml",
                       invalid.toString(),
                       "--pdf",
                       visualPdf.toString(),
                       "--profile",
                       "en16931",
                       "-o",
                       dir.resolve("invalid.pdf")
                          .toString());
    assertEquals(PanioloCli.EXIT_INVALID,
                 reported.exitCode(),
                 reported.err());
    // The rules of Factur-X 1.10.0 flag the finding fatal, those of 1.09.2 give it no flag (error).
    assertTrue(reported.err()
                       .contains("ERROR ") || reported.err()
                                                      .contains("FATAL "),
               reported.err());
  }

  /**
   * Standard error often ends in a log: it has rule, severity, and location, but no values of the invoice.
   * The complete report needs an option.
   */
  @Test
  void theFindingsOfEmbeddingDoNotQuoteTheInvoice()
      throws IOException {
    Path xml = dir.resolve("quoted.xml");
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-xml",
                     invoiceJson.toString(),
                     "--syntax",
                     "CII",
                     "-o",
                     xml.toString()).exitCode());
    String content = Files.readString(xml);
    String[][] cases = {
        // schema: the message quotes the value
        { "schema",
          content.replaceFirst("<ram:DuePayableAmount>[^<]*",
                               "<ram:DuePayableAmount>DE00SECRET4711"),
          "DE00SECRET4711",
          "XSD (cvc-" },
        // rules that cannot be evaluated: the message quotes both values
        { "rules",
          content.replaceFirst("(<ram:DuePayableAmount>)[^<]*(</ram:DuePayableAmount>)",
                               "$1471147.11$2$1471147.12$2"),
          "471147.1",
          " at /rsm:CrossIndustryInvoice/" } };
    for (String[] one : cases) {
      Path invalid = Files.writeString(dir.resolve(one[0] + "-quoted.xml"),
                                       one[1]);
      Path report = dir.resolve(one[0] + "-report.xml");
      var  result = run("embed-xml",
                        invalid.toString(),
                        "--pdf",
                        visualPdf.toString(),
                        "--profile",
                        "en16931",
                        "--report",
                        report.toString(),
                        "-o",
                        dir.resolve(one[0] + ".pdf")
                           .toString());
      assertEquals(PanioloCli.EXIT_INVALID,
                   result.exitCode(),
                   result.err());
      assertTrue(!result.err()
                        .contains(one[2]) && !result.out()
                                                    .contains(one[2]),
                 result.err());
      assertTrue(result.err()
                       .contains(one[3]),
                 result.err());
      String complete = Files.readString(report);
      assertTrue(complete.contains("<document sha256=") && complete.contains("<xml sha256="),
                 complete);
      if (one[0].equals("schema")) {
        assertTrue(complete.contains(one[2]),
                   complete);
      }
    }

    // What is refused before embedding does not quote the invoice either.
    String identifier = FacturXProfile.EN16931.getSpecificationId();
    assertTrue(content.contains(identifier));
    Path other = Files.writeString(dir.resolve("other-quoted.xml"),
                                   content.replace(identifier,
                                                   "DE00SECRET4711"));
    var refused = run("embed-xml",
                      other.toString(),
                      "--pdf",
                      visualPdf.toString(),
                      "--profile",
                      "en16931",
                      "-o",
                      dir.resolve("other.pdf")
                         .toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 refused.exitCode());
    assertTrue(refused.err()
                      .contains(identifier + " at /rsm:CrossIndustryInvoice/") && !refused.err()
                                                                                          .contains("SECRET"),
               refused.err());
  }

  /**
   * The report has a file of its own, whatever path leads to the PDF or to a file that is read. Nothing
   * is written otherwise.
   */
  @Test
  void theReportOfEmbeddingReplacesNoOtherFile()
      throws IOException {
    Path folder = Files.createDirectories(dir.resolve("targets"));
    Path xml    = folder.resolve("invoice.xml");
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-xml",
                     invoiceJson.toString(),
                     "--syntax",
                     "CII",
                     "-o",
                     xml.toString()).exitCode());
    Path visual   = Files.copy(visualPdf,
                               folder.resolve("visual.pdf"));
    Path sheet    = Files.writeString(folder.resolve("sheet.csv"),
                                      "a;b");
    Path existing = Files.writeString(folder.resolve("existing.pdf"),
                                      "existing");
    Path missing  = folder.resolve("missing.pdf");
    var  same     = new ArrayList<Path[]>();
    for (Path file : List.of(xml,
                             visual,
                             sheet,
                             existing,
                             missing)) {
      same.add(new Path[] { file,
                            file });
      same.add(new Path[] { folder.resolve("none/../" + file.getFileName()),
                            file });
      if (!System.getProperty("os.name")
                 .startsWith("Windows")) {
        same.add(new Path[] { Files.createSymbolicLink(folder.resolve("symbolic-" + file.getFileName()),
                                                       file.getFileName()),
                              file });
        if (!file.equals(missing)) {
          same.add(new Path[] { Files.createLink(folder.resolve("hard-" + file.getFileName()),
                                                 file),
                                file });
        }
      }
    }
    if (!System.getProperty("os.name")
               .startsWith("Windows")) {
      Path linked = Files.createSymbolicLink(dir.resolve("linked-targets"),
                                             folder);
      same.add(new Path[] { linked.resolve("missing.pdf"),
                            missing });
      same.add(new Path[] { linked.resolve("new/missing.pdf"),
                            folder.resolve("new/missing.pdf") });
    }
    var before = contents(folder);
    for (Path[] paths : same) {
      boolean input  = List.of(xml,
                               visual,
                               sheet)
                           .contains(paths[1]);
      var     result = embed(xml,
                             visual,
                             sheet,
                             paths[0],
                             input ?
                             folder.resolve("other.pdf") :
                             paths[1]);
      assertEquals(PanioloCli.EXIT_ERROR,
                   result.exitCode(),
                   paths[0].toString());
      assertTrue(result.err()
                       .contains(input ?
                                 "--report must not replace a file that is read" :
                                 "--report and --output need different files"),
                 paths[0] + ": " + result.err());
      assertEquals(before,
                   contents(folder),
                   paths[0].toString());
    }
    for (Path none : List.of(Path.of("-"),
                             folder)) {
      assertEquals(PanioloCli.EXIT_ERROR,
                   embed(xml,
                         visual,
                         sheet,
                         none,
                         existing).exitCode());
    }
    // The PDF cannot be written, so the report does not replace the one of an earlier run.
    assertEquals(PanioloCli.EXIT_ERROR,
                 embed(xml,
                       visual,
                       sheet,
                       existing,
                       folder).exitCode());
    assertEquals(before,
                 contents(folder));

    // Both at their targets: new files, existing files, and a link that stays one.
    Path report = folder.resolve("new/report.xml");
    for (Path output : List.of(folder.resolve("new/embedded.pdf"),
                               folder.resolve("new/embedded.pdf"),
                               System.getProperty("os.name")
                                     .startsWith("Windows") ?
                               existing :
                               folder.resolve("symbolic-existing.pdf"))) {
      boolean link   = Files.isSymbolicLink(output);
      var     result = embed(xml,
                             visual,
                             sheet,
                             report,
                             output);
      assertEquals(PanioloCli.EXIT_OK,
                   result.exitCode(),
                   result.err());
      assertTrue(Files.readString(report)
                      .contains("<document sha256="));
      assertTrue(Paniolo.isPdf(Files.readAllBytes(output)));
      assertEquals(link,
                   Files.isSymbolicLink(output));
      Files.writeString(report,
                        "earlier");
    }
    assertTrue(Paniolo.isPdf(Files.readAllBytes(existing)));
    // Standard output has the PDF alone.
    var printed = embed(xml,
                        visual,
                        sheet,
                        report,
                        null);
    assertEquals(PanioloCli.EXIT_OK,
                 printed.exitCode(),
                 printed.err());
    assertTrue(printed.out()
                      .startsWith("%PDF-"));
    assertTrue(Files.readString(report)
                    .contains("<document sha256="));
    try (var files = Files.walk(folder)) {
      assertTrue(files.noneMatch(file -> file.toString()
                                             .endsWith(".tmp")));
    }
  }

  private Result embed(Path xml,
                       Path visual,
                       Path sheet,
                       Path report,
                       Path output) {
    var arguments = new ArrayList<>(List.of("embed-xml",
                                            xml.toString(),
                                            "--pdf",
                                            visual.toString(),
                                            "--profile",
                                            "en16931",
                                            "--attach",
                                            sheet.toString(),
                                            "--report",
                                            report.toString()));
    if (output != null) {
      arguments.addAll(List.of("-o",
                               output.toString()));
    }
    return run(arguments.toArray(String[]::new));
  }

  /**
   * The files in a directory with their contents.
   */
  private static Map<String, String> contents(Path directory)
      throws IOException {
    var contents = new TreeMap<String, String>();
    try (var files = Files.walk(directory)) {
      for (Path file : files.toList()) {
        contents.put(file.toString(),
                     Files.isRegularFile(file) ?
                     new String(Files.readAllBytes(file),
                                StandardCharsets.ISO_8859_1) :
                     "");
      }
    }
    return contents;
  }

  @Test
  void reportsCalculationFindingsOnRequest()
      throws IOException {
    // Factur-X EN 16931 has no rule for the line net amount; the calculation check finds it.
    Path xml = copy("calculation-line-net-amount.xml");
    var plain = run("validate",
                    xml.toString(),
                    "--profile",
                    "en16931");
    assertEquals(PanioloCli.EXIT_OK,
                 plain.exitCode(),
                 plain.out());
    assertTrue(!plain.out()
                     .contains("PANIOLO-CALC"),
               plain.out());
    var checked = run("validate",
                      xml.toString(),
                      "--profile",
                      "en16931",
                      "--calculation-check");
    // A warning of the calculation check does not make the document invalid.
    assertEquals(PanioloCli.EXIT_OK,
                 checked.exitCode(),
                 checked.out());
    assertTrue(checked.out()
                      .contains("PANIOLO-CALC-LINE-NET-AMOUNT"),
               checked.out());
  }

  @Test
  void checksFacturXAgainstEn16931OnRequest()
      throws IOException {
    Path xml = copy("calculation-line-net-amount.xml");
    Files.writeString(xml,
                      Files.readString(xml)
                           .replaceFirst("(<ram:NetPriceProductTradePrice>\\s*<ram:ChargeAmount)>",
                                         "$1 currencyID=\"EUR\">"));
    var plain = run("validate",
                    xml.toString(),
                    "--profile",
                    "en16931");
    assertEquals(PanioloCli.EXIT_OK,
                 plain.exitCode(),
                 plain.out());
    var checked = run("validate",
                      xml.toString(),
                      "--profile",
                      "en16931",
                      "--en16931-check");
    assertEquals(PanioloCli.EXIT_INVALID,
                 checked.exitCode(),
                 checked.out());
    assertTrue(checked.out()
                      .contains("CII-DT-031"),
               checked.out());
  }

  @Test
  void writesReadsAndValidatesOrders() {
    var xml = run("order",
                  "to-xml",
                  orderJson.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 xml.exitCode(),
                 xml.err());
    var stdin = new ByteArrayInputStream(xml.out()
                                            .getBytes(StandardCharsets.UTF_8));
    var read = run(stdin,
                   "order",
                   "read",
                   "-");
    assertTrue(read.out()
                   .contains("\"number\""),
               read.out());

    Path pdf = dir.resolve("order-x.pdf");
    assertEquals(PanioloCli.EXIT_OK,
                 run("order",
                     "to-pdf",
                     orderJson.toString(),
                     "--pdf",
                     visualPdf.toString(),
                     "-o",
                     pdf.toString()).exitCode());
    var valid = run("order",
                    "validate",
                    pdf.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 valid.exitCode(),
                 valid.out());
  }

  @Test
  void writesReadsAndValidatesDespatchAdvices() {
    var cida = run("despatch-advice",
                   "to-xml",
                   "--syntax",
                   "cida",
                   adviceJson.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 cida.exitCode(),
                 cida.err());
    assertTrue(cida.out()
                   .contains("CIDA"),
               cida.out());

    Path pdf = dir.resolve("delivery-note.pdf");
    assertEquals(PanioloCli.EXIT_OK,
                 run("despatch-advice",
                     "to-pdf",
                     adviceJson.toString(),
                     "--pdf",
                     visualPdf.toString(),
                     "-o",
                     pdf.toString()).exitCode());
    assertEquals(PanioloCli.EXIT_OK,
                 run("despatch-advice",
                     "validate",
                     pdf.toString()).exitCode());
    assertTrue(run("despatch-advice",
                   "read",
                   pdf.toString()).out()
                                  .contains("\"lines\""));
  }

  @Test
  void validatesADirectoryTreeCompletely()
      throws IOException {
    Path tree = dir.resolve("tree");
    Path sub  = Files.createDirectories(tree.resolve("sub/deeper"))
                     .getParent();
    Files.createDirectories(tree.resolve("archive"));
    String valid = Files.readString(copy("xrechnung.xml"));
    String invalid = valid.replaceAll("<ram:BuyerReference>[^<]*</ram:BuyerReference>",
                                      "");
    Files.writeString(tree.resolve("valid.xml"),
                      valid);
    Files.copy(visualPdf,
               tree.resolve("no-invoice.pdf"));
    Files.writeString(tree.resolve("notes.txt"),
                      "not a document");
    Files.writeString(sub.resolve("invalid.xml"),
                      invalid);
    Files.writeString(sub.resolve("unsupported.xml"),
                      "<Order xmlns=\"urn:example\"/>");
    Files.writeString(sub.resolve("deeper/broken.xml"),
                      "<unclosed>");
    Files.writeString(tree.resolve("archive/old.xml"),
                      invalid);
    Path locked = Files.writeString(sub.resolve("locked.xml"),
                                    valid);
    boolean unreadable = locked.toFile()
                               .setReadable(false) && !Files.isReadable(locked);
    try {
      var text = run("validate",
                     tree.toString(),
                     "--recursive",
                     "--exclude",
                     "archive/**",
                     "--summary");
      // Not processed: broken, unsupported and, if the file system denies reading, locked.
      int errors = unreadable ?
                   3 :
                   2;
      assertEquals(PanioloCli.EXIT_ERROR,
                   text.exitCode(),
                   text.out());
      var lines = text.out()
                      .lines()
                      .filter(line -> line.startsWith(tree.toString()))
                      .toList();
      assertEquals(6,
                   lines.size(),
                   text.out());
      assertTrue(lines.stream()
                      .noneMatch(line -> line.contains("notes.txt") || line.contains("archive")),
                 text.out());
      long validLines = lines.stream()
                             .filter(line -> line.contains(": valid ("))
                             .count();
      long invalidLines = lines.stream()
                               .filter(line -> line.contains(": invalid ("))
                               .count();
      long errorLines = lines.stream()
                             .filter(line -> line.contains(": error ("))
                             .count();
      assertEquals(errors,
                   errorLines,
                   text.out());
      assertTrue(text.out()
                     .contains("Summary: 6 files, " + validLines + " valid, " + invalidLines + " invalid, " + errorLines + " not processed"),
                 text.out());
      assertTrue(text.err()
                     .contains("broken.xml") && text.err()
                                                    .contains("unsupported.xml"),
                 text.err());

      // JSON Lines: one object per file and a summary that adds up.
      var json = run("validate",
                     tree.toString(),
                     "-r",
                     "--exclude",
                     "archive/**",
                     "--summary",
                     "-f",
                     "json");
      var mapper = new ObjectMapper();
      var objects = new java.util.ArrayList<tools.jackson.databind.JsonNode>();
      for (String line : json.out()
                             .lines()
                             .toList()) {
        objects.add(mapper.readTree(line));
      }
      var total = objects.remove(objects.size() - 1);
      assertTrue(total.get("summary")
                      .asBoolean());
      assertEquals(objects.size(),
                   total.get("files")
                        .asInt());
      assertEquals(objects.stream()
                          .filter(o -> o.has("error"))
                          .count(),
                   total.get("errors")
                        .asLong());
      assertEquals(objects.stream()
                          .filter(o -> !o.has("error") && o.get("valid")
                                                           .asBoolean())
                          .count(),
                   total.get("valid")
                        .asLong());
      assertEquals(objects.stream()
                          .filter(o -> !o.has("error") && !o.get("valid")
                                                            .asBoolean())
                          .count(),
                   total.get("invalid")
                        .asLong());
      assertEquals(validLines,
                   total.get("valid")
                        .asLong());

      // Without --recursive only the files directly in the directory; --include narrows them.
      var flat = run("validate",
                     tree.toString(),
                     "--include",
                     "*.xml");
      assertEquals(PanioloCli.EXIT_OK,
                   flat.exitCode(),
                   flat.out());
      assertEquals(1,
                   flat.out()
                       .lines()
                       .filter(line -> line.startsWith(tree.toString()))
                       .count(),
                   flat.out());
      // Only invalid documents, no processing errors: exit code 1.
      assertEquals(PanioloCli.EXIT_INVALID,
                   run("validate",
                       tree.resolve("archive")
                           .toString(),
                       sub.resolve("invalid.xml")
                          .toString()).exitCode());
      assertEquals(2,
                   run("validate",
                       Files.createDirectories(dir.resolve("empty"))
                            .toString()).exitCode());
    } finally {
      locked.toFile()
            .setReadable(true);
    }
  }

  @Test
  void writesTheValidationReportAsPdf()
      throws IOException {
    Path xml = copy("xrechnung.xml");
    Path pdf = dir.resolve("report.pdf");
    var written = run("validate",
                      xml.toString(),
                      "-f",
                      "pdf",
                      "--lang",
                      "en",
                      "-o",
                      pdf.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 written.exitCode(),
                 written.err());
    assertTrue(Paniolo.isPdf(Files.readAllBytes(pdf)));
    // One document per report, like --format xml.
    assertEquals(2,
                 run("validate",
                     xml.toString(),
                     xml.toString(),
                     "-f",
                     "pdf").exitCode());
  }

  @Test
  void rejectsValidDocumentsByRule()
      throws IOException {
    // PEPPOL-EN16931-R120 is a warning in XRechnung: valid, but the receiving process may reject it.
    // The case of G13: the corpus file that Mustang rejects and Paniolo accepts with a warning.
    Path xml = copy("line-net-amount.xrechnung-ubl.xml");
    var plain = run("validate",
                    xml.toString());
    assertTrue(plain.out()
                    .contains("PEPPOL-EN16931-R120"),
               plain.out());
    assertEquals(PanioloCli.EXIT_OK,
                 plain.exitCode(),
                 plain.out());
    var rejected = run("validate",
                       xml.toString(),
                       "--reject-rule",
                       "PEPPOL-EN16931-R120",
                       "--summary");
    assertEquals(PanioloCli.EXIT_INVALID,
                 rejected.exitCode(),
                 rejected.out());
    assertTrue(rejected.out()
                       .contains(": valid, rejected by policy: PEPPOL-EN16931-R120 ("),
               rejected.out());
    assertTrue(rejected.out()
                       .contains("Summary: 1 files, 0 valid, 0 invalid, 1 rejected by policy, 0 not processed"),
               rejected.out());
    var json = new ObjectMapper().readTree(run("validate",
                                               xml.toString(),
                                               "--reject-rule",
                                               "PEPPOL-EN16931-R120",
                                               "-f",
                                               "json").out());
    assertTrue(json.get("valid")
                   .asBoolean());
    assertEquals(false,
                 json.get("accepted")
                     .asBoolean());
    assertEquals("PEPPOL-EN16931-R120",
                 json.get("blocking")
                     .get(0)
                     .asText());
  }

  @Test
  void separatesUsageAndProcessingErrors() {
    var missing = run("validate",
                      dir.resolve("missing.xml")
                         .toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 missing.exitCode());
    assertTrue(missing.err()
                      .startsWith("paniolo: File not found: "),
               missing.err());

    assertEquals(2,
                 run("validate").exitCode());
    assertEquals(2,
                 run("validate",
                     "--syntax",
                     "CII",
                     "--profile",
                     "BASIC",
                     visualPdf.toString()).exitCode());
    assertEquals(2,
                 run("validate",
                     "-f",
                     "xml",
                     visualPdf.toString(),
                     visualPdf.toString()).exitCode());
  }

  @Test
  void rendersPdfAndFacturXWithoutVisualPdf()
      throws IOException {
    Path pdf = dir.resolve("rendered.pdf");
    var rendered = run("to-pdf",
                       "--lang",
                       "en",
                       "--accent",
                       "01244F",
                       "-o",
                       pdf.toString(),
                       invoiceJson.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 rendered.exitCode(),
                 rendered.err());
    assertTrue(Paniolo.isPdf(Files.readAllBytes(pdf)));

    Path facturX = dir.resolve("rendered-facturx.pdf");
    var hybrid = run("to-facturx",
                     "--profile",
                     "EN16931",
                     "-o",
                     facturX.toString(),
                     invoiceJson.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 hybrid.exitCode(),
                 hybrid.err());
    var valid = run("validate",
                    facturX.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 valid.exitCode(),
                 valid.out());

    assertEquals(PanioloCli.EXIT_ERROR,
                 run("to-pdf",
                     "--accent",
                     "blue",
                     invoiceJson.toString()).exitCode());

    Path preview = dir.resolve("preview.pdf");
    var watermarked = run("to-pdf",
                          "--watermark",
                          "PREVIEW",
                          "-o",
                          preview.toString(),
                          invoiceJson.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 watermarked.exitCode(),
                 watermarked.err());
    assertTrue(Paniolo.isPdf(Files.readAllBytes(preview)));
    var rejected = run("to-facturx",
                       "--profile",
                       "EN16931",
                       "--watermark",
                       "PREVIEW",
                       "-o",
                       dir.resolve("preview-facturx.pdf")
                          .toString(),
                       invoiceJson.toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 rejected.exitCode());
    assertTrue(rejected.err()
                       .contains("watermark"),
               rejected.err());

    Path a1 = dir.resolve("a1.pdf");
    var pdfA1 = run("to-pdf",
                    "--pdf-profile",
                    "pdf_a_1b",
                    "-o",
                    a1.toString(),
                    invoiceJson.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 pdfA1.exitCode(),
                 pdfA1.err());
    assertTrue(new String(Files.readAllBytes(a1),
                          java.nio.charset.StandardCharsets.ISO_8859_1).startsWith("%PDF-1.4"));
    Path pdf20 = dir.resolve("preview20.pdf");
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-pdf",
                     "--pdf-profile",
                     "PREVIEW_2_0",
                     "-o",
                     pdf20.toString(),
                     invoiceJson.toString()).exitCode());
    assertTrue(new String(Files.readAllBytes(pdf20),
                          java.nio.charset.StandardCharsets.ISO_8859_1).startsWith("%PDF-2.0"));
    assertEquals(PanioloCli.EXIT_ERROR,
                 run("to-facturx",
                     "--profile",
                     "EN16931",
                     "--pdf-profile",
                     "PREVIEW",
                     "-o",
                     dir.resolve("preview-facturx2.pdf")
                        .toString(),
                     invoiceJson.toString()).exitCode());

    Path orderPdf = dir.resolve("rendered-order.pdf");
    var order = run("order",
                    "to-pdf",
                    "--lang",
                    "en",
                    "-o",
                    orderPdf.toString(),
                    orderJson.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 order.exitCode(),
                 order.err());
    assertEquals(PanioloCli.EXIT_OK,
                 run("order",
                     "validate",
                     orderPdf.toString()).exitCode());

    Path notePdf = dir.resolve("rendered-delivery-note.pdf");
    var note = run("despatch-advice",
                   "to-pdf",
                   "-o",
                   notePdf.toString(),
                   adviceJson.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 note.exitCode(),
                 note.err());
    assertEquals(PanioloCli.EXIT_OK,
                 run("despatch-advice",
                     "read",
                     notePdf.toString()).exitCode());
  }

  @Test
  void writesStandaloneHtml()
      throws IOException {
    Path xml = dir.resolve("invoice-visualize.xml");
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-xml",
                     invoiceJson.toString(),
                     "--syntax",
                     "cii",
                     "-o",
                     xml.toString()).exitCode());
    Path html = dir.resolve("invoice.html");
    var result = run("visualize",
                     "--validate",
                     "--lang",
                     "en",
                     "-o",
                     html.toString(),
                     xml.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 result.exitCode(),
                 result.err());
    String page = Files.readString(html);
    assertTrue(page.startsWith("<!doctype html>"),
               page);
    assertTrue(page.contains("<paniolo-viewer lang=\"en\">"),
               page);
    assertTrue(page.contains("id=\"paniolo-report\""),
               page);

    // Only a report of this very run is trusted, not one of a file.
    assertTrue(page.contains("trusted: true }"),
               page);
    var validated = run("validate",
                        "-f",
                        "xml",
                        xml.toString());
    assertTrue(validated.out()
                        .contains("<document sha256=\"" + ValidatedDocument.of(Files.readAllBytes(xml))
                                                                         .sha256() + "\""),
               validated.out());
    var report = Files.writeString(dir.resolve("visualize-report.xml"),
                                   validated.out());
    var withFile = run("visualize",
                       "--report",
                       report.toString(),
                       xml.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 withFile.exitCode(),
                 withFile.err());
    assertTrue(withFile.out()
                       .contains("trusted: false }"));

    var plain = run("visualize",
                    xml.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 plain.exitCode(),
                 plain.err());
    assertTrue(plain.out()
                    .contains("<html lang=\"de\">"));
    assertTrue(!plain.out()
                     .contains("id=\"paniolo-report\""));

    assertEquals(2,
                 run("visualize",
                     "--validate",
                     "--report",
                     xml.toString(),
                     xml.toString()).exitCode());
  }



  @Test
  void handlesUnknownDocumentsAsConfigured()
      throws IOException {
    Path folder = Files.createDirectories(dir.resolve("unknown-documents"));
    Files.copy(copy("xrechnung.xml"),
               folder.resolve("valid.xml"),
               java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    Path unknown = Files.writeString(folder.resolve("unknown.xml"),
                                     "<Order xmlns=\"urn:example\"/>");

    // Default: not an invoice is a processing error.
    var thrown = run("validate",
                     folder.toString(),
                     "--summary");
    assertEquals(PanioloCli.EXIT_ERROR,
                 thrown.exitCode(),
                 thrown.out());
    assertTrue(thrown.out()
                     .contains("unknown.xml: error (") && thrown.out()
                                                               .contains("1 valid, 0 invalid, 1 not processed"),
               thrown.out());

    // Compatibility mode: an invalid result with a FATAL finding, as Mustang reports it.
    var reported = run("--unknown-documents",
                       "report_invalid",
                       "validate",
                       folder.toString(),
                       "--summary");
    assertEquals(PanioloCli.EXIT_INVALID,
                 reported.exitCode(),
                 reported.out() + reported.err());
    assertTrue(reported.out()
                       .contains("unknown.xml: invalid (Unknown document, 1 errors") && reported.out()
                                                                                         .contains("PANIOLO-UNKNOWN-DOCUMENT") && reported.out()
                                                                                                                                         .contains("1 valid, 1 invalid, 0 not processed"),
               reported.out());
    assertTrue(reported.err()
                       .isEmpty(),
               reported.err());
    // An expected negative result is met in that mode.
    assertEquals(PanioloCli.EXIT_OK,
                 run("validate",
                     unknown.toString(),
                     "--unknown-documents",
                     "REPORT_INVALID",
                     "--expect",
                     "invalid").exitCode());
  }

  @Test
  void reportsRuleStatistics()
      throws IOException {
    Path xml = copy("xrechnung.xml");
    var plain = run("validate",
                    xml.toString());
    assertTrue(!plain.out()
                     .contains("statistics"),
               plain.out());
    var text = run("--rule-statistics",
                   "validate",
                   xml.toString());
    assertEquals(PanioloCli.EXIT_OK,
                 text.exitCode(),
                 text.out());
    assertTrue(text.out()
                   .lines()
                   .anyMatch(line -> line.startsWith("  statistics ") && line.contains(" fired rules, 0 failed asserts")),
               text.out());
    var json = new ObjectMapper().readTree(run("validate",
                                               xml.toString(),
                                               "--rule-statistics",
                                               "-f",
                                               "json").out());
    assertTrue(json.get("statistics")
                   .get("schematron")
                   .get(0)
                   .get("firedRules")
                   .asInt() > 0,
               json::toString);
    assertTrue(run("validate",
                   xml.toString(),
                   "--rule-statistics",
                   "-f",
                   "xml").out()
                         .contains("<statistics>"));
  }

  @Test
  void checksExpectedResults()
      throws IOException {
    Path corpus   = Files.createDirectories(dir.resolve("corpus"));
    Path positive = Files.createDirectories(corpus.resolve("positive"));
    Path negative = Files.createDirectories(corpus.resolve("negative"));
    String valid = Files.readString(copy("xrechnung.xml"));
    String invalid = valid.replaceAll("<ram:BuyerReference>[^<]*</ram:BuyerReference>",
                                      "");
    Files.writeString(positive.resolve("a.xml"),
                      valid);
    Files.writeString(negative.resolve("missing-buyer-reference.xml"),
                      invalid);

    // A positive and a negative corpus, each with its expectation.
    var ok = run("validate",
                 positive.toString(),
                 "--expect",
                 "valid",
                 "--summary");
    assertEquals(PanioloCli.EXIT_OK,
                 ok.exitCode(),
                 ok.out());
    assertTrue(ok.out()
                 .contains(": valid, as expected (") && ok.out()
                                                          .contains("1 as expected, 0 not as expected"),
               ok.out());
    var negatives = run("validate",
                        negative.toString(),
                        "--expect",
                        "invalid");
    assertEquals(PanioloCli.EXIT_OK,
                 negatives.exitCode(),
                 negatives.out());
    assertTrue(negatives.out()
                        .contains(": invalid, as expected ("),
               negatives.out());

    // A negative file in the positive corpus fails the run.
    Files.writeString(positive.resolve("b.xml"),
                      invalid);
    var regression = run("validate",
                         positive.toString(),
                         "--expect",
                         "valid",
                         "--summary",
                         "-f",
                         "json");
    assertEquals(PanioloCli.EXIT_INVALID,
                 regression.exitCode(),
                 regression.out());
    var mapper = new ObjectMapper();
    var lines  = regression.out()
                           .lines()
                           .toList();
    var b = mapper.readTree(lines.get(1));
    assertEquals("valid",
                 b.get("expected")
                  .asText());
    assertTrue(!b.get("asExpected")
                 .asBoolean(),
               regression.out());
    var summary = mapper.readTree(lines.get(2));
    assertEquals(1,
                 summary.get("asExpected")
                        .asInt());
    assertEquals(1,
                 summary.get("notAsExpected")
                        .asInt());

    // The expectation compares the acceptance: a document rejected by policy meets "invalid".
    for (String expectation : new String[] { "valid",
                                             "invalid" }) {
      var policy = mapper.readTree(run("validate",
                                       positive.resolve("a.xml")
                                               .toString(),
                                       "--fail-on-warnings",
                                       "--expect",
                                       expectation,
                                       "-f",
                                       "json").out());
      assertEquals(policy.get("accepted")
                         .asBoolean() == expectation.equals("valid"),
                   policy.get("asExpected")
                         .asBoolean(),
                   policy::toString);
    }

    // Per file expectations: the file wins over --expect; a listed file that is missing is an error.
    Path expectations = Files.writeString(corpus.resolve("expected.txt"),
                                          """
                                          # expected results of the corpus
                                          valid    positive/a.xml
                                          invalid  positive/b.xml
                                          invalid  negative/missing-buyer-reference.xml
                                          """);
    var mixed = run("validate",
                    corpus.toString(),
                    "-r",
                    "--expectations",
                    expectations.toString(),
                    "--summary");
    assertEquals(PanioloCli.EXIT_OK,
                 mixed.exitCode(),
                 mixed.out() + mixed.err());
    assertTrue(mixed.out()
                    .contains("3 as expected, 0 not as expected"),
               mixed.out());
    Files.writeString(expectations,
                      "valid positive/a.xml\nvalid positive/gone.xml\n");
    var missing = run("validate",
                      positive.resolve("a.xml")
                              .toString(),
                      "--expectations",
                      expectations.toString());
    assertEquals(PanioloCli.EXIT_ERROR,
                 missing.exitCode(),
                 missing.out());
    assertTrue(missing.out()
                      .contains("expected file was not validated") && missing.err()
                                                                           .contains("gone.xml"),
               missing.out() + missing.err());
    Files.writeString(expectations,
                      "probably positive/a.xml\n");
    assertEquals(2,
                 run("validate",
                     positive.toString(),
                     "--expectations",
                     expectations.toString()).exitCode());
  }

  @Test
  void listsTheInventoryOfADocumentStock()
      throws IOException {
    Path stock = Files.createDirectories(dir.resolve("stock/sub"))
                      .getParent();
    String xrechnung = Files.readString(copy("xrechnung.xml"));
    Files.writeString(stock.resolve("xrechnung.xml"),
                      xrechnung);
    Files.writeString(stock.resolve("sub/invalid.xml"),
                      xrechnung.replaceAll("<ram:BuyerReference>[^<]*</ram:BuyerReference>",
                                           ""));
    Files.writeString(stock.resolve("unknown.xml"),
                      "<Order xmlns=\"urn:example\"/>");
    Files.writeString(stock.resolve("broken.xml"),
                      "<unclosed>");
    Files.copy(visualPdf,
               stock.resolve("plain.pdf"));
    assertEquals(PanioloCli.EXIT_OK,
                 run("to-facturx",
                     invoiceJson.toString(),
                     "--pdf",
                     visualPdf.toString(),
                     "--profile",
                     "EN16931",
                     "-o",
                     stock.resolve("sub/factur-x.pdf")
                          .toString()).exitCode());
    assertEquals(PanioloCli.EXIT_OK,
                 run("order",
                     "to-xml",
                     orderJson.toString(),
                     "-o",
                     stock.resolve("order.xml")
                          .toString()).exitCode());

    var text = run("inventory",
                   stock.toString(),
                   "-r",
                   "--validate");
    assertEquals(PanioloCli.EXIT_OK,
                 text.exitCode(),
                 text.out() + text.err());
    String out = text.out();
    assertTrue(out.contains("xrechnung.xml: CII, XRECHNUNG 3.0 (urn:cen.eu:en16931:2017#compliant#urn:xeinkauf.de:kosit:xrechnung_3.0), type 380, valid"),
               out);
    assertTrue(out.contains("invalid.xml: CII, XRECHNUNG 3.0") && out.contains(", invalid\n"),
               out);
    assertTrue(out.contains("factur-x.pdf: PDF/CII, EN16931") && out.contains("producer Paniolo"),
               out);
    assertTrue(out.contains("order.xml: ORDER_X, BASIC"),
               out);
    assertTrue(out.contains("unknown.xml: UNKNOWN, not validated, root element {urn:example}Order"),
               out);
    assertTrue(out.lines()
                  // the parser message after the position is localized by the JDK, so only the locale-independent part is checked
                  .anyMatch(line -> line.contains("broken.xml: MALFORMED, not validated, ParseError at [row,col]:[1,11]")),
               out);
    assertTrue(out.contains("plain.pdf: PDF, producer"),
               out);
    assertTrue(out.contains("Summary: 7 files, 0 not readable") && out.contains("  Formats: CII 2, MALFORMED 1, ORDER_X 1, PDF 1, PDF/CII 1, UNKNOWN 1") &&
               out.contains("  Validation: 3 valid, 1 invalid, 3 not validated"),
               out);

    // JSON Lines with a summary that adds up to the entries.
    var json = run("inventory",
                   stock.toString(),
                   "-r",
                   "-f",
                   "json");
    var mapper  = new ObjectMapper();
    var entries = new java.util.ArrayList<tools.jackson.databind.JsonNode>();
    for (String line : json.out()
                           .lines()
                           .toList()) {
      entries.add(mapper.readTree(line));
    }
    var summary = entries.remove(entries.size() - 1);
    assertEquals(entries.size(),
                 summary.get("files")
                        .asInt());
    int counted = 0;
    for (var count : summary.get("formats")
                            .properties()) {
      counted += count.getValue()
                      .asInt();
    }
    assertEquals(entries.size(),
                 counted);
    assertEquals(2,
                 summary.get("profiles")
                        .get("XRECHNUNG 3.0")
                        .asInt());

    var only = run("inventory",
                   stock.toString(),
                   "--summary-only");
    assertTrue(only.out()
                   .startsWith("Summary: 5 files"),
               only.out());
    assertEquals(PanioloCli.EXIT_ERROR,
                 run("inventory",
                     dir.resolve("does-not-exist.xml")
                        .toString()).exitCode());
  }



  record Result(int exitCode, String out, String err) {
  }

  @Test
  void errorsOfJsonDoNotShowTheInvoice()
      throws IOException {
    String json = Files.readString(invoiceJson);
    assertTrue(json.contains("\"typeCode\""),
               json);
    String secret = json.replaceFirst("\\{",
                                      "{\"paymentTerms\": \"SECRET-1\",\"dueDate\": SECRET-2,");
    for (String[] options : new String[][] { {},
                                             { "--verbose" } }) {
      var args = new java.util.ArrayList<>(java.util.List.of("to-xml",
                                                             "-s",
                                                             "CII",
                                                             "-"));
      args.addAll(1,
                  java.util.List.of(options));
      var result = run(new ByteArrayInputStream(secret.getBytes(StandardCharsets.UTF_8)),
                       args.toArray(String[]::new));
      assertEquals(3,
                   result.exitCode(),
                   result.err());
      assertTrue(result.err()
                       .contains("Invalid Paniolo JSON: The JSON is malformed at ") &&
                 result.err()
                       .contains("line 1, column "),
                 result.err());
      assertTrue(!result.err()
                        .contains("SECRET") &&
                 !result.out()
                        .contains("SECRET"),
                 result.err());
    }
  }

  @Test
  void errorsOfTheModelDoNotShowTheInvoiceInJson()
      throws IOException {
    String json = Files.readString(invoiceJson);
    String secret = json.replaceFirst("\"netUnitPrice\"\\s*:\\s*[0-9.]+",
                                      "\"netUnitPrice\": -98765.43");
    assertTrue(!secret.equals(json));
    for (String[] options : new String[][] { {},
                                             { "--verbose" } }) {
      var args = new java.util.ArrayList<>(java.util.List.of("to-xml",
                                                             "-s",
                                                             "CII",
                                                             "-"));
      args.addAll(1,
                  java.util.List.of(options));
      var result = run(new ByteArrayInputStream(secret.replaceAll("(\"lines\"\\s*:\\s*\\[\\s*\\{\\s*\"id\"\\s*:\\s*)\"[^\"]*\"",
                                                                  "$1\"SECRET-1\"")
                                                      .getBytes(StandardCharsets.UTF_8)),
                       args.toArray(String[]::new));
      assertEquals(3,
                   result.exitCode(),
                   result.err());
      assertTrue(result.err()
                       .contains("Line ...: netUnitPrice must not be negative (BR-27)"),
                 result.err());
      assertTrue(!(result.err() + result.out()).contains("SECRET") && !(result.err() + result.out()).contains("98765"),
                 result.err());
    }
  }

  @Test
  void aPropertyThatIsGivenTwiceIsRefusedInJson()
      throws IOException {
    String json = Files.readString(invoiceJson);
    for (String twice : new String[] { json.replaceFirst("\\{",
                                                         "{\"number\":\"SECRET\","),
                                       json.replaceFirst("\\}\\s*$",
                                                         ",\"number\":\"SECRET\"}") }) {
      var result = run(new ByteArrayInputStream(twice.getBytes(StandardCharsets.UTF_8)),
                       "to-xml",
                       "--verbose",
                       "-s",
                       "CII",
                       "-");
      assertEquals(3,
                   result.exitCode(),
                   result.err());
      assertTrue(result.err()
                       .contains("The property \"number\" is given more than once at line "),
                 result.err());
      assertTrue(!(result.err() + result.out()).contains("SECRET"),
                 result.err());
    }
  }

  @Test
  void aNumberWithAHugeExponentEndsAtOnce()
      throws IOException {
    String json = Files.readString(invoiceJson)
                       .replaceFirst("(\"quantity\"\\s*:\\s*)[0-9.]+",
                                     "$18E+200000000");
    assertTrue(json.contains("8E+200000000"),
               json);
    var result = org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(java.time.Duration.ofSeconds(10),
                                                                            () -> run(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)),
                                                                                      "to-xml",
                                                                                      "-s",
                                                                                      "CII",
                                                                                      "-"));
    assertEquals(3,
                 result.exitCode(),
                 result.err());
    assertTrue(result.err()
                     .contains("A number has 200000001 characters without exponent, at most 64 are allowed"),
               result.err());
  }
}
