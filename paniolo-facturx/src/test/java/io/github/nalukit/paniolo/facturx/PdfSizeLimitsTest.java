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
import io.github.nalukit.paniolo.model.order.OrderTypeCode;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.validation.ValidationResult;
import io.github.nalukit.paniolo.xml.ReadMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.function.Executable;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A PDF beyond the limit is not parsed, whatever method receives it, and a stream is not read further
 * than one byte beyond the limit.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class PdfSizeLimitsTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final byte[]  INVOICE = PANIOLO.toFacturX(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                                                   InvoiceTypeCode.CODE_380)
                                                                          .build(),
                                                           TestPdfs.pdfA2b(),
                                                           FacturXProfile.EN16931);
  private static final byte[]  ORDER   = PANIOLO.toOrderXPdf(OrderSamples.basic(OrderTypeCode.ORDER)
                                                                         .build(),
                                                             TestPdfs.pdfA2b());
  private static final byte[]  ADVICE  = PANIOLO.toDespatchAdvicePdf(DespatchAdvicePdfTest.advice(),
                                                                     TestPdfs.pdfA2b());

  @AfterEach
  void restoreTheDefault() {
    System.clearProperty(Paniolo.MAX_PDF_BYTES);
    System.clearProperty(Paniolo.MAX_XML_BYTES);
  }

  /**
   * A stream that returns a few bytes at once, counts them, and notices when it is closed. After its
   * content it ends or repeats a blank without end.
   */
  private static final class Counting
      extends InputStream {
    private final byte[]  content;
    private final boolean endless;
    private       int     read;
    private       boolean closed;

    private Counting(byte[] content,
                     boolean endless) {
      this.content = content;
      this.endless = endless;
    }

    @Override
    public int read() {
      if (read >= content.length && !endless) {
        return -1;
      }
      int next = read < content.length ?
                 content[read] & 0xFF :
                 ' ';
      read++;
      return next;
    }

    @Override
    public int read(byte[] target,
                    int offset,
                    int length) {
      int count = 0;
      while (count < Math.min(length,
                              7)) {
        int next = read();
        if (next < 0) {
          return count == 0 ?
                 -1 :
                 count;
        }
        target[offset + count++] = (byte) next;
      }
      return count;
    }

    @Override
    public void close() {
      closed = true;
    }
  }

  private static void limit(int bytes) {
    System.setProperty(Paniolo.MAX_PDF_BYTES,
                       "" + bytes);
  }

  private static void assertRejected(int limit,
                                     Executable call) {
    assertEquals("The PDF is larger than " + limit + " bytes (system property paniolo.pdf.maxBytes)",
                 assertThrows(IllegalArgumentException.class,
                              call).getMessage());
  }

  private static void assertReported(int limit,
                                     ValidationResult result) {
    assertFalse(result.isValid());
    assertEquals(List.of(new ValidationMessage("PANIOLO-PDF-SIZE",
                                               Severity.FATAL,
                                               "The PDF is larger than " + limit + " bytes (system property paniolo.pdf.maxBytes); it was not checked",
                                               "",
                                               ValidationMessage.Stage.HYBRID)),
                 result.messages());
  }

  @Test
  void theLimitIsInclusive() {
    limit(INVOICE.length);
    var expected = PANIOLO.read(INVOICE);
    for (var stream : List.of(new Counting(INVOICE,
                                           false),
                              new Counting(INVOICE,
                                           false))) {
      assertEquals(expected,
                   PANIOLO.read(stream));
      assertFalse(stream.closed);
    }
    assertEquals(expected,
                 PANIOLO.read(new Counting(INVOICE,
                                           false),
                              ReadMode.LENIENT)
                        .invoice());
    assertTrue(PANIOLO.validate(new Counting(INVOICE,
                                             false))
                      .isValid());
    assertTrue(PANIOLO.isEInvoice(INVOICE));
  }

  @Test
  void aStreamIsReadUpToOneByteBeyondTheLimit() {
    int limit = INVOICE.length - 1;
    limit(limit);
    for (boolean endless : List.of(false,
                                   true)) {
      for (var call : List.<Function<InputStream, Object>>of(PANIOLO::read,
                                                             in -> PANIOLO.read(in,
                                                                                ReadMode.LENIENT))) {
        var stream = new Counting(INVOICE,
                                  endless);
        assertRejected(limit,
                       () -> call.apply(stream));
        assertEquals(limit + 1,
                     stream.read);
        assertFalse(stream.closed);
      }
      var stream = new Counting(INVOICE,
                                endless);
      assertReported(limit,
                     PANIOLO.validate(stream));
      assertEquals(limit + 1,
                   stream.read);
      assertFalse(stream.closed);
    }
  }

  /**
   * The limits are below the range in which the header of a PDF is searched.
   */
  @Test
  void aSmallLimitIsKeptWhileTheFormatIsDetected() {
    for (int limit : List.of(4,
                             5,
                             512,
                             1_027,
                             1_028,
                             1_029,
                             1_030)) {
      limit(limit);
      for (var call : List.<Function<InputStream, Object>>of(PANIOLO::read,
                                                             in -> PANIOLO.read(in,
                                                                                ReadMode.LENIENT))) {
        var stream = new Counting(INVOICE,
                                  false);
        assertRejected(limit,
                       () -> call.apply(stream));
        assertEquals(limit + 1,
                     stream.read);
        assertFalse(stream.closed);
      }
      var stream = new Counting(INVOICE,
                                false);
      assertReported(limit,
                     PANIOLO.validate(stream));
      assertEquals(limit + 1,
                   stream.read);
      assertFalse(stream.closed);
    }
  }

  /**
   * The limit ends before the header, so the format is not known yet and the range is read.
   */
  @Test
  void aHeaderBeyondASmallLimitIsFound() {
    limit(100);
    var stream = new Counting((" ".repeat(200) + "%PDF-1.7").getBytes(StandardCharsets.ISO_8859_1),
                              true);
    assertReported(100,
                   PANIOLO.validate(stream));
    assertEquals(1_029,
                 stream.read);
  }

  @Test
  void aSmallLimitForPdfsDoesNotApplyToXml() {
    byte[] xml = PANIOLO.extractXml(INVOICE);
    limit(100);
    assertEquals(PANIOLO.read(xml),
                 PANIOLO.read(new Counting(xml,
                                           false)));
  }

  /**
   * XML beyond the limit is refused before the PDF is parsed, unlike invalid XML, which is embedded and reported.
   */
  @Test
  void xmlIsEmbeddedUpToTheLimit() {
    byte[] xml = new String(PANIOLO.toBytes(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                                    InvoiceTypeCode.CODE_380)
                                                           .build(),
                                            InvoiceSyntax.CII),
                            StandardCharsets.UTF_8).replace("<ram:DuePayableAmount>",
                                                            "<ram:DuePayableAmount>1")
                                                   .getBytes(StandardCharsets.UTF_8);
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       Integer.toString(xml.length));
    var result = PANIOLO.embedXml(TestPdfs.pdfA2b(),
                                  xml,
                                  FacturXProfile.EN16931);
    assertFalse(result.isValid());
    assertArrayEquals(xml,
                      PANIOLO.extractXml(result.pdf()));

    System.setProperty(Paniolo.MAX_XML_BYTES,
                       Integer.toString(xml.length - 1));
    byte[] unreadable = "%PDF-1.7 not parsed".getBytes(StandardCharsets.ISO_8859_1);
    for (Executable call : List.<Executable>of(() -> PANIOLO.embedXml(unreadable,
                                                                      xml,
                                                                      FacturXProfile.EN16931),
                                               () -> PANIOLO.embedXml(unreadable,
                                                                      xml,
                                                                      FacturXProfile.EN16931,
                                                                      List.of()))) {
      assertEquals("The XML is larger than " + (xml.length - 1) + " bytes (system property " + Paniolo.MAX_XML_BYTES + ")",
                   assertThrows(IllegalArgumentException.class,
                                call).getMessage());
    }
  }

  @Test
  void theHeaderMayFollowOtherBytes() {
    // The last position that is accepted; the limit is that of a PDF, not of XML.
    limit(5_000);
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       "2000");
    for (int before : List.of(0,
                              1,
                              1_024)) {
      var stream = new Counting((" ".repeat(before) + "%PDF-1.7").getBytes(StandardCharsets.ISO_8859_1),
                                true);
      assertReported(5_000,
                     PANIOLO.validate(stream));
      assertEquals(5_001,
                   stream.read);
    }
    // One byte later it is no PDF.
    var stream = new Counting((" ".repeat(1_025) + "%PDF-1.7").getBytes(StandardCharsets.ISO_8859_1),
                              true);
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.read(stream));
    assertEquals(2_001,
                 stream.read);
  }

  @Test
  void everyMethodForAPdfHasTheLimit() {
    int limit = 4_000;
    limit(limit);
    // Not even a PDF after the header: it would be reported as damaged if it was parsed.
    byte[] pdf = Arrays.copyOf("%PDF-1.7 ".getBytes(StandardCharsets.ISO_8859_1),
                               limit + 1);
    var invoice = FacturXInvoices.invoice(FacturXProfile.EN16931,
                                          InvoiceTypeCode.CODE_380)
                                 .build();
    byte[] xml = PANIOLO.toBytes(invoice,
                                 io.github.nalukit.paniolo.config.InvoiceSyntax.CII);
    for (var call : List.<Executable>of(() -> PANIOLO.read(pdf),
                                        () -> PANIOLO.read(pdf,
                                                           ReadMode.LENIENT),
                                        () -> PANIOLO.importInvoice(pdf,
                                                                    ReadMode.LENIENT),
                                        () -> PANIOLO.producer(pdf),
                                        () -> PANIOLO.attachments(pdf),
                                        () -> PANIOLO.extractXml(pdf),
                                        () -> PANIOLO.extractOrderXml(pdf),
                                        () -> PANIOLO.extractDespatchAdviceXml(pdf),
                                        () -> PANIOLO.readOrder(pdf),
                                        () -> PANIOLO.readOrder(pdf,
                                                                true),
                                        () -> PANIOLO.readDespatchAdvice(pdf),
                                        () -> PANIOLO.migrateZugferd1(pdf),
                                        () -> PANIOLO.toFacturX(invoice,
                                                                pdf,
                                                                FacturXProfile.EN16931),
                                        () -> PANIOLO.embedXml(pdf,
                                                               xml,
                                                               FacturXProfile.EN16931),
                                        () -> PANIOLO.toOrderXPdf(OrderSamples.basic(OrderTypeCode.ORDER)
                                                                              .build(),
                                                                  pdf),
                                        () -> PANIOLO.toDespatchAdvicePdf(DespatchAdvicePdfTest.advice(),
                                                                          pdf))) {
      assertRejected(limit,
                     call);
    }
    assertReported(limit,
                   PANIOLO.validate(pdf));
    assertReported(limit,
                   PANIOLO.validateOrder(pdf));
    assertReported(limit,
                   PANIOLO.validateDespatchAdvice(pdf));
    assertReported(limit,
                   Paniolo.builder()
                          .calculationCheck(true)
                          .build()
                          .validate(pdf));
    assertFalse(PANIOLO.isEInvoice(pdf));
    assertTrue(PANIOLO.probe(pdf)
                      .isEmpty());
  }

  @Test
  void ordersAndDespatchAdvicesUpToTheLimitAreRead() {
    limit(ORDER.length);
    assertDoesNotThrow(() -> PANIOLO.readOrder(ORDER));
    assertTrue(PANIOLO.validateOrder(ORDER)
                      .messages()
                      .stream()
                      .noneMatch(message -> "PANIOLO-PDF-SIZE".equals(message.ruleId())));
    limit(ADVICE.length);
    assertDoesNotThrow(() -> PANIOLO.readDespatchAdvice(ADVICE));
  }

  @Test
  void theDefaultIs100MiB() {
    assertEquals(100 * 1024 * 1024,
                 Paniolo.maxPdfBytes());
    limit(1);
    assertEquals(1,
                 Paniolo.maxPdfBytes());
    System.setProperty(Paniolo.MAX_PDF_BYTES,
                       "100 MB");
    assertTrue(assertThrows(IllegalArgumentException.class,
                            Paniolo::maxPdfBytes).getMessage()
                                                 .contains(Paniolo.MAX_PDF_BYTES));
  }
}
