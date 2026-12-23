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

import org.verapdf.as.ASAtom;
import org.verapdf.as.io.ASInputStream;
import org.verapdf.cos.COSArray;
import org.verapdf.cos.COSBase;
import org.verapdf.cos.COSDictionary;
import org.verapdf.cos.COSDocument;
import org.verapdf.cos.COSName;
import org.verapdf.cos.COSObjType;
import org.verapdf.cos.COSObject;
import org.verapdf.cos.COSStream;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Measures the extent of a document before the PDF/A check: the references between its objects, its
 * fonts, and its character maps. Looks at the objects as veraPDF read them.
 *
 * <p>An object that several others refer to counts each time. The limits therefore apply to the
 * objects on all ways through the references, not only to the number of objects.
 */
final class DocumentWork {
  /**
   * Most objects that are visited from one object, counting those that several others refer to each
   * time; a structure tree has one for every paragraph.
   */
  private static final long MAX_VISITS  = 5_000_000;
  /**
   * Most levels of pages, fields and structure elements above each other.
   */
  private static final int  MAX_LEVELS  = 1_000;
  /**
   * Most entries of character maps compared with characters. veraPDF searches a list for every
   * character it finds in a text.
   */
  private static final long MAX_LOOKUPS = 3_000_000_000L;
  /**
   * Most entries of a character map with those it uses; the largest that are predefined have less than
   * 20,000.
   */
  static final long         MAX_ENTRIES = 200_000;
  /**
   * Character maps with fewer entries need no look at the texts.
   */
  private static final int  FEW_ENTRIES = 100;

  /**
   * References that lead down a tree, in groups that are followed together.
   */
  private static final List<Set<ASAtom>> TREES  = List.of(Set.of(ASAtom.K),
                                                          Set.of(ASAtom.KIDS,
                                                                 ASAtom.FIELDS),
                                                          Set.of(ASAtom.ORDER),
                                                          Set.of(ASAtom.FUNCTIONS),
                                                          Set.of(ASAtom.NEXT));
  /**
   * References that lead up.
   */
  private static final List<ASAtom>      LEVELS = List.of(ASAtom.PARENT,
                                                          ASAtom.P);

  private final WorkBudget           budget;
  private final Map<COSBase, Long>   searched    = new IdentityHashMap<>();
  private final Map<COSBase, Long>   fonts       = new IdentityHashMap<>();
  // By identity: equals() of veraPDF compares everything that the objects refer to.
  private final Set<COSStream>       attachments = Collections.newSetFromMap(new IdentityHashMap<>());
  private final Set<COSStream>       contents    = Collections.newSetFromMap(new IdentityHashMap<>());
  private       long                 mostSearched;

  private DocumentWork(WorkBudget budget) {
    this.budget = budget;
  }

  /**
   * Checks a document.
   *
   * @return the embedded files
   * @throws WorkBudget.UncheckableException if the extent of the document is not supported
   */
  static Set<COSStream> check(COSDocument document,
                               WorkBudget budget) {
    var work = new DocumentWork(budget);
    var dictionaries = dictionaries(document);
    for (Set<ASAtom> tree : TREES) {
      visits(dictionaries,
             tree);
    }
    for (ASAtom up : LEVELS) {
      levels(dictionaries,
             up);
    }
    for (COSDictionary dictionary : dictionaries) {
      work.font(dictionary);
      work.content(dictionary);
      work.files(dictionary);
    }
    work.lookups();
    return work.attachments;
  }

  /**
   * All dictionaries, also those inside of other objects, and the arrays among the objects.
   */
  private static List<COSDictionary> dictionaries(COSDocument document) {
    var            result = new ArrayList<COSDictionary>();
    Deque<COSBase> open   = new ArrayDeque<>();
    for (COSObject object : document.getObjects()) {
      add(object,
          open);
      while (!open.isEmpty()) {
        COSBase next = open.pop();
        if (next instanceof COSDictionary dictionary) {
          result.add(dictionary);
          for (COSObject value : dictionary.getValues()) {
            add(value,
                open);
          }
        } else if (next instanceof COSArray array) {
          for (COSObject value : array) {
            add(value,
                open);
          }
        }
      }
    }
    return result;
  }

  /**
   * Adds an object that others contain; one that they refer to is among the objects of the document.
   */
  private static void add(COSObject object,
                          Deque<COSBase> open) {
    if (object != null && !Boolean.TRUE.equals(object.isIndirect())) {
      COSBase base = object.get();
      if (base instanceof COSDictionary || base instanceof COSArray) {
        open.push(base);
      }
    }
  }

