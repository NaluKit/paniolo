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
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.font.encoding.DictionaryEncoding;
import org.apache.pdfbox.pdmodel.font.encoding.Encoding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Counts the items of the contents of all pages, see {@link ContentItems}. A PDF/A check evaluates the
 * contents again wherever they are used, so contents that several pages share and forms inside of
 * forms count each time.
 */
final class PageContents {
  /**
   * Most items of the contents of one page. The measured invoices have at most 860,000.
   */
  static final         long    MAX_PAGE_ITEMS = 2_000_000;
  /**
   * Most items of the contents of all pages. The measured invoices have at most 5.4 million.
   */
  static final         long    MAX_ALL_ITEMS  = 50_000_000;
  /**
   * Most levels of forms, patterns and glyphs inside of each other, and of nodes of the page tree.
   */
  private static final int     MAX_LEVELS     = 100;
  /**
   * Most different resources and characters of streams that are inside of each other.
   */
  private static final long    MAX_OPEN_NAMES = 500_000;
  /**
   * Bytes that count for every use of a stream besides its contents.
   */
  private static final int     STREAM_BYTES   = 256;
  private static final String  PAGE_TOO_LARGE = "The contents of a page of the PDF have more than " + MAX_PAGE_ITEMS + " elements";
  private static final COSName CHAR_PROCS     = COSName.getPDFName("CharProcs");
  private static final COSName PATTERN        = COSName.getPDFName("Pattern");
  private static final COSName GROUP          = COSName.getPDFName("G");

  /**
   * An object with the resources that apply to it; both by identity.
   */
  private record Key(COSBase object, COSBase resources) {
    @Override
    public boolean equals(Object other) {
      return other instanceof Key key && key.object == object && key.resources == resources;
    }

    @Override
    public int hashCode() {
      return 31 * System.identityHashCode(object) + System.identityHashCode(resources);
    }
  }



  /**
   * The items of streams that are read as one, without those of what they use.
   */
  private record Contents(ContentItems items, long bytes) {
    int names() {
      return items.uses()
                  .size() + items.shown()
                                 .size();
    }
  }



  private final Map<COSStream, Long>           sizes     = new IdentityHashMap<>();
  private final Map<List<COSStream>, Contents> contents  = new HashMap<>();
  private final Map<Key, Long>                 counted   = new HashMap<>();
  private final Map<COSBase, Encoding>         encodings = new IdentityHashMap<>();
  private final Set<COSBase>                   holders   = Collections.newSetFromMap(new IdentityHashMap<>());
  private final long                           maxBytes;
  private final String                         tooLarge;
  private       long                           bytes;
  private       long                           openNames;
  private       long                           keptNames;

  /**
   * @param maxBytes the most bytes of all contents; a stream counts for each set of resources it is
   *                 used with
   * @param tooLarge the message if there are more
   */
  PageContents(long maxBytes,
               String tooLarge) {
    this.maxBytes = maxBytes;
    this.tooLarge = tooLarge;
  }

  /**
   * Counts the contents of all pages.
   *
   * @return the decoded sizes of all streams that are contents
   * @throws StreamTooLargeException if the contents exceed a limit
   */
  Map<COSStream, Long> check(COSDictionary trailer) {
    if (trailer != null && trailer.getDictionaryObject(COSName.ROOT) instanceof COSDictionary catalog && catalog.getDictionaryObject(COSName.PAGES) instanceof COSDictionary pages && pages(pages,
                                                                                                                                                                                          null,
                                                                                                                                                                                          0) > MAX_ALL_ITEMS) {
      throw new StreamTooLargeException("The contents of the pages of the PDF have more than " + MAX_ALL_ITEMS + " elements");
    }
    return sizes;
  }

  /**
   * Whether an entry refers to contents that {@link #check} has counted for this reference, so that
   * it is no further use of the stream.
   */
  boolean refers(COSBase holder,
                 COSName key) {
    return COSName.CONTENTS.equals(key) || holders.contains(holder);
  }

  /**
   * The items of all pages below a node of the page tree.
   */
  private long pages(COSDictionary node,
                     COSDictionary inherited,
                     int level) {
    COSDictionary resources = resources(node,
                                        inherited);
    var  key   = new Key(node,
                         resources);
    Long known = counted.putIfAbsent(key,
                                     0L);
    if (known != null) {
      return known;
    }
    checkLevel(level);
    long items = 0;
    if (node.getDictionaryObject(COSName.KIDS) instanceof COSArray kids) {
      for (int i = 0; i < kids.size(); i++) {
        if (kids.getObject(i) instanceof COSDictionary kid) {
          items = sum(items,
                      pages(kid,
                            resources,
                            level + 1));
        }
      }
    } else {
      items = page(node,
                   resources);
      if (items > MAX_PAGE_ITEMS) {
        throw new StreamTooLargeException(PAGE_TOO_LARGE);
      }
    }
    counted.put(key,
                items);
    return items;
  }

