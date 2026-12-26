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
import io.github.nalukit.paniolo.config.PdfAttachment;
import io.github.nalukit.paniolo.config.PdfLayout;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.order.OrderTypeCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * XML and attachments beyond their limits are refused before the PDF is parsed or rendered, also if the service
 * provider is called without the facade.
 */
class EmbeddingLimitsTest {
  private static final Paniolo             PANIOLO    = Paniolo.create();
  private static final PdfBoxFacturXSupport SUPPORT    = new PdfBoxFacturXSupport();
  private static final byte[]              UNREADABLE = "%PDF-1.7 not parsed".getBytes(StandardCharsets.ISO_8859_1);

  @AfterEach
  void restoreTheDefault() {
    System.clearProperty(Paniolo.MAX_XML_BYTES);
  }

  private static byte[] invoiceXml() {
    return PANIOLO.toBytes(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                   InvoiceTypeCode.CODE_380)
                                          .build(),
                           InvoiceSyntax.CII);
  }

  private static void assertRefused(String message,
                                    List<Executable> calls) {
    for (int i = 0; i < calls.size(); i++) {
      assertEquals(message,
                   assertThrows(IllegalArgumentException.class,
                                calls.get(i),
                                "call " + i).getMessage(),
                   "call " + i);
    }
  }

  @Test
  void theProviderEmbedsXmlUpToTheLimit() {
    byte[] xml     = invoiceXml();
    byte[] visual  = TestPdfs.pdfA2b();
    byte[] invoice = SUPPORT.embed(visual,
                                   xml,
                                   FacturXProfile.EN16931);
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       Integer.toString(xml.length));
    assertArrayEquals(xml,
                      SUPPORT.extract(SUPPORT.embed(visual,
                                                    xml,
                                                    FacturXProfile.EN16931))
                             .xml());
    assertArrayEquals(xml,
                      SUPPORT.extract(SUPPORT.replaceInvoice(invoice,
                                                             xml,
                                                             FacturXProfile.EN16931))
                             .xml());
    // The provider does not look into the XML.
    assertArrayEquals(xml,
                      SUPPORT.extractOrder(SUPPORT.embedOrder(visual,
                                                              xml,
                                                              OrderSamples.comfort(OrderTypeCode.ORDER)
                                                                          .build()
                                                                          .profile(),
                                                              OrderTypeCode.ORDER,
                                                              List.of())));
    assertArrayEquals(xml,
                      SUPPORT.extractDespatchAdvice(SUPPORT.embedDespatchAdvice(visual,
                                                                                xml,
                                                                                List.of())));

    System.setProperty(Paniolo.MAX_XML_BYTES,
                       Integer.toString(xml.length - 1));
    assertRefused("The XML is larger than " + (xml.length - 1) + " bytes (system property " + Paniolo.MAX_XML_BYTES + ")",
                  List.of(() -> SUPPORT.embed(UNREADABLE,
                                              xml,
                                              FacturXProfile.EN16931),
                          () -> SUPPORT.embed(UNREADABLE,
                                              xml,
                                              FacturXProfile.EN16931,
                                              List.of()),
                          () -> SUPPORT.replaceInvoice(UNREADABLE,
                                                       xml,
                                                       FacturXProfile.EN16931),
                          () -> SUPPORT.embedOrder(UNREADABLE,
                                                   xml,
                                                   OrderSamples.comfort(OrderTypeCode.ORDER)
                                                               .build()
                                                               .profile(),
                                                   OrderTypeCode.ORDER,
                                                   List.of()),
                          () -> SUPPORT.embedDespatchAdvice(UNREADABLE,
                                                            xml,
                                                            List.of()),
                          // XML that Paniolo writes itself
                          () -> PANIOLO.toFacturX(FacturXInvoices.invoice(FacturXProfile.EN16931,
                                                                          InvoiceTypeCode.CODE_380)
                                                                 .build(),
                                                  UNREADABLE,
                                                  FacturXProfile.EN16931)));
  }

  @Test
  void attachmentsBeyondTheLimitsAreRefused() {
    // One content for all; the names are compared later.
    var large = PdfAttachment.of("large.bin",
                                 new byte[90 * 1024 * 1024],
                                 "application/octet-stream");
    assertAttachmentsRefused("The attachments are larger than 268435456 bytes together",
                             Collections.nCopies(3,
                                                 large));
    assertAttachmentsRefused("There are 1001 attachments, more than 1000",
                             Collections.nCopies(1_001,
                                                 PdfAttachment.of("small.bin",
                                                                  new byte[1],
                                                                  "application/octet-stream")));
  }

  private static void assertAttachmentsRefused(String message,
                                               List<PdfAttachment> attachments) {
    byte[] xml     = invoiceXml();
    var    invoice = FacturXInvoices.invoice(FacturXProfile.EN16931,
                                             InvoiceTypeCode.CODE_380)
                                    .build();
    var    order   = OrderSamples.comfort(OrderTypeCode.ORDER)
                                 .build();
    var    advice  = DespatchAdvicePdfTest.advice();
    assertRefused(message,
                  List.of(() -> SUPPORT.embed(UNREADABLE,
                                              xml,
                                              FacturXProfile.EN16931,
                                              attachments),
                          () -> SUPPORT.embedOrder(UNREADABLE,
                                                   xml,
                                                   order.profile(),
                                                   OrderTypeCode.ORDER,
                                                   attachments),
                          () -> SUPPORT.embedDespatchAdvice(UNREADABLE,
                                                            xml,
                                                            attachments),
                          () -> PANIOLO.embedXml(UNREADABLE,
                                                 xml,
                                                 FacturXProfile.EN16931,
                                                 attachments),
                          () -> PANIOLO.toFacturX(invoice,
                                                  UNREADABLE,
                                                  FacturXProfile.EN16931,
                                                  attachments),
                          () -> PANIOLO.toFacturX(invoice,
                                                  FacturXProfile.EN16931,
                                                  PdfLayout.defaults(),
                                                  attachments),
                          () -> PANIOLO.toOrderXPdf(order,
                                                    UNREADABLE,
                                                    attachments),
                          () -> PANIOLO.toOrderXPdf(order,
                                                    PdfLayout.defaults(),
                                                    attachments),
                          () -> PANIOLO.toDespatchAdvicePdf(advice,
                                                            UNREADABLE,
                                                            attachments),
                          () -> PANIOLO.toDespatchAdvicePdf(advice,
                                                            PdfLayout.defaults(),
                                                            attachments)));
  }

  @Test
  void asManyAttachmentsAsAllowedAreEmbedded() {
    var files = IntStream.range(0,
                                1_000)
                         .mapToObj(i -> PdfAttachment.of("file-%04d.txt".formatted(i),
                                                         Integer.toString(i)
                                                                .getBytes(StandardCharsets.UTF_8),
                                                         "text/plain"))
                         .toList();
    var result = PANIOLO.embedXml(TestPdfs.pdfA2b(),
                                  invoiceXml(),
                                  FacturXProfile.EN16931,
                                  files);
    assertEquals(files,
                 PANIOLO.attachments(result.pdf()));
  }
}
