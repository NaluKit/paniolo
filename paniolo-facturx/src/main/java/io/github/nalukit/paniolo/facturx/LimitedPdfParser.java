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

import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSDocument;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.io.RandomAccessRead;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdfparser.PDFParser;
import org.apache.pdfbox.pdmodel.PDDocument;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Opens a PDF with limits for what its streams expand to. The parser of PDFBox decodes
 * cross-reference streams and object streams completely while it opens a document or resolves an
 * object. It does so through {@link COSStream#createView()} of streams that the document creates,
 * also when it repairs a damaged file, so the limit is set there and holds for every way.
 */
final class LimitedPdfParser
    extends PDFParser {
  /**
   * Most decoded bytes of one cross-reference stream or object stream.
   */
  static final int  MAX_STRUCTURE_STREAM = 16 * 1024 * 1024;
  /**
   * Most decoded bytes of all of them; a stream counts each time it is decoded. The invoices measured
   * for these limits, with up to 80,000 objects, have at most 2 MB in one stream and 9 MB in all.
   */
  static final long MAX_STRUCTURE_TOTAL  = 32L * 1024 * 1024;
  /**
   * Most entries of cross-reference streams, and arrays, dictionaries, strings, names and real
   * numbers of object streams, together. A few bytes of them become an object of up to a hundred bytes, so the
   * size alone does not limit the memory. The measured invoices have at most 770,000.
   */
  static final int  MAX_STRUCTURE_ITEMS  = 3_000_000;
  /**
   * Most decoded bytes of all streams together of a PDF whose PDF/A conformance is checked, images
   * excepted.
   */
  static final long MAX_ALL_STREAMS      = 512L * 1024 * 1024;

  /**
   * PDFBox keeps every name it reads in a static map for the life of the JVM. After this many names
   * of closed documents the map is emptied; names are compared by content, so open documents are not
   * affected.
   */
  private static final int        MAX_KEPT_NAMES = 1_000_000;
  private static final AtomicLong KEPT_NAMES     = new AtomicLong();

  private boolean quiet;

  private LimitedPdfParser(byte[] pdf)
      throws IOException {
    super(new RandomAccessReadBuffer(pdf),
          "",
          null,
          null,
          IOUtils.createMemoryOnlyStreamCache());
    document = new LimitedDocument(this,
                                   count(pdf,
                                         (byte) '/'));
  }

  /**
   * Opens a PDF like {@code Loader.loadPDF}.
   *
   * @throws StreamTooLargeException if the structure of the PDF expands to more than the limits;
   *                                 also thrown later, when an object of the document is resolved
   */
  static PDDocument load(byte[] pdf)
      throws IOException {
    return new LimitedPdfParser(pdf).parse();
  }

  /**
   * While all objects are read, a damaged one counts as missing. PDFBox would log each of them with a
   * stack trace, and a small file can name a million.
   */
  @Override
  public COSBase dereferenceCOSObject(COSObject object)
      throws IOException {
    try {
      return super.dereferenceCOSObject(object);
    } catch (IOException e) {
      if (quiet) {
        return null;
      }
      throw e;
    }
  }

  /**
   * Refuses a document whose streams expand to more than {@link #MAX_ALL_STREAMS} together, because a
   * PDF/A check reads them. Images do not count: scans are large, and the check does not expand them.
   * A stream is an image only if it says so and the document uses it nowhere but as an image; page
   * contents or metadata that say they are an image do count.
   *
   * @throws StreamTooLargeException if the document exceeds the limit
   * @throws IOException             if the document cannot be read
   */
  static void checkAllStreams(byte[] pdf)
      throws IOException {
    var parser = new LimitedPdfParser(pdf);
    try (PDDocument document = parser.parse()) {
      parser.quiet = true;
      checkAllStreams(document);
    }
  }

  private static void checkAllStreams(PDDocument document) {
    var cos     = document.getDocument();
    var objects = new ArrayList<COSBase>();
    for (COSObjectKey key : new ArrayList<>(cos.getXrefTable()
                                               .keySet())) {
      COSBase object = cos.getObjectFromPool(key)
                          .getObject();
      if (object != null) {
        objects.add(object);
      }
    }
    Set<COSBase> images = images(cos,
                                 objects);
    long left = MAX_ALL_STREAMS;
    for (COSBase object : objects) {
      if (object instanceof COSStream stream && !images.contains(stream)) {
        left -= PdfBoxFacturXSupport.expandedSize(stream,
                                                  left,
                                                  "The contents of the PDF expand to more than " + MAX_ALL_STREAMS + " bytes");
      }
    }
  }

  /**
   * The streams that are images and are used as images only: as entry of an {@code XObject} resource
   * dictionary or as mask of an image. A resource dictionary counts only if nothing else refers to
   * it, otherwise a page could be its own resource dictionary and its contents an image.
   */
  private static Set<COSBase> images(COSDocument document,
                                     Iterable<COSBase> objects) {
    Set<COSBase> resources = identitySet();
    Set<COSBase> elsewhere = identitySet();
    Visitor references = (holder, key, value) -> {
      if (value instanceof COSDictionary || value instanceof COSArray) {
        (COSName.XOBJECT.equals(key) && !(value instanceof COSArray) ?
         resources :
         elsewhere).add(value);
      }
    };
    visit(document.getTrailer(),
          references);
    objects.forEach(object -> visit(object,
                                    references));
    resources.removeAll(elsewhere);

    Set<COSBase> images = identitySet();
    Set<COSBase> others = identitySet();
    Visitor streams = (holder, key, value) -> {
      if (value instanceof COSStream stream) {
        boolean image = COSName.IMAGE.equals(stream.getCOSName(COSName.SUBTYPE)) &&
                        (resources.contains(holder) || COSName.SMASK.equals(key) || COSName.MASK.equals(key));
        (image ?
         images :
         others).add(value);
      }
    };
    visit(document.getTrailer(),
          streams);
    objects.forEach(object -> visit(object,
                                    streams));
    images.removeAll(others);
    return images;
  }

  private static long count(byte[] content,
                            byte searched) {
    long count = 0;
    for (byte b : content) {
      if (b == searched) {
        count++;
      }
    }
    return count;
  }

  private static Set<COSBase> identitySet() {
    return Collections.newSetFromMap(new IdentityHashMap<>());
  }

  /**
   * Passes every entry of an object and of the containers written directly in it to the visitor,
   * references resolved; not recursive, because the nesting comes from the document.
   */
  private static void visit(COSBase object,
                            Visitor visitor) {
    if (object == null) {
      return;
    }
    var open = new ArrayDeque<COSBase>();
    open.add(object);
    while (!open.isEmpty()) {
      COSBase holder = open.poll();
      if (holder instanceof COSDictionary dictionary) {
        for (COSName key : dictionary.keySet()) {
          visitor.entry(holder,
                        key,
                        dictionary.getDictionaryObject(key));
          addContainer(open,
                       dictionary.getItem(key));
        }
      } else if (holder instanceof COSArray array) {
        for (int i = 0; i < array.size(); i++) {
          visitor.entry(holder,
                        null,
                        array.getObject(i));
          addContainer(open,
                       array.get(i));
        }
      }
    }
  }

  private static void addContainer(ArrayDeque<COSBase> open,
                                   COSBase value) {
    if (value instanceof COSDictionary || value instanceof COSArray) {
      open.add(value);
    }
  }

  private interface Visitor {
    void entry(COSBase holder,
               COSName key,
               COSBase value);
  }



  /**
   * Creates the streams of the parsed file as {@link LimitedStream}.
   */
  private static final class LimitedDocument
      extends COSDocument {
    private final PDFParser parser;
    private       long      left      = MAX_STRUCTURE_TOTAL;
    private       long      itemsLeft = MAX_STRUCTURE_ITEMS;

    /**
     * The names in the file and its object streams, at most; reset when they are accounted for.
     */
    private       long      names;

    LimitedDocument(PDFParser parser,
                    long names) {
      super(IOUtils.createMemoryOnlyStreamCache(),
            parser);
      this.parser = parser;
      this.names  = names;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void close()
        throws IOException {
      try {
        super.close();
      } finally {
        long kept = KEPT_NAMES.addAndGet(names);
        names = 0;
        if (kept > MAX_KEPT_NAMES) {
          KEPT_NAMES.set(0);
          COSName.clearResources();
        }
      }
    }

    @Override
    public COSStream createCOSStream(COSDictionary dictionary,
                                     long startPosition,
                                     long streamLength)
        throws IOException {
      var stream = new LimitedStream(this,
                                     parser.createRandomAccessReadView(startPosition,
                                                                       streamLength));
      dictionary.forEach(stream::setItem);
      stream.setKey(dictionary.getKey());
      return stream;
    }
  }



  /**
   * A stream whose decoded content the parser gets only within the limits.
   */
  private static final class LimitedStream
      extends COSStream {
    private final LimitedDocument owner;

    LimitedStream(LimitedDocument owner,
                  org.apache.pdfbox.io.RandomAccessReadView content)
        throws IOException {
      super(null,
            content);
      this.owner = owner;
    }

    @Override
    public RandomAccessRead createView()
        throws IOException {
      try {
        byte[] content = PdfBoxFacturXSupport.decode(this,
                                                     (int) Math.min(MAX_STRUCTURE_STREAM,
                                                                    owner.left),
                                                     "The structure of the PDF expands to more than the allowed size");
        owner.left -= content.length;
        owner.names += count(content,
                             (byte) '/');
        owner.itemsLeft -= items(content);
        if (owner.itemsLeft < 0) {
          throw new StreamTooLargeException("The structure of the PDF has more than " + MAX_STRUCTURE_ITEMS + " elements");
        }
        return new RandomAccessReadBuffer(content);
      } catch (StreamTooLargeException e) {
        throw e;
      } catch (IllegalArgumentException e) {
        // A filter or predictor that cannot be decoded: PDFBox handles the stream as damaged.
        throw new IOException(e.getMessage(),
                              e);
      }
    }

    private long items(byte[] content) {
      COSArray widths = getCOSArray(COSName.W);
      if (widths != null) {
        // A cross-reference stream: entries of a fixed width.
        long width = 0;
        for (int i = 0; i < widths.size(); i++) {
          width += Math.max(0,
                            widths.getInt(i,
                                          0));
        }
        return content.length / Math.max(1,
                                         width);
      }
      long items = 0;
      for (byte b : content) {
        if (b == '[' || b == '<' || b == '(' || b == '/' || b == '.') {
          items++;
        }
      }
      return items;
    }
  }
}
