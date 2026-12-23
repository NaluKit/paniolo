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
package io.github.nalukit.paniolo;

import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.validation.ValidationResult;
import io.github.nalukit.paniolo.xml.util.XmlDocuments;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.time.Duration;
import java.util.List;

import static io.github.nalukit.paniolo.LimitSamples.PANIOLO;
import static io.github.nalukit.paniolo.LimitSamples.bytes;
import static io.github.nalukit.paniolo.LimitSamples.inTime;
import static io.github.nalukit.paniolo.LimitSamples.rejectedInTime;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * XML that is passed directly has the same size limit as XML embedded in a PDF.
 */
class XmlSizeLimitsTest {
  private static final String   CII   = LimitSamples.invoice(InvoiceSyntax.CII);
  /**
   * For documents of the maximum size, on a slow computer.
   */
  private static final Duration LARGE = Duration.ofSeconds(10);

  /**
   * Control: the unchanged document is valid. It also compiles the rules before time is measured.
   */
  @BeforeAll
  static void theUnchangedDocumentIsValid() {
    assertTrue(PANIOLO.validate(CII)
                      .isValid());
    PANIOLO.read(CII);
  }

  @AfterEach
  void restoreTheDefault() {
    System.clearProperty(Paniolo.MAX_XML_BYTES);
  }

  /**
   * The document with a comment that brings it to the size in UTF-8.
   */
  private static String ofSize(int size) {
    int    end  = CII.lastIndexOf("</");
    int    fill = size - bytes(CII).length - "<!---->".length();
    return CII.substring(0,
                         end) + "<!--" + "\u00e4".repeat(fill / 2) + "x".repeat(fill % 2) + "-->" + CII.substring(end);
  }

  private static void assertReason(String message,
                                   int limit) {
    assertTrue(message.contains("larger than " + limit + " bytes") && message.contains("paniolo.xml.maxBytes"),
               message);
  }

  private static void assertInvalid(ValidationResult result,
                                    int limit) {
    assertFalse(result.isValid());
    assertReason(result.messages()
                       .get(0)
                       .message(),
                 limit);
  }

  @Test
  void theLimitIsInclusiveForEveryKindOfInput() {
    int limit = 100_000;
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       "" + limit);
    String most = ofSize(limit);
    assertEquals(limit,
                 bytes(most).length);
    assertDoesNotThrow(() -> PANIOLO.read(most));
    assertDoesNotThrow(() -> PANIOLO.read(bytes(most)));
    assertDoesNotThrow(() -> PANIOLO.read(new ByteArrayInputStream(bytes(most))));
    assertTrue(PANIOLO.validate(most)
                      .isValid());
    assertTrue(PANIOLO.validate(new ByteArrayInputStream(bytes(most)))
                      .isValid());

