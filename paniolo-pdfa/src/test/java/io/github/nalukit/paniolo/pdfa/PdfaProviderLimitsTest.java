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
import io.github.nalukit.paniolo.spi.FacturXSupport;
import io.github.nalukit.paniolo.spi.PdfaSupport;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;
import java.util.ServiceLoader;

import static io.github.nalukit.paniolo.pdfa.RawPdf.FLATE;
import static io.github.nalukit.paniolo.pdfa.RawPdf.deflated;
import static io.github.nalukit.paniolo.pdfa.RawPdf.repeated;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The limits of the PDF/A check hold for the provider itself, not only for the facade, and a document
 * shares them with the documents embedded in it.
 */
class PdfaProviderLimitsTest {
  private static final VeraPdfaSupport PDFA     = new VeraPdfaSupport();
  private static final String          METADATA = """
      <x:xmpmeta xmlns:x='adobe:ns:meta/'><rdf:RDF xmlns:rdf='http://www.w3.org/1999/02/22-rdf-syntax-ns#'>
      <rdf:Description rdf:about='' xmlns:pdfaid='http://www.aiim.org/pdfa/ns/id/'>
      <pdfaid:part>2</pdfaid:part><pdfaid:conformance>B</pdfaid:conformance></rdf:Description></rdf:RDF></x:xmpmeta>""";

  /**
   * A PDF/A-2 document; its embedded documents have to conform to PDF/A as well.
   */
  private static RawPdf document(String catalog,
                                 String page) {
    return new RawPdf().object(1,
                               "<</Type/Catalog/Pages 2 0 R/Metadata 4 0 R" + catalog + ">>")
                       .object(2,
                               "<</Type/Pages/Kids[3 0 R]/Count 1>>")
                       .object(3,
                               "<</Type/Page/Parent 2 0 R/MediaBox[0 0 100 100]/Resources<<>>" + page + ">>")
                       .stream(4,
                               "/Type/Metadata/Subtype/XML",
                               METADATA.getBytes(StandardCharsets.UTF_8));
  }

  /**
   * A document whose page expands to the given size.
   */
  private static byte[] expanding(int megabytes) {
    return document("",
                    "/Contents 5 0 R").stream(5,
                                              FLATE,
                                              repeated(" ",
                                                       megabytes))
                                      .withTable();
  }

  private static byte[] embedding(byte[] embedded,
                                  int times) {
    var names = new StringBuilder();
    for (int i = 0; i < times; i++) {
      names.append(String.format("(%05d) %d 0 R ",
                                 i,
                                 10 + 2 * i));
    }
    var pdf = document("/Names<</EmbeddedFiles<</Names[" + names + "]>>>>",
                       "");
    for (int i = 0; i < times; i++) {
      pdf.object(10 + 2 * i,
                 "<</Type/Filespec/F(a.pdf)/UF(a.pdf)/EF<</F " + (11 + 2 * i) + " 0 R>>>>")
         .stream(11 + 2 * i,
                 "/Type/EmbeddedFile" + FLATE,
                 deflated(embedded));
    }
    return pdf.withTable();
  }

  private static List<String> fatal(List<ValidationMessage> findings) {
    return findings.stream()
                   .filter(finding -> finding.severity() == Severity.FATAL)
                   .map(ValidationMessage::ruleId)
                   .toList();
  }

  @Test
  void aPdfBeyondTheLimitIsNotParsed() {
    byte[] pdf      = expanding(1);
    var    provider = ServiceLoader.load(PdfaSupport.class)
                                   .findFirst()
                                   .orElseThrow();
    String before = System.getProperty(Paniolo.MAX_PDF_BYTES);
    try {
      System.setProperty(Paniolo.MAX_PDF_BYTES,
                         Integer.toString(pdf.length));
      assertEquals(List.of(),
                   fatal(PDFA.validate(pdf)));
      System.setProperty(Paniolo.MAX_PDF_BYTES,
                         Integer.toString(pdf.length - 1));
      for (PdfaSupport support : List.of(PDFA,
                                         provider,
                                         // Also without the check that parses the PDF first.
                                         new VeraPdfaSupport(flavour -> {
                                         },
                                                             Optional::empty))) {
        var findings = support.validate(pdf);
        assertEquals(List.of("PDFA-LIMIT"),
                     fatal(findings));
        assertEquals(1,
                     findings.size());
        assertTrue(findings.getFirst()
                           .message()
                           .contains(Paniolo.MAX_PDF_BYTES));
      }
    } finally {
      if (before == null) {
        System.clearProperty(Paniolo.MAX_PDF_BYTES);
      } else {
        System.setProperty(Paniolo.MAX_PDF_BYTES,
                           before);
      }
    }
  }