  private long page(COSDictionary page,
                    COSDictionary resources) {
    long items = 0;
    if (page.getDictionaryObject(COSName.CONTENTS) instanceof COSArray array) {
      // The streams of an array are one content; a token may begin in one and end in another.
      holders.add(array);
      Long known = counted.get(new Key(array,
                                       resources));
      if (known != null) {
        items = known;
      } else {
        var streams = new ArrayList<COSStream>();
        for (int i = 0; i < array.size(); i++) {
          if (array.getObject(i) instanceof COSStream stream) {
            streams.add(stream);
          }
        }
        items = streams(array,
                        streams,
                        resources,
                        0);
      }
    } else if (page.getDictionaryObject(COSName.CONTENTS) instanceof COSStream stream) {
      items = stream(stream,
                     resources,
                     0);
    }
    if (page.getDictionaryObject(COSName.ANNOTS) instanceof COSArray annotations) {
      for (int i = 0; i < annotations.size(); i++) {
        if (annotations.getObject(i) instanceof COSDictionary annotation && annotation.getDictionaryObject(COSName.AP) instanceof COSDictionary appearances) {
          holders.add(appearances);
          for (COSName state : appearances.keySet()) {
            items = sum(items,
                        all(appearances.getDictionaryObject(state),
                            resources,
                            0));
          }
        }
      }
    }
    return items;
  }

  /**
   * The items of a stream, or of all streams of a dictionary.
   */
  private long all(COSBase value,
                   COSDictionary resources,
                   int level) {
    long items = 0;
    if (value instanceof COSStream stream) {
      items = stream(stream,
                     resources,
                     level);
    } else if (value instanceof COSDictionary dictionary) {
      holders.add(dictionary);
      for (COSName name : dictionary.keySet()) {
        if (dictionary.getDictionaryObject(name) instanceof COSStream stream) {
          items = sum(items,
                      stream(stream,
                             resources,
                             level));
        }
      }
    }
    return items;
  }

  /**
   * The items of a stream with those of everything it uses. A stream that uses itself counts once.
   */
  private long stream(COSStream stream,
                      COSDictionary inherited,
                      int level) {
    return streams(stream,
                   List.of(stream),
                   resources(stream,
                             inherited),
                   level);
  }

  private long streams(COSBase holder,
                       List<COSStream> streams,
                       COSDictionary resources,
                       int level) {
    var  key   = new Key(holder,
                         resources);
    Long known = counted.putIfAbsent(key,
                                     1L);
    if (known != null) {
      return known;
    }
    checkLevel(level);
    var  read  = read(streams);
    var  own   = read.items();
    long items = own.items() + 1;
    openNames += read.names();
    if (openNames > MAX_OPEN_NAMES) {
      throw new StreamTooLargeException("The nested contents of the PDF use more than " + MAX_OPEN_NAMES + " different resources and characters");
    }
    for (var use : own.uses()
                      .entrySet()) {
      items = sum(items,
                  times(use.getValue(),
                        used(use.getKey(),
                             resources,
                             level + 1)));
    }
    if (hasGlyphs(resources)) {
      for (var shown : own.shown()
                          .entrySet()) {
        items = sum(items,
                    times(shown.getValue(),
                          glyph(shown.getKey(),
                                resources,
                                level + 1)));
      }
    }
    openNames -= read.names();
    counted.put(key,
                items);
    return items;
  }

  /**
   * Reads streams as one. They are decoded once, but their size counts for every use, which limits the
   * time for looking up what they use.
   */
  private Contents read(List<COSStream> streams) {
    use((long) STREAM_BYTES * streams.size());
    var known = contents.get(streams);
    if (known != null) {
      use(known.bytes());
      return known;
    }
    var     items = new ContentItems(MAX_PAGE_ITEMS,
                                     PAGE_TOO_LARGE);
    long    all   = 0;
    boolean first = true;
    for (COSStream stream : streams) {
      if (!first) {
        items.write('\r');
      }
      first = false;
      long size = PdfBoxFacturXSupport.expandedSize(stream,
                                                    maxBytes - bytes,
                                                    tooLarge,
                                                    items);
      use(size);
      all += size;
      sizes.put(stream,
                size);
    }
    items.close();
    var read = new Contents(items,
                            all);
    if (keptNames + read.names() <= MAX_OPEN_NAMES) {
      keptNames += read.names();
      contents.put(streams,
                   read);
    }
    return read;
  }

  private void use(long size) {
    bytes += size;
    if (bytes > maxBytes) {
      throw new StreamTooLargeException(tooLarge);
    }
  }