    String more = ofSize(limit + 1);
    assertReason(rejectedInTime(() -> PANIOLO.read(more)).getMessage(),
                 limit);
    assertReason(rejectedInTime(() -> PANIOLO.read(bytes(more))).getMessage(),
                 limit);
    assertReason(rejectedInTime(() -> PANIOLO.read(new ByteArrayInputStream(bytes(more)))).getMessage(),
                 limit);
    assertReason(rejectedInTime(() -> PANIOLO.importInvoice(bytes(more),
                                                            ReadMode.LENIENT)).getMessage(),
                 limit);
    assertInvalid(inTime(() -> PANIOLO.validate(more)),
                  limit);
    assertInvalid(inTime(() -> PANIOLO.validate(bytes(more))),
                  limit);
    assertInvalid(inTime(() -> PANIOLO.validate(new ByteArrayInputStream(bytes(more)))),
                  limit);
  }

  @Test
  void theDefaultIsTheLimitOfEmbeddedXml() {
    assertEquals(20 * 1024 * 1024,
                 Paniolo.maxXmlBytes());
    byte[] more = bytes(ofSize(Paniolo.maxXmlBytes() + 1));
    assertReason(rejectedInTime(LARGE,
                                () -> PANIOLO.read(more)).getMessage(),
                 Paniolo.maxXmlBytes());
    byte[] most = bytes(ofSize(Paniolo.maxXmlBytes()));
    assertDoesNotThrow(() -> PANIOLO.read(most));
  }

  /**
   * A stream without end: a comment that is never closed.
   */
  private static final class Endless
      extends InputStream {
    private final byte[] start = bytes(CII.substring(0,
                                                     CII.lastIndexOf("</")) + "<!--");
    private       long   read;

    @Override
    public int read() {
      return read < start.length ?
             start[(int) read++] & 0xFF :
             next();
    }

    private int next() {
      read++;
      return 'x';
    }
  }

  @Test
  void aStreamWithoutEndIsNotReadBeyondTheLimit() {
    int limit = 100_000;
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       "" + limit);
    var read = new Endless();
    assertReason(rejectedInTime(() -> PANIOLO.read(read)).getMessage(),
                 limit);
    assertEquals(limit + 1,
                 read.read);
    var validated = new Endless();
    assertInvalid(inTime(() -> PANIOLO.validate(validated)),
                  limit);
    assertEquals(limit + 1,
                 validated.read);
  }

  /**
   * An invoice of the smallest elements, up to the size.
   */
  private static String elements(String declaration,
                                 String element,
                                 int size) {
    String root = "<rsm:CrossIndustryInvoice xmlns:rsm=\"urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100\">";
    String end  = "</rsm:CrossIndustryInvoice>";
    return declaration + root + element.repeat((size - declaration.length() - root.length() - end.length()) / element.length()) + end;
  }

  @Test
  void manyElementsAreRefused() {
    for (String element : List.of("<a/>",
                                  "<!---->",
                                  "<?a?>",
                                  "<a b='' c='' d='' e='' f='' g='' h=''/>")) {
      byte[] xml = bytes(elements("",
                                  element,
                                  Paniolo.maxXmlBytes()));
      assertTooManyElements(rejectedInTime(LARGE,
                                           () -> PANIOLO.read(xml)).getMessage(),
                            Paniolo.maxXmlBytes() / 16);
      var result = inTime(LARGE,
                          () -> PANIOLO.validate(xml));
      assertFalse(result.isValid());
      assertTooManyElements(result.messages()
                                  .get(0)
                                  .message(),
                            Paniolo.maxXmlBytes() / 16);
    }
    String text = elements("",
                           "<a/>",
                           Paniolo.maxXmlBytes());
    assertTooManyElements(rejectedInTime(LARGE,
                                         () -> PANIOLO.read(text)).getMessage(),
                          Paniolo.maxXmlBytes() / 16);
  }

  /**
   * The search for BT-24 ends with the limit, too, if the document has none.
   */
  @Test
  void manyElementsAreRefusedForUbl() {
    String root = "<Invoice xmlns=\"urn:oasis:names:specification:ubl:schema:xsd:Invoice-2\">";
    byte[] xml  = bytes(root + "<a/>".repeat((Paniolo.maxXmlBytes() - 100) / 4) + "</Invoice>");
    assertTooManyElements(rejectedInTime(LARGE,
                                         () -> PANIOLO.read(xml)).getMessage(),
                          Paniolo.maxXmlBytes() / 16);
    var result = inTime(LARGE,
                        () -> PANIOLO.validate(xml));
    assertFalse(result.isValid());
    assertTooManyElements(result.messages()
                                .get(0)
                                .message(),
                          Paniolo.maxXmlBytes() / 16);
  }

  /**
   * Counts instead of measuring the time, which depends on the machine.
   */
  @Test
  void aSearchReadsNoFurtherThanTheLimitForElements()
      throws XMLStreamException {
    int limit = 16_000;
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       "" + limit);
    int most = limit / 16;
    for (String element : List.of("<a/>",
                                  "<!---->",
                                  "<?a?>")) {
      assertEquals(most,
                   nodesRead("<a>" + element.repeat(most - 1) + "</a>"));
      assertEquals(most,
                   nodesRead("<a>" + element.repeat(10 * most) + "</a>"));
    }
    // An element with three attributes counts four.
    assertEquals(most / 4,
                 nodesRead("<a>" + "<a b='' c='' d=''/>".repeat(most) + "</a>"));
  }

  /**
   * Number of elements, comments, and processing instructions until the end or the limit.
   */
  private static int nodesRead(String xml)
      throws XMLStreamException {
    var reader = XmlDocuments.searchReader(new StringReader(xml));
    int count  = 0;
    while (reader.hasNext()) {
      int event;
      try {
        event = reader.next();
      } catch (XMLStreamException e) {
        assertTooManyElements(e.getMessage(),
                              XmlDocuments.maxNodes());
        return count;
      }
      if (event == XMLStreamConstants.START_ELEMENT || event == XMLStreamConstants.COMMENT || event == XMLStreamConstants.PROCESSING_INSTRUCTION) {
        count++;
      }
    }
    return count;
  }

  /**
   * The elements count, not the bytes that look like one.
   */
  @Test
  void elementsCountInEveryEncoding() {
    int limit = 160_000;
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       "" + limit);
    for (String encoding : List.of("UTF-8",
                                   "UTF-16",
                                   "UTF-16LE",
                                   "IBM037")) {
      if (!Charset.isSupported(encoding)) {
        continue;
      }
      String declaration = "<?xml version=\"1.0\" encoding=\"" + encoding + "\"?>";
      int    room        = encoding.startsWith("UTF-16") ?
                           limit / 2 - 10 :
                           limit;
      byte[] many        = elements(declaration,
                                    "<a/>",
                                    room).getBytes(Charset.forName(encoding));
      assertTooManyElements(rejectedInTime(() -> PANIOLO.read(many)).getMessage(),
                            limit / 16);
      // The character U+3C3C has two bytes that are "<" in UTF-8.
      byte[] few = elements(declaration,
                            "<a>\u3c3c\u3c3c\u3c3c</a>".repeat(9) + "\u3c3c".repeat(200),
                            limit / 3).getBytes(Charset.forName(encoding));
      assertFalse(rejectedInTime(() -> PANIOLO.read(few)).getMessage()
                                                         .contains("elements and attributes"));
    }
  }

  @Test
  void theLimitForElementsIsInclusiveAndGrowsWithTheSize() {
    for (int limit : List.of(16_000,
                             1_600_000)) {
      System.setProperty(Paniolo.MAX_XML_BYTES,
                         "" + limit);
      assertDoesNotThrow(() -> XmlDocuments.parse(new StringReader("<a>" + "<a/>".repeat(limit / 16 - 1) + "</a>")));
      assertTooManyElements(assertThrows(SAXException.class,
                                         () -> XmlDocuments.parse(new StringReader("<a>" + "<a/>".repeat(limit / 16) + "</a>"))).getMessage(),
                            limit / 16);
    }
  }

  private static void assertTooManyElements(String message,
                                            int limit) {
    assertTrue(message.contains("more than " + limit + " elements") && message.contains("paniolo.xml.maxBytes"),
               message);
  }

  @Test
  void aWrongLimitIsReported() {
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       "20 MB");
    assertTrue(assertThrows(IllegalArgumentException.class,
                            Paniolo::maxXmlBytes).getMessage()
                                                 .contains(Paniolo.MAX_XML_BYTES));
  }
}