  @Test
  void withoutTheCheckOfTheExtentNothingIsParsed() {
    var checked  = new boolean[1];
    var support  = new VeraPdfaSupport(flavour -> checked[0] = true,
                                       Optional::empty);
    var findings = support.validate(expanding(1));
    assertEquals(List.of("PDFA-NOT-CHECKED"),
                 fatal(findings));
    assertFalse(checked[0]);
  }

  /**
   * Several implementations of the SPI may be installed. One that does not enforce the limits must not
   * decide whether veraPDF starts, whatever its place in the list is.
   */
  @Test
  void onlyAnImplementationThatEnforcesTheLimitsIsUsed(@TempDir Path directory)
      throws Exception {
    String own      = "io.github.nalukit.paniolo.facturx.PdfBoxFacturXSupport";
    String others   = WithoutLimits.class.getName();
    byte[] pdf      = expanding(1);
    for (var installed : List.of(List.of(others,
                                         own),
                                 List.of(own,
                                         others))) {
      var found = VeraPdfaSupport.limiting(services(directory,
                                                    installed));
      assertEquals(own,
                   found.orElseThrow()
                        .getClass()
                        .getName());
      assertEquals(List.of(),
                   fatal(new VeraPdfaSupport(flavour -> {
                   },
                                             () -> found).validate(pdf)));
    }
    assertEquals(Optional.empty(),
                 VeraPdfaSupport.limiting(services(directory,
                                                   List.of(others))));

    var checked  = new boolean[1];
    var findings = new VeraPdfaSupport(flavour -> checked[0] = true,
                                       () -> Optional.of(new WithoutLimits())).validate(pdf);
    assertEquals(List.of("PDFA-NOT-CHECKED"),
                 fatal(findings));
    assertFalse(checked[0]);
  }

  /**
   * A class loader that has exactly the given implementations installed, in this order.
   */
  private static ClassLoader services(Path directory,
                                      List<String> implementations)
      throws IOException {
    Path file = Files.write(directory.resolve("services"),
                            implementations);
    var url = file.toUri()
                  .toURL();
    return new ClassLoader(PdfaProviderLimitsTest.class.getClassLoader()) {
      @Override
      public Enumeration<URL> getResources(String name)
          throws IOException {
        return name.equals("META-INF/services/" + FacturXSupport.class.getName()) ?
               Collections.enumeration(List.of(url)) :
               super.getResources(name);
      }
    };
  }

  /**
   * An implementation of others: it inherits the methods of the SPI that find nothing.
   */
  public static final class WithoutLimits
      implements FacturXSupport {
    @Override
    public byte[] embed(byte[] pdf,
                        byte[] xml,
                        FacturXProfile profile) {
      throw new UnsupportedOperationException();
    }

    @Override
    public EmbeddedInvoice extract(byte[] pdf) {
      throw new UnsupportedOperationException();
    }

    @Override
    public List<ValidationMessage> checkContainer(byte[] pdf) {
      return List.of();
    }
  }

  @Test
  void embeddedDocumentsShareTheLimitForTheContents() {
    byte[] embedded = expanding(60);
    assertEquals(List.of(),
                 fatal(PDFA.validate(embedding(embedded,
                                               2))));
    byte[] pdf      = embedding(embedded,
                                80);
    assertTrue(pdf.length < 200_000);
    // Each of them takes a quarter of a second; without a common limit, that would be 20 seconds.
    var findings = assertTimeoutPreemptively(Duration.ofSeconds(10),
                                             () -> PDFA.validate(pdf));
    assertEquals(List.of("PDFA-LIMIT"),
                 fatal(findings));
    var facade = assertTimeoutPreemptively(Duration.ofSeconds(10),
                                           () -> Paniolo.create()
                                                        .validate(pdf));
    assertEquals(List.of("PDFA-LIMIT"),
                 fatal(facade.messages(ValidationMessage.Stage.PDF_A)));
  }

  @Test
  void theNumberOfEmbeddedDocumentsIsLimited() {
    byte[] embedded = document("",
                               "").withTable();
    assertEquals(List.of(),
                 fatal(PDFA.validate(embedding(embedded,
                                               100))));
    assertEquals(List.of("PDFA-LIMIT"),
                 fatal(PDFA.validate(embedding(embedded,
                                               VeraPdfaSupport.MAX_EMBEDDED + 1))));
  }

  @Test
  void theFindingOfAnEmbeddedDocumentTellsWhyItIsNotChecked() {
    byte[] broken = "%PDF-1.7\nstartxref\n0\n%%EOF".getBytes(StandardCharsets.ISO_8859_1);
    assertEquals(List.of("PDFA-PARSE"),
                 fatal(PDFA.validate(embedding(broken,
                                               1))));
  }
}