  /**
   * Limits the visits from each dictionary along the keys of a tree.
   */
  private static void visits(List<COSDictionary> dictionaries,
                             Set<ASAtom> keys) {
    var           visits  = new IdentityHashMap<COSBase, Long>();
    long          all     = 0;
    Deque<COSBase> open   = new ArrayDeque<>();
    for (COSDictionary dictionary : dictionaries) {
      if (visits.containsKey(dictionary) || !hasOne(dictionary,
                                                    keys)) {
        continue;
      }
      open.push(dictionary);
      while (!open.isEmpty()) {
        COSBase base = open.peek();
        Long    known = visits.get(base);
        if (known != null && known >= 0) {
          open.pop();
          continue;
        }
        List<COSBase> children = children(base,
                                          keys);
        if (known == null) {
          // Not complete before all below are; whoever meets it until then is below itself.
          visits.put(base,
                     -1L);
          for (COSBase child : children) {
            Long below = visits.get(child);
            if (below == null) {
              open.push(child);
            } else if (below < 0) {
              throw new WorkBudget.UncheckableException("its objects refer to themselves");
            }
          }
          continue;
        }
        long sum = 1;
        for (COSBase child : children) {
          Long below = visits.get(child);
          if (below == null || below < 0) {
            throw new WorkBudget.UncheckableException("its objects refer to themselves");
          }
          sum += below;
          if (sum > MAX_VISITS) {
            throw new WorkBudget.UncheckableException("its objects refer to each other too often");
          }
        }
        visits.put(base,
                   sum);
        open.pop();
      }
    }
  }

  private static boolean hasOne(COSDictionary dictionary,
                                Set<ASAtom> keys) {
    for (ASAtom key : keys) {
      if (Boolean.TRUE.equals(dictionary.knownKey(key))) {
        return true;
      }
    }
    return false;
  }

  /**
   * The dictionaries and arrays below an object.
   */
  private static List<COSBase> children(COSBase base,
                                        Set<ASAtom> keys) {
    var result = new ArrayList<COSBase>();
    if (base instanceof COSDictionary dictionary) {
      for (ASAtom key : keys) {
        child(dictionary.getKey(key),
              result);
      }
    } else if (base instanceof COSArray array) {
      for (COSObject value : array) {
        child(value,
              result);
      }
    }
    return result;
  }

  private static void child(COSObject object,
                            List<COSBase> result) {
    COSBase base = object == null ?
                   null :
                   object.getDirectBase();
    if (base instanceof COSDictionary || base instanceof COSArray) {
      result.add(base);
    }
  }

  /**
   * Limits how many dictionaries are above another.
   */
  private static void levels(List<COSDictionary> dictionaries,
                             ASAtom key) {
    var levels = new IdentityHashMap<COSBase, Integer>();
    for (COSDictionary dictionary : dictionaries) {
      var     path = new ArrayList<COSBase>();
      COSBase next = dictionary;
      while (next instanceof COSDictionary current && !levels.containsKey(current)) {
        path.add(current);
        if (path.size() > MAX_LEVELS) {
          throw new WorkBudget.UncheckableException("its content is nested too deeply");
        }
        COSObject up = current.getKey(key);
        next = up == null ?
               null :
               up.getDirectBase();
      }
      int level = next instanceof COSDictionary ?
                  levels.get(next) :
                  0;
      if (level + path.size() > MAX_LEVELS) {
        throw new WorkBudget.UncheckableException("its content is nested too deeply");
      }
      for (int i = path.size() - 1; i >= 0; i--) {
        levels.put(path.get(i),
                   ++level);
      }
    }
  }

  /**
   * Counts the work for the fonts and character maps that a dictionary refers to. A font program is
   * read again for every font that uses it.
   */
  private void font(COSDictionary dictionary) {
    COSObject descriptor = dictionary.getKey(ASAtom.FONT_DESC);
    if (descriptor != null && descriptor.getDirectBase() instanceof COSDictionary described) {
      program(described);
    }
    COSObject widths = dictionary.getKey(ASAtom.W);
    if (widths != null && widths.getDirectBase() instanceof COSArray array) {
      search(array.size() / 3);
    }
    COSObject descendants = dictionary.getKey(ASAtom.DESCENDANT_FONTS);
    if (descendants != null && descendants.getDirectBase() instanceof COSArray array) {
      characterMap(dictionary.getKey(ASAtom.ENCODING));
      if (array.size() > 0 && array.at(0) != null && array.at(0)
                                                          .getDirectBase() instanceof COSDictionary descendant) {
        COSObject below = descendant.getKey(ASAtom.FONT_DESC);
        if (below != null && below.getDirectBase() instanceof COSDictionary described) {
          program(described);
        }
      }
    }
    characterMap(dictionary.getKey(ASAtom.TO_UNICODE));
  }

  private void program(COSDictionary descriptor) {
    for (ASAtom key : List.of(ASAtom.FONT_FILE,
                              ASAtom.FONT_FILE2,
                              ASAtom.FONT_FILE3)) {
      COSObject file = descriptor.getKey(key);
      if (file == null || !(file.getDirectBase() instanceof COSStream stream)) {
        continue;
      }
      Long work = fonts.get(stream);
      if (work == null) {
        long   before  = budget.left();
        byte[] program = read(stream);
        if (key == ASAtom.FONT_FILE) {
          PostScriptWork.countFont(program,
                                   budget);
        } else if (key == ASAtom.FONT_FILE2 || ASAtom.OPEN_TYPE == stream.getNameKey(ASAtom.SUBTYPE)) {
          search(TrueTypeWork.count(program,
                                    budget));
        } else {
          CffWork.count(program,
                        budget);
        }
        fonts.put(stream,
                  before - budget.left());
      } else {
        budget.spend(work);
      }
    }
  }

