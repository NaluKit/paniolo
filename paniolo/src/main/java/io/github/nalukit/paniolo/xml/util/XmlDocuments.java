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
package io.github.nalukit.paniolo.xml.util;

import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.FilterInputStream;
import java.io.FilterReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;

/**
 * Namespace-aware XML parsing without DTDs, external entities or XInclude.
 */
public final class XmlDocuments {
  /**
   * System property with the largest XML of a received document in bytes.
   */
  public static final  String MAX_BYTES_PROPERTY = "paniolo.xml.maxBytes";
  /**
   * Default of {@link #MAX_BYTES_PROPERTY}: 20 MiB.
   */
  public static final  int    DEFAULT_MAX_BYTES  = 20 * 1024 * 1024;
  /**
   * Most levels of elements of a received document. Invoices have fewer than 10, each level of sub
   * lines adds one.
   */
  public static final  int    MAX_DEPTH          = 256;
  /**
   * The limit of the JDK parsers, 0 for none, and the code of their message when it is exceeded; the
   * text of the message depends on the language.
   */
  private static final String DEPTH_LIMIT        = "jdk.xml.maxElementDepth";
  private static final String DEPTH_EXCEEDED     = "JAXP00010006";

  private XmlDocuments() {
  }

  private static DocumentBuilderFactory factory()
      throws ParserConfigurationException {
    var factory = DocumentBuilderFactory.newDefaultInstance();
    factory.setNamespaceAware(true);
    factory.setXIncludeAware(false);
    factory.setExpandEntityReferences(false);
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,
                       true);
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",
                       true);
    factory.setFeature("http://xml.org/sax/features/external-general-entities",
                       false);
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities",
                       false);
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,
                         "");
    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,
                         "");
    return factory;
  }

  /**
   * Returns the name of the root element without reading the rest of the document. DTDs and
   * external entities are not processed; the caller's stream is not closed.
   *
   * @param input the XML document
   * @return the qualified name of the root element, or {@code null} if the XML is malformed before
   * the root element or has none
   */
  public static QName rootName(InputStream input) {
    try {
      var reader = streamReader(input);
      try {
        while (reader.hasNext()) {
          if (reader.next() == XMLStreamConstants.START_ELEMENT) {
            return reader.getName();
          }
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException e) {
      return null;
    }
    return null;
  }

  /**
   * Creates a namespace-aware StAX reader that processes neither DTDs nor external entities, for
   * reading only the start of a document. It refuses more than {@value #MAX_DEPTH} levels of elements.
   * Closing the reader does not close the caller's stream.
   *
   * @param input the XML document
   * @return the reader
   * @throws XMLStreamException if the reader cannot be created
   */
  public static XMLStreamReader streamReader(InputStream input)
      throws XMLStreamException {
    return streamFactory().createXMLStreamReader(java.util.Objects.requireNonNull(input,
                                                                                  "input"));
  }

  /**
   * Like {@link #streamReader(InputStream)}, for characters.
   *
   * @param input the XML document
   * @return the reader
   * @throws XMLStreamException if the reader cannot be created
   */
  public static XMLStreamReader streamReader(Reader input)
      throws XMLStreamException {
    return streamFactory().createXMLStreamReader(java.util.Objects.requireNonNull(input,
                                                                                  "input"));
  }

  private static XMLInputFactory streamFactory() {
    var factory = XMLInputFactory.newDefaultFactory();
    factory.setProperty(XMLInputFactory.SUPPORT_DTD,
                        false);
    factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,
                        false);
    factory.setProperty(DEPTH_LIMIT,
                        Integer.toString(MAX_DEPTH));
    return factory;
  }

  /**
   * Creates an empty namespace-aware document.
   *
   * @return the document
   */
  public static Document create() {
    try {
      return factory().newDocumentBuilder()
                      .newDocument();
    } catch (ParserConfigurationException e) {
      throw new IllegalStateException("Cannot configure secure XML parser",
                                      e);
    }
  }

  /**
   * Parses the XML of a received document without closing the caller's stream. The XML may have at
   * most {@link #maxBytes()} bytes and {@value #MAX_DEPTH} levels of elements; nothing is read from
   * the stream beyond the byte that exceeds the limit.
   *
   * @param input the XML document
   * @return the namespace-aware document
   * @throws IOException            if the stream cannot be read
   * @throws LimitExceededException if the XML is larger or nested deeper than allowed
   * @throws SAXException           if the XML is not well-formed or contains a DOCTYPE
   */
  public static Document parse(InputStream input)
      throws IOException, SAXException {
    var budget = new Budget(maxBytes());
    return parse(new InputSource(new BoundedInputStream(java.util.Objects.requireNonNull(input,
                                                                                         "input"),
                                                        budget)),
                 budget,
                 MAX_DEPTH);
  }

  /**
   * Parses the characters of a received document independently of the encoding named in the XML
   * declaration, without closing the caller's reader. The limits are those of
   * {@link #parse(InputStream)}; the characters count with their length in UTF-8.
   *
   * @param input the XML document
   * @return the namespace-aware document
   * @throws IOException            if the reader cannot be read
   * @throws LimitExceededException if the XML is larger or nested deeper than allowed
   * @throws SAXException           if the XML is not well-formed or contains a DOCTYPE
   */
  public static Document parse(Reader input)
      throws IOException, SAXException {
    var budget = new Budget(maxBytes());
    return parse(new InputSource(new BoundedReader(java.util.Objects.requireNonNull(input,
                                                                                    "input"),
                                                   budget)),
                 budget,
                 MAX_DEPTH);
  }

  /**
   * Parses XML that is no received document, e.g. a stylesheet of the configured rules, without the
   * limits of {@link #parse(InputStream)} and without closing the caller's stream.
   *
   * @param input the XML document
   * @return the namespace-aware document
   * @throws IOException  if the stream cannot be read
   * @throws SAXException if the XML is not well-formed or contains a DOCTYPE
   */
  public static Document parseTrusted(InputStream input)
      throws IOException, SAXException {
    return parse(new InputSource(new FilterInputStream(java.util.Objects.requireNonNull(input,
                                                                                        "input")) {
                   @Override
                   public void close() {
                   }
                 }),
                 null,
                 0);
  }

  /**
   * Parses XML text that Paniolo wrote itself, without the limits of {@link #parse(Reader)}.
   *
   * @param xml the XML document
   * @return the namespace-aware document
   * @throws IOException  if the text cannot be read
   * @throws SAXException if the XML is not well-formed or contains a DOCTYPE
   */
  public static Document parseTrusted(String xml)
      throws IOException, SAXException {
    return parse(new InputSource(new StringReader(xml)),
                 null,
                 0);
  }

  /**
   * The exception for a document that cannot be parsed. It names an exceeded limit; everything else
   * is reported as not well-formed.
   *
   * @param document the kind of document, e.g. {@code Invoice XML}
   * @param e        the exception of the parser
   * @return the exception to throw
   */
  public static IllegalArgumentException rejected(String document,
                                                  SAXException e) {
    return new IllegalArgumentException(e instanceof LimitExceededException ?
                                        document + " is not read: " + e.getMessage() :
                                        document + " is not well-formed",
                                        e);
  }

  /**
   * The largest XML of a received document in bytes: the system property
   * {@value #MAX_BYTES_PROPERTY}, by default {@value #DEFAULT_MAX_BYTES}.
   *
   * @return the limit in bytes, inclusive
   * @throws IllegalArgumentException if the property is not a positive integer
   */
  public static int maxBytes() {
    String value = System.getProperty(MAX_BYTES_PROPERTY);
    if (value == null || value.isBlank()) {
      return DEFAULT_MAX_BYTES;
    }
    try {
      int parsed = Integer.parseInt(value.trim());
      if (parsed > 0) {
        return parsed;
      }
    } catch (NumberFormatException ignored) {
      // reported below
    }
    throw new IllegalArgumentException("System property " + MAX_BYTES_PROPERTY + " must be a positive integer: " + value);
  }

  private static Document parse(InputSource input,
                                Budget budget,
                                int maxDepth)
      throws IOException, SAXException {
    try {
      var factory = factory();
      if (maxDepth > 0) {
        factory.setAttribute(DEPTH_LIMIT,
                             Integer.toString(maxDepth));
      }
      var builder = factory.newDocumentBuilder();
      builder.setErrorHandler(new DefaultHandler() {
        @Override
        public void error(SAXParseException e)
            throws SAXException {
          throw e;
        }

        @Override
        public void fatalError(SAXParseException e)
            throws SAXException {
          throw e;
        }
      });
      return builder.parse(input);
    } catch (IOException | SAXException e) {
      if (budget != null && budget.exceeded) {
        throw new LimitExceededException("the XML is larger than " + budget.limit + " bytes (system property " + MAX_BYTES_PROPERTY + ")",
                                         null);
      }
      if (e instanceof SAXParseException p && p.getMessage() != null && p.getMessage()
                                                                         .contains(DEPTH_EXCEEDED)) {
        throw new LimitExceededException("the nesting depth of the XML exceeds " + maxDepth + " levels",
                                         p);
      }
      throw e;
    } catch (ParserConfigurationException e) {
      throw new IllegalStateException("Cannot configure secure XML parser",
                                      e);
    }
  }

  /**
   * The XML of a received document is larger or nested deeper than allowed. The message names the
   * limit.
   */
  public static final class LimitExceededException
      extends SAXParseException {
    private static final long serialVersionUID = 1L;

    private LimitExceededException(String message,
                                   SAXParseException at) {
      super(message,
            null,
            null,
            at == null ?
            -1 :
            at.getLineNumber(),
            at == null ?
            -1 :
            at.getColumnNumber());
    }
  }

  /**
   * What may still be read of a document. The parser may wrap the exception of the input, so the
   * budget remembers that it was exceeded.
   */
  private static final class Budget {
    private final int limit;
    private       int left;
    private boolean   exceeded;

    private Budget(int limit) {
      this.limit = limit;
      this.left  = limit;
    }

    private void take(int count)
        throws IOException {
      if (count > left) {
        exceeded = true;
        throw new IOException("The XML is larger than " + limit + " bytes");
      }
      left -= count;
    }

    /**
     * Most units to request: one more than allowed, to tell the end of the input from more content.
     */
    private int request(int length) {
      return left < length ?
             left + 1 :
             length;
    }
  }

  private static final class BoundedInputStream
      extends FilterInputStream {
    private final Budget budget;

    private BoundedInputStream(InputStream input,
                               Budget budget) {
      super(input);
      this.budget = budget;
    }

    @Override
    public int read()
        throws IOException {
      int value = in.read();
      if (value >= 0) {
        budget.take(1);
      }
      return value;
    }

    @Override
    public int read(byte[] buffer,
                    int offset,
                    int length)
        throws IOException {
      int count = in.read(buffer,
                          offset,
                          budget.request(length));
      if (count > 0) {
        budget.take(count);
      }
      return count;
    }

    @Override
    public long skip(long count)
        throws IOException {
      return count > 0 && read() >= 0 ?
             1 :
             0;
    }

    @Override
    public boolean markSupported() {
      return false;
    }

    @Override
    public void close() {
      // The caller owns the stream.
    }
  }

  private static final class BoundedReader
      extends FilterReader {
    private final Budget budget;

    private BoundedReader(Reader input,
                          Budget budget) {
      super(input);
      this.budget = budget;
    }

    /**
     * Length in UTF-8; each half of a surrogate pair counts two of the four bytes.
     */
    private static int bytes(int character) {
      return character < 0x80 ?
             1 :
             character < 0x800 || Character.isSurrogate((char) character) ?
             2 :
             3;
    }

    @Override
    public int read()
        throws IOException {
      int value = in.read();
      if (value >= 0) {
        budget.take(bytes(value));
      }
      return value;
    }

    @Override
    public int read(char[] buffer,
                    int offset,
                    int length)
        throws IOException {
      int count = in.read(buffer,
                          offset,
                          budget.request(length));
      for (int i = 0; i < count; i++) {
        budget.take(bytes(buffer[offset + i]));
      }
      return count;
    }

    @Override
    public long skip(long count)
        throws IOException {
      return count > 0 && read() >= 0 ?
             1 :
             0;
    }

    @Override
    public boolean markSupported() {
      return false;
    }

    @Override
    public void close() {
      // The caller owns the reader.
    }
  }
}
