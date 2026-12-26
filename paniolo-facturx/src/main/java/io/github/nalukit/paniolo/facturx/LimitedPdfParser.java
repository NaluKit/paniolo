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

import io.github.nalukit.paniolo.spi.FacturXSupport;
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
import java.io.OutputStream;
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
   * numbers of object streams, together. The measured invoices have at most 770,000.
   */
  static final int  MAX_STRUCTURE_ITEMS  = 3_000_000;
  /**
   * Most decoded bytes of all streams together of a PDF whose PDF/A conformance is checked, images
   * excepted.
   */
  static final long MAX_ALL_STREAMS      = FacturXSupport.MAX_PDFA_CONTENTS;
  /**
   * Most decoded bytes of streams that are used again, such as a font program of several fonts; the
   * first use of a stream does not count. Contents of pages have limits of their own, see
   * {@link PageContents}. All file specifications of an embedded file are one use: the check
   * does not read the file again for each of them, and for PDF/A-3 not at all.
   */
  static final long MAX_SHARED_STREAMS   = 128L * 1024 * 1024;
  /**
   * Most decoded bytes of all metadata streams together; a stream counts for each reference to it.
   */
  static final long MAX_METADATA         = 64L * 1024 * 1024;
  /**
   * Most elements and attributes of one metadata stream. The PDF/A check compares them with each
   * other. The measured invoices have at most 150 elements.
   */
  static final int  MAX_METADATA_ITEMS   = 20_000;
  /**
   * Most elements and attributes of all metadata streams together.
   */
  static final int  MAX_ALL_METADATA     = 100_000;
  /**
   * Bytes of the file that may be read while the streams are located, in addition to
   * {@link #MAX_READ_FACTOR} times its size.
   */
  static final long MAX_READ             = 64L * 1024 * 1024;
  /**
   * How often the file may be read while the streams are located. A stream is passed over once for
   * each time its object is parsed, usually once or twice.
   */
  static final int  MAX_READ_FACTOR      = 8;

  /**
   * PDFBox keeps every name it reads in a static map for the life of the JVM. After this many names
   * of closed documents the map is emptied; names are compared by content, so open documents are not
   * affected.
   */
  private static final int        MAX_KEPT_NAMES = 1_000_000;
  private static final AtomicLong KEPT_NAMES     = new AtomicLong();

  private static final COSName      EXTENDS = COSName.getPDFName("Extends");
  /**
   * Entries of the dictionary {@code EF} of a file specification.
   */
  private static final Set<COSName> FILES   = Set.of(COSName.F,
                                                     COSName.UF,
                                                     COSName.DOS,
                                                     COSName.MAC,
                                                     COSName.UNIX);
  /**
   * Entries whose stream is read as what the entry says, whatever the stream says about itself.
   */
  private static final Set<COSName> READ    = Set.of(COSName.METADATA,
                                                     COSName.FONT_FILE,
                                                     COSName.FONT_FILE2,
                                                     COSName.FONT_FILE3,
                                                     COSName.TO_UNICODE,
                                                     COSName.CID_TO_GID_MAP,
                                                     COSName.DEST_OUTPUT_PROFILE);

  private final long    readLimit;
  private       long    readLeft;
  private       boolean quiet;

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
    readLimit = MAX_READ + (long) MAX_READ_FACTOR * pdf.length;
    readLeft = readLimit;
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
   * Reads a stream within the limit for all of them. The end of a stream without a valid length is
   * searched for, up to the end of the file.
   */
  @Override
  protected COSStream parseCOSStream(COSDictionary dictionary)
      throws IOException {
    long start = source.getPosition();
    try {
      return super.parseCOSStream(dictionary);
    } finally {
      readLeft -= Math.max(0,
                           source.getPosition() - start);
      if (readLeft < 0) {
        throw new StreamTooLargeException("The streams of the PDF cannot be located within " + readLimit + " bytes read");
      }
    }
  }

  /**
   * While all objects are read, a damaged one counts as missing and is not logged.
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
   * A stream is an image only if it says so and the document uses it nowhere but as an image.
   *
   * @param left the bytes the document may expand to, at most {@link #MAX_ALL_STREAMS}. Its contents, its
   *             structure, and the bytes read to locate its streams are subtracted, so that many small
   *             documents that are checked together cannot use the limits of a single one each
   * @throws StreamTooLargeException if the document exceeds the limit
   * @throws IOException             if the document cannot be read
   */
  static void checkAllStreams(byte[] pdf,
                              AtomicLong left)
      throws IOException {
    var parser = new LimitedPdfParser(pdf);
    try (PDDocument document = parser.parse()) {
      parser.quiet = true;
      long contents  = checkAllStreams(document,
                                       Math.min(MAX_ALL_STREAMS,
                                                left.get()));
      long structure = MAX_STRUCTURE_TOTAL - ((LimitedDocument) document.getDocument()).left;
      left.addAndGet(-(contents + structure + parser.readLimit - parser.readLeft));
    }
  }

  /**
   * The bytes the streams expand to.
   */
  private static long checkAllStreams(PDDocument document,
                                      long limit) {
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
    checkMetadata(cos,
                  objects);
    Set<COSBase> images = images(cos,
                                 objects);
    String tooLarge = "The contents of the PDF expand to more than " + MAX_ALL_STREAMS + " bytes" + (limit < MAX_ALL_STREAMS ?
                                                                                                   ", together with other documents" :
                                                                                                   "");
    if (limit <= 0) {
      throw new StreamTooLargeException(tooLarge);
    }
    var pages    = new PageContents(limit,
                                    tooLarge);
    var contents = pages.check(cos.getTrailer());
    var uses     = new IdentityHashMap<COSBase, Integer>();
    var files    = files(cos,
                         objects);
    var embedded = identitySet();
    Visitor counter = (holder, key, value) -> {
      if (value instanceof COSStream stream && isRead(stream,
                                                      key) && !EXTENDS.equals(key) && !pages.refers(holder,
                                                                                                    key)) {
        // However many file specifications an embedded file has, they are one use.
        if (files.contains(holder) && FILES.contains(key) && !embedded.add(value)) {
          return;
        }
        uses.merge(value,
                   1,
                   Integer::sum);
      }
    };
    visit(cos.getTrailer(),
          counter);
    objects.forEach(object -> visit(object,
                                    counter));
    long left   = limit;
    long shared = MAX_SHARED_STREAMS;
    for (COSBase object : objects) {
      if (object instanceof COSStream stream && !images.contains(stream)) {
        Long counted = contents.get(stream);
        long size    = counted != null ?
                       counted :
                       PdfBoxFacturXSupport.expandedSize(stream,
                                                         left,
                                                         tooLarge,
                                                         null);
        left -= size;
        if (left < 0) {
          throw new StreamTooLargeException(tooLarge);
        }
        shared -= size * Math.max(0,
                                  uses.getOrDefault(stream,
                                                    0) - 1);
        if (shared < 0) {
          throw new StreamTooLargeException("The streams that the PDF uses repeatedly expand to more than " + MAX_SHARED_STREAMS + " bytes");
        }
      }
    }
    return limit - left;
  }

  private static void checkMetadata(COSDocument document,
                                    Iterable<COSBase> objects) {
    var uses = new IdentityHashMap<COSStream, Integer>();
    Visitor counter = (holder, key, value) -> {
      if (COSName.METADATA.equals(key) && value instanceof COSStream stream) {
        uses.merge(stream,
                   1,
                   Integer::sum);
      }
    };
    visit(document.getTrailer(),
          counter);
    objects.forEach(object -> visit(object,
                                    counter));
    String tooLarge = "The metadata of the PDF expand to more than " + MAX_METADATA + " bytes";
    long   left     = MAX_METADATA;
    long   items    = 0;
    for (var use : uses.entrySet()) {
      var  content = new MetadataItems();
      long size    = PdfBoxFacturXSupport.expandedSize(use.getKey(),
                                                       left,
                                                       tooLarge,
                                                       content);
      left -= size * use.getValue();
      if (left < 0) {
        throw new StreamTooLargeException(tooLarge);
      }
      items += content.count() * use.getValue();
      if (content.count() > MAX_METADATA_ITEMS || items > MAX_ALL_METADATA) {
        throw new StreamTooLargeException("The metadata of the PDF have more than " + (content.count() > MAX_METADATA_ITEMS ?
                                                                                       MAX_METADATA_ITEMS :
                                                                                       MAX_ALL_METADATA) + " elements and attributes");
      }
    }
  }

  /**
   * False for an image, which the check does not expand.
   */
  private static boolean isRead(COSStream stream,
                                COSName key) {
    return key == null || READ.contains(key) || !COSName.IMAGE.equals(stream.getCOSName(COSName.SUBTYPE));
  }

  /**
   * The streams that are images and are used as images only: as entry of an {@code XObject} resource
   * dictionary or as mask of an image. A resource dictionary counts only if nothing else refers to
   * it.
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

  /**
   * The dictionaries {@code EF} of file specifications, except those that are used as something else as well.
   */
  private static Set<COSBase> files(COSDocument document,
                                    Iterable<COSBase> objects) {
    Set<COSBase> files     = identitySet();
    Set<COSBase> elsewhere = identitySet();
    Visitor references = (holder, key, value) -> {
      if (value instanceof COSDictionary || value instanceof COSArray) {
        (COSName.EF.equals(key) && !(value instanceof COSStream) ?
         files :
         elsewhere).add(value);
      }
    };
    visit(document.getTrailer(),
          references);
    objects.forEach(object -> visit(object,
                                    references));
    files.removeAll(elsewhere);
    return files;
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

  /**
   * Counts the characters that begin a tag or the value of an attribute, in the encodings that XMP
   * may have and in EBCDIC.
   */
  private static final class MetadataItems
      extends OutputStream {
    private long    count;
    private long    ebcdic;
    private boolean started;
    private boolean isEbcdic;

    @Override
    public void write(int value) {
      int c = value & 0xFF;
      if (!started) {
        started  = true;
        isEbcdic = c == 0x4C;
      }
      if (c == '<' || c == '=') {
        count++;
      } else if (c == 0x4C || c == 0x7E) {
        ebcdic++;
      }
    }

    @Override
    public void write(byte[] content,
                      int offset,
                      int length) {
      for (int i = offset; i < offset + length; i++) {
        write(content[i]);
      }
    }

    long count() {
      return isEbcdic ?
             ebcdic :
             count;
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
