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
package io.github.nalukit.paniolo.pdflayout;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.Address;
import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.InvoiceNote;
import io.github.nalukit.paniolo.model.common.Party;
import io.github.nalukit.paniolo.model.common.TaxCategory;
import io.github.nalukit.paniolo.model.common.value.Country;
import io.github.nalukit.paniolo.model.common.value.DutyTaxFeeCategory;
import io.github.nalukit.paniolo.xml.ReadMode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The limit for the texts of a visual document. It concerns the rendering only.
 */
class PdfTextLimitsTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  WORDS   = "Lorem ipsum dolor ";

  private static Invoice withNotes(List<String> notes) {
    return TestInvoices.simple("R-1")
                       .notes(notes.stream()
                                   .map(InvoiceNote::of)
                                   .toList())
                       .build();
  }

  private static Invoice withStreet(String street) {
    return TestInvoices.simple("R-1")
                       .seller(Party.create()
                                    .name("Muster GmbH")
                                    .address(Address.create()
                                                    .street(street)
                                                    .city("Berlin")
                                                    .postalCode("10115")
                                                    .country(Country.DE)
                                                    .build())
                                    .vatId("DE123456788")
                                    .electronicAddress(TestInvoices.seller()
                                                                   .electronicAddress())
                                    .contact(TestInvoices.seller()
                                                         .contact())
                                    .build())
                       .build();
  }

  /**
   * Text of exactly this length, words with spaces and a letter at the end.
   */
  private static String words(int length) {
    return WORDS.repeat(length / WORDS.length() + 1)
                .substring(0,
                           length - 1) + "z";
  }

  /**
   * The characters of the texts of an invoice: the smallest limit with which it is rendered.
   */
  private static int length(Invoice invoice) {
    int low  = 1;
    int high = 100_000;
    while (low < high) {
      int middle = (low + high) >>> 1;
      System.setProperty(Paniolo.MAX_PDF_TEXT_LENGTH,
                         String.valueOf(middle));
      try {
        TextLimit.check(invoice);
        high = middle;
      } catch (IllegalArgumentException e) {
        low = middle + 1;
      }
    }
    System.clearProperty(Paniolo.MAX_PDF_TEXT_LENGTH);
    return low;
  }

  private static String text(byte[] pdf)
      throws IOException {
    try (var document = Loader.loadPDF(pdf)) {
      return new PDFTextStripper().getText(document);
    }
  }

  private static int pages(byte[] pdf)
      throws IOException {
    try (var document = Loader.loadPDF(pdf)) {
      return document.getNumberOfPages();
    }
  }

  private static int count(String text,
                           String part) {
    return text.split(part,
                      -1).length - 1;
  }

  private static void assertRefused(Invoice invoice) {
    String message = assertTimeoutPreemptively(Duration.ofSeconds(1),
                                               () -> assertThrows(IllegalArgumentException.class,
                                                                  () -> PANIOLO.toPdf(invoice)).getMessage());
    assertTrue(message.contains(String.valueOf(Paniolo.maxPdfTextLength())),
               message);
    assertTrue(message.contains(Paniolo.MAX_PDF_TEXT_LENGTH),
               message);
    assertTrue(message.length() < 300);
    assertFalse(message.contains("Lorem") || message.contains("xxx"),
                message);
  }

  @AfterEach
  void clearLimit() {
    System.clearProperty(Paniolo.MAX_PDF_TEXT_LENGTH);
  }

  @Test
  void tenMegabytesAreRefusedAtOnce() {
    // Classes and fonts are loaded before the time is measured.
    PANIOLO.toPdf(withNotes(List.of("x")));
    assertRefused(withNotes(List.of("x".repeat(10_000_000))));
    assertRefused(withNotes(List.of(words(10_000_000))));
    assertRefused(withNotes(Collections.nCopies(1_000,
                                                words(10_000))));
  }

  @Test
  void aTextAtTheLimitIsShownCompletely()
      throws IOException {
    int     others = length(withNotes(List.of("z"))) - 1;
    int     length = Paniolo.DEFAULT_MAX_PDF_TEXT_LENGTH - others;
    Invoice most   = withNotes(List.of(words(length)));
    String  text   = text(PANIOLO.toPdf(most));
    for (String word : WORDS.trim()
                            .split(" ")) {
      assertEquals(count(words(length),
                         word),
                   count(text,
                         word),
                   word);
    }
    assertRefused(withNotes(List.of(words(length + 1))));
    assertRefused(withNotes(List.of(words(length),
                                    "z")));
  }

  @Test
  void aWordAtTheLimitIsShownInTime()
      throws IOException {
    int     length  = 1_990_000;
    Invoice invoice = withNotes(List.of("§".repeat(length)));
    byte[]  pdf     = assertTimeoutPreemptively(Duration.ofSeconds(20),
                                                () -> PANIOLO.toPdf(invoice));
    assertEquals(length,
                 text(pdf).chars()
                          .filter(c -> c == '§')
                          .count());
  }

  @Test
  void theLimitIsConfigurable() {
    Invoice invoice = TestInvoices.rich(5);
    int     length  = length(invoice);
    assertEquals(2_000_000,
                 Paniolo.maxPdfTextLength());
    System.setProperty(Paniolo.MAX_PDF_TEXT_LENGTH,
                       String.valueOf(length));
    assertEquals(length,
                 Paniolo.maxPdfTextLength());
    assertDoesNotThrow(() -> PANIOLO.toPdf(invoice));
    System.setProperty(Paniolo.MAX_PDF_TEXT_LENGTH,
                       String.valueOf(length - 1));
    assertRefused(invoice);
  }

  @ParameterizedTest
  @ValueSource(strings = { "0",
                           "-1",
                           "many" })
  void anInvalidLimitIsReported(String value) {
    System.setProperty(Paniolo.MAX_PDF_TEXT_LENGTH,
                       value);
    assertTrue(assertThrows(IllegalArgumentException.class,
                            Paniolo::maxPdfTextLength).getMessage()
                                                      .contains(Paniolo.MAX_PDF_TEXT_LENGTH));
  }

  @Test
  void theLimitConcernsTheRenderingOnly() {
    Invoice invoice = TestInvoices.simple("R-1")
                                  .build();
    byte[]  xml     = PANIOLO.toBytes(invoice,
                                      InvoiceSyntax.CII);
    boolean valid   = PANIOLO.validate(xml)
                             .isValid();
    System.setProperty(Paniolo.MAX_PDF_TEXT_LENGTH,
                       "10");
    assertRefused(invoice);
    assertEquals("R-1",
                 PANIOLO.read(xml)
                        .number());
    assertEquals("R-1",
                 PANIOLO.importInvoice(xml,
                                       ReadMode.STRICT)
                        .invoice()
                        .number());
    assertEquals(valid,
                 PANIOLO.validate(xml)
                        .isValid());
  }

  @Test
  void theLimitAppliesToEveryKindOfDocument()
      throws IOException {
    var order = PANIOLO.readOrder(Files.readAllBytes(Path.of("src/test/resources/orderx/ORDER-X_EX01_ORDER_FULL_DATA-COMFORT.xml")),
                                  true);
    var quotation = QuotationLayoutTest.quotation();
    var advice    = PANIOLO.readDespatchAdvice(Files.readAllBytes(Path.of("src/test/resources/samples/despatch-advice-cida.xml")));
    PANIOLO.toPdf(order);
    PANIOLO.toPdf(quotation);
    PANIOLO.toPdf(advice);
    System.setProperty(Paniolo.MAX_PDF_TEXT_LENGTH,
                       "10");
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.toPdf(order));
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.toPdf(quotation));
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.toPdf(advice));
  }

  /**
   * The reader sets the exemption reason of a VAT category on every line, the document shows it once.
   */
  @Test
  void theReasonOfAVatCategoryCountsOnce() {
    var exempt = TaxCategory.create()
                            .code(DutyTaxFeeCategory.E)
                            .rate(BigDecimal.ZERO)
                            .exemptionReason(words(1_000))
                            .build();
    var lines  = new ArrayList<InvoiceLine>();
    for (int i = 0; i < 100; i++) {
      lines.add(InvoiceLine.create()
                           .id("1")
                           .name("a")
                           .quantity(BigDecimal.ONE)
                           .unitCode("H87")
                           .netUnitPrice(BigDecimal.ONE)
                           .tax(exempt)
                           .build());
    }
    int length = length(TestInvoices.simple("R-1")
                                    .lines(lines)
                                    .build());
    assertTrue(length > 1_000 && length < 2_000,
               () -> length + " characters");
  }

  @Test
  void aSenderThatDoesNotFitIntoTheFooterIsRefused()
      throws IOException {
    assertTrue(pages(PANIOLO.toPdf(withStreet(words(1_500)))) < 10);
    for (int length : new int[] { 4_000,
                                  100_000 }) {
      Invoice invoice = withStreet(words(length));
      String  message = assertTimeoutPreemptively(Duration.ofSeconds(2),
                                                  () -> assertThrows(IllegalArgumentException.class,
                                                                     () -> PANIOLO.toPdf(invoice)).getMessage());
      assertTrue(message.contains("footer"),
                 message);
    }
  }

  /**
   * The number is in the header of every following page, there only as far as the page may show it.
   */
  @Test
  void aLongNumberIsNotRepeatedInFull()
      throws IOException {
    String  number  = "7".repeat(100_000);
    Invoice invoice = TestInvoices.simple(number)
                                  .notes(List.of(InvoiceNote.of(words(1_000_000))))
                                  .build();
    byte[] pdf = assertTimeoutPreemptively(Duration.ofSeconds(30),
                                           () -> PANIOLO.toPdf(invoice));
    int  pages  = pages(pdf);
    long digits = text(pdf).chars()
                           .filter(c -> c == '7')
                           .count();
    assertTrue(pages > 100);
    assertTrue(digits >= number.length() && digits < 4L * number.length() + 600L * pages,
               () -> digits + " digits on " + pages + " pages");
  }
}
