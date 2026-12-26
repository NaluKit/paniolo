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
import javax.xml.stream.util.StreamReaderDelegate;
import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;

/**
 * Namespace-aware parsing of XML documents; a document with a DTD is not accepted.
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
   * Characters of the shortest element, comment, or attribute.
   */
  private static final int    SHORTEST_NODE      = 4;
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
   * Returns the name of the root element without reading the rest of the document. A
   * DTD is not processed; the caller's stream is not closed.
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
   * Creates a namespace-aware StAX reader that does not process a DTD, for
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

  /**
   * Like {@link #streamReader(Reader)}, for a search that reads to the end of a document which does not
   * contain what is searched. The reader refuses more than {@link #maxNodes()} elements and
   * attributes, as {@link #parse(InputStream)} does, so the search takes no longer than the refusal.
   *
   * @param input the XML document
   * @return the reader; {@link XMLStreamReader#next()} throws an {@link XMLStreamException} beyond the
   * limit
   * @throws XMLStreamException if the reader cannot be created
   */
  public static XMLStreamReader searchReader(Reader input)
      throws XMLStreamException {
    int limit = maxNodes();
    return new StreamReaderDelegate(streamReader(input)) {
      private long count;

      @Override
      public int next()
          throws XMLStreamException {
        int event = super.next();
        count += nodes(this,
                       event);
        if (count > limit) {
          throw new XMLStreamException(tooManyNodes(limit));
        }
        return event;
      }
    };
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
   * most {@link #maxBytes()} bytes, {@link #maxNodes()} elements and attributes, and
   * {@value #MAX_DEPTH} levels of elements; nothing is read from the stream beyond the byte that
   * exceeds the limit.
   *
   * @param input the XML document
   * @return the namespace-aware document
   * @throws IOException            if the stream cannot be read
   * @throws LimitExceededException if the XML is larger or nested deeper than allowed
   * @throws SAXException           if the XML is not well-formed or contains a DOCTYPE
   */
  public static Document parse(InputStream input)
      throws IOException, SAXException {
    int    limit   = maxBytes();
    byte[] content = java.util.Objects.requireNonNull(input,
                                                      "input")
                                      .readNBytes((int) Math.min(limit + 1L,
                                                                 Integer.MAX_VALUE));
    if (content.length > limit) {
      throw tooLarge(limit);
    }
    checkNodes(content.length,
               () -> streamReader(new ByteArrayInputStream(content)));
    return parse(new InputSource(new ByteArrayInputStream(content)),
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
    java.util.Objects.requireNonNull(input,
                                     "input");
    int    limit   = maxBytes();
    long   size    = 0;
    var    content = new StringBuilder();
    char[] buffer  = new char[8192];
    for (int count = input.read(buffer); count >= 0; count = input.read(buffer)) {
      for (int i = 0; i < count; i++) {
        size += bytes(buffer[i]);
      }
      if (size > limit) {
        throw tooLarge(limit);
      }
      content.append(buffer,
                     0,
                     count);
    }
    String xml = content.toString();
    checkNodes(xml.length(),
               () -> streamReader(new StringReader(xml)));
    return parse(new InputSource(new StringReader(xml)),
                 MAX_DEPTH);
  }

  /**
   * Length in UTF-8; each half of a surrogate pair counts two of the four bytes.
   */
  private static int bytes(char character) {
    return character < 0x80 ?
           1 :
           character < 0x800 || Character.isSurrogate(character) ?
           2 :
           3;
  }

  private static LimitExceededException tooLarge(int limit) {
    return new LimitExceededException("the XML is larger than " + limit + " bytes (system property " + MAX_BYTES_PROPERTY + ")",
                                      null);
  }

  /**
   * Refuses a document with more than {@link #maxNodes()} elements and attributes before a tree is
   * built, whose size depends on their number more than on the size of the XML. A document that is too
   * small to have so many is not looked at, which is every document of a usual size.
   */
  private static void checkNodes(int length,
                                 ReaderSource source)
      throws LimitExceededException {
    int limit = maxNodes();
    if (length / SHORTEST_NODE <= limit) {
      return;
    }
    long count = 0;
    try {
      var reader = source.open();
      try {
        while (reader.hasNext()) {
          count += nodes(reader,
                         reader.next());
          if (count > limit) {
            throw new LimitExceededException(tooManyNodes(limit),
                                             null);
          }
        }
      } finally {
        reader.close();
      }
    } catch (XMLStreamException e) {
      // The parser reports what is wrong with the document.
    }
  }

  /**
   * The nodes of an event that {@link #maxNodes()} counts. Texts lie between the others and do not count.
   */
  private static int nodes(XMLStreamReader reader,
                           int event) {
    return switch (event) {
      case XMLStreamConstants.START_ELEMENT -> 1 + reader.getAttributeCount() + reader.getNamespaceCount();
      case XMLStreamConstants.COMMENT, XMLStreamConstants.PROCESSING_INSTRUCTION -> 1;
      default -> 0;
    };
  }

  private static String tooManyNodes(int limit) {
    return "the XML has more than " + limit + " elements and attributes, a sixteenth of the bytes allowed (system property " + MAX_BYTES_PROPERTY + ")";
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
    return positiveProperty(MAX_BYTES_PROPERTY,
                            DEFAULT_MAX_BYTES);
  }

  /**
   * Refuses XML that is embedded as it is if it has more than {@link #maxBytes()} bytes.
   *
   * @param xml the XML
   * @throws IllegalArgumentException if it is larger; the message names the limit
   */
  public static void checkSize(byte[] xml) {
    int limit = maxBytes();
    if (xml.length > limit) {
      throw new IllegalArgumentException("The XML is larger than " + limit + " bytes (system property " + MAX_BYTES_PROPERTY + ")");
    }
  }

  /**
   * The most elements and attributes of a received document, comments and processing instructions
   * included: one for each 16 of the bytes allowed, at least 1,000. Invoices have about 25 in 1,024
   * bytes, this allows 64.
   *
   * @return the limit, inclusive
   * @throws IllegalArgumentException if the property for the bytes is not a positive integer
   */
  public static int maxNodes() {
    return Math.max(1_000,
                    maxBytes() / 16);
  }

  /**
   * The value of a system property that is a positive integer.
   *
   * @param name         the name of the property
   * @param defaultValue the value if the property is not set
   * @return the value
   * @throws IllegalArgumentException if the property is set to something else
   */
  public static int positiveProperty(String name,
                                     int defaultValue) {
    String value = System.getProperty(name);
    if (value == null || value.isBlank()) {
      return defaultValue;
    }
    try {
      int parsed = Integer.parseInt(value.trim());
      if (parsed > 0) {
        return parsed;
      }
    } catch (NumberFormatException ignored) {
      // reported below
    }
    throw new IllegalArgumentException("System property " + name + " must be a positive integer: " + value);
  }

  private static Document parse(InputSource input,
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
   * The XML of a received document is larger, has more elements, or is nested deeper than allowed. The
   * message names the limit.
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

  @FunctionalInterface
  private interface ReaderSource {
    XMLStreamReader open()
        throws XMLStreamException;
  }
}