  /**
   * Whether a font of the resources draws its characters with content streams.
   */
  private static boolean hasGlyphs(COSDictionary resources) {
    if (resources == null || !(resources.getDictionaryObject(COSName.FONT) instanceof COSDictionary fonts)) {
      return false;
    }
    for (COSName name : fonts.keySet()) {
      if (fonts.getDictionaryObject(name) instanceof COSDictionary font && font.getDictionaryObject(CHAR_PROCS) != null) {
        return true;
      }
    }
    return false;
  }

  /**
   * The items of the contents that draw a character. Without a font of the stream itself, the
   * character counts with the font of the resources that needs most.
   */
  private long glyph(ContentItems.Shown shown,
                     COSDictionary resources,
                     int level) {
    if (!(resources.getDictionaryObject(COSName.FONT) instanceof COSDictionary fonts)) {
      return 0;
    }
    if (!shown.font()
              .isEmpty()) {
      return glyph(fonts.getDictionaryObject(shown.font()),
                   shown.code(),
                   resources,
                   level);
    }
    long most = 0;
    for (COSName name : fonts.keySet()) {
      most = Math.max(most,
                      glyph(fonts.getDictionaryObject(name),
                            shown.code(),
                            resources,
                            level));
    }
    return most;
  }

  private long glyph(COSBase object,
                     int code,
                     COSDictionary resources,
                     int level) {
    if (!(object instanceof COSDictionary font) || !(font.getDictionaryObject(CHAR_PROCS) instanceof COSDictionary glyphs)) {
      return 0;
    }
    COSBase encoding = font.getDictionaryObject(COSName.ENCODING);
    if (encoding == null) {
      return 0;
    }
    if (!encodings.containsKey(encoding)) {
      encodings.put(encoding,
                    encoding instanceof COSName name ?
                    Encoding.getInstance(name) :
                    encoding instanceof COSDictionary dictionary ?
                    new DictionaryEncoding(dictionary) :
                    null);
    }
    Encoding glyphNames = encodings.get(encoding);
    holders.add(glyphs);
    if (code == ContentItems.ANY_CODE) {
      long most = 0;
      for (int each = 0; each < 256; each++) {
        most = Math.max(most,
                        glyph(font,
                              each,
                              resources,
                              level));
      }
      return most;
    }
    return glyphNames != null && glyphs.getDictionaryObject(glyphNames.getName(code)) instanceof COSStream glyph ?
           stream(glyph,
                  resources(font,
                            resources),
                  level) :
           0;
  }

  private long used(ContentItems.Use use,
                    COSDictionary resources,
                    int level) {
    COSBase resource = resource(resources,
                                use);
    return switch (use.kind()) {
      case X_OBJECT -> resource instanceof COSStream form && !COSName.IMAGE.equals(form.getCOSName(COSName.SUBTYPE)) ?
                       stream(form,
                              resources,
                              level) :
                       0;
      case PATTERN -> resource instanceof COSStream pattern ?
                      stream(pattern,
                             resources,
                             level) :
                      0;
      case GRAPHICS_STATE -> resource instanceof COSDictionary state && state.getDictionaryObject(COSName.SMASK) instanceof COSDictionary mask && mask.getDictionaryObject(GROUP) instanceof COSStream group ?
                             stream(group,
                                    resources,
                                    level) :
                             0;
    };
  }

  private COSBase resource(COSDictionary resources,
                           ContentItems.Use use) {
    COSName kind = switch (use.kind()) {
      case X_OBJECT -> COSName.XOBJECT;
      case PATTERN -> PATTERN;
      case GRAPHICS_STATE -> COSName.EXT_G_STATE;
    };
    if (resources == null || !(resources.getDictionaryObject(kind) instanceof COSDictionary named)) {
      return null;
    }
    if (use.kind() == ContentItems.Kind.X_OBJECT || use.kind() == ContentItems.Kind.PATTERN) {
      holders.add(named);
    }
    return named.getDictionaryObject(use.name());
  }

  private static COSDictionary resources(COSDictionary object,
                                         COSDictionary inherited) {
    return object.getDictionaryObject(COSName.RESOURCES) instanceof COSDictionary own ?
           own :
           inherited;
  }

  private static void checkLevel(int level) {
    if (level > MAX_LEVELS) {
      throw new StreamTooLargeException("The contents of the PDF are nested more than " + MAX_LEVELS + " levels deep");
    }
  }

  private static long times(int number,
                            long items) {
    return items > MAX_ALL_ITEMS ?
           items :
           items * number;
  }

  /**
   * The sum, which stays above all limits when it exceeds them.
   */
  private static long sum(long first,
                          long second) {
    return Math.min(first + second,
                    Long.MAX_VALUE / 4);
  }
}