  /**
   * Counts the entries of a character map and of those that it uses.
   */
  private void characterMap(COSObject map) {
    long      entries = 0;
    COSObject next    = map;
    var       seen    = Collections.newSetFromMap(new IdentityHashMap<COSBase, Boolean>());
    while (next != null) {
      COSBase base = next.getDirectBase();
      if (base instanceof COSStream stream && seen.add(stream)) {
        Long own = searched.get(stream);
        if (own == null) {
          own = PostScriptWork.countCharacterMap(read(stream),
                                                 budget);
          searched.put(stream,
                       own);
        }
        entries += own;
        // Every map copies the entries of the one it uses.
        budget.spend(entries);
        next = stream.getKey(ASAtom.USE_CMAP);
      } else {
        if (base instanceof COSName) {
          entries += PostScriptWork.predefined(next);
        }
        next = null;
      }
    }
    search(entries);
  }

  private void search(long entries) {
    if (entries > MAX_ENTRIES) {
      throw new WorkBudget.UncheckableException("a character map has too many entries");
    }
    mostSearched = Math.max(mostSearched,
                            entries);
  }

  /**
   * Remembers the streams with texts: those of pages, forms, patterns and Type 3 fonts.
   */
  private void content(COSDictionary dictionary) {
    COSObject page = dictionary.getKey(ASAtom.CONTENTS);
    if (page != null) {
      texts(page.getDirectBase());
    }
    COSObject glyphs = dictionary.getKey(ASAtom.CHAR_PROCS);
    if (glyphs != null && glyphs.getDirectBase() instanceof COSDictionary procedures) {
      for (COSObject procedure : procedures.getValues()) {
        texts(procedure.getDirectBase());
      }
    }
    if (dictionary instanceof COSStream && (dictionary.getNameKey(ASAtom.SUBTYPE) == ASAtom.FORM || Boolean.TRUE.equals(dictionary.knownKey(ASAtom.PATTERN_TYPE)))) {
      texts(dictionary);
    }
  }

  private void texts(COSBase base) {
    if (base instanceof COSStream stream) {
      contents.add(stream);
    } else if (base instanceof COSArray array) {
      for (COSObject part : array) {
        if (part.getDirectBase() instanceof COSStream stream) {
          contents.add(stream);
        }
      }
    }
  }

  /**
   * Limits the comparisons of characters with the entries of the largest character map.
   */
  private void lookups() {
    if (mostSearched <= FEW_ENTRIES) {
      return;
    }
    long most       = MAX_LOOKUPS / mostSearched;
    long characters = 0;
    for (COSStream content : contents) {
      characters += characters(content);
      if (characters > most) {
        throw new WorkBudget.UncheckableException("its texts and character maps need too much work");
      }
    }
  }

  /**
   * About the number of bytes in the texts of a content.
   */
  private static long characters(COSStream stream) {
    long characters = 0;
    int  depth      = 0;
    int  digits     = 0;
    boolean hexadecimal = false;
    boolean escaped     = false;
    byte[]  buffer      = new byte[8192];
    try (ASInputStream content = stream.getData(COSStream.FilterFlags.DECODE)) {
      int read;
      while (content != null && (read = content.read(buffer,
                                                        buffer.length)) > 0) {
        for (int i = 0; i < read; i++) {
          int c = buffer[i];
          if (depth > 0) {
            if (escaped) {
              escaped = false;
            } else if (c == '\\') {
              escaped = true;
              continue;
            } else if (c == '(') {
              depth++;
            } else if (c == ')' && --depth == 0) {
              continue;
            }
            characters++;
          } else if (hexadecimal) {
            if (c == '>') {
              hexadecimal = false;
            } else {
              digits++;
            }
          } else if (c == '(') {
            depth = 1;
          } else if (c == '<') {
            hexadecimal = true;
          }
        }
      }
    } catch (IOException | RuntimeException e) {
      // veraPDF does not read further, either.
    }
    return characters + digits / 2;
  }

  /**
   * Remembers the embedded files of a file specification.
   */
  private void files(COSDictionary dictionary) {
    COSObject files = dictionary.getKey(ASAtom.EF);
    if (files != null && files.getDirectBase() instanceof COSDictionary embedded) {
      for (COSObject file : embedded.getValues()) {
        if (file.getDirectBase() instanceof COSStream stream) {
          attachments.add(stream);
        }
      }
    }
  }

  /**
   * The decoded content, or what can be decoded of it.
   */
  static byte[] read(COSStream stream) {
    var    content = new ByteArrayOutputStream();
    byte[] buffer  = new byte[8192];
    try (ASInputStream data = stream.getData(COSStream.FilterFlags.DECODE)) {
      int read;
      while (data != null && (read = data.read(buffer,
                                                  buffer.length)) > 0) {
        content.write(buffer,
                      0,
                      read);
      }
    } catch (IOException | RuntimeException e) {
      // veraPDF does not read further, either.
    }
    return content.toByteArray();
  }
}
