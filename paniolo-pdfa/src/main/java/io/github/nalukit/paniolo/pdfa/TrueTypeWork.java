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

import java.util.Arrays;

/**
 * Counts the work for the tables of a TrueType font that does not follow from their sizes: ranges of a
 * character table may overlap, and the names of the glyphs are searched from the start of a list.
 */
final class TrueTypeWork {
  private static final int CFF  = 0x43464620;
  private static final int CMAP = 0x636D6170;
  private static final int POST = 0x706F7374;
  /**
   * The names that the format predefines.
   */
  private static final int PREDEFINED_NAMES = 258;

  private final byte[]     font;
  private final WorkBudget budget;

  private TrueTypeWork(byte[] font,
                       WorkBudget budget) {
    this.font   = font;
    this.budget = budget;
  }

  /**
   * Counts the work for a TrueType font, or an OpenType font with CFF outlines.
   *
   * @return the entries that are searched for each character
   */
  static int count(byte[] font,
                   WorkBudget budget) {
    return new TrueTypeWork(font,
                            budget).count();
  }

  private int count() {
    int     tables   = uShort(4);
    int     searched = 0;
    boolean outlines = false;
    // The last table of a kind counts, and the first one of the outlines.
    long    cmap     = -1;
    long    post     = -1;
    long    length   = 0;
    for (int i = 0; i < tables; i++) {
      long entry = 12 + 16L * i;
      if (entry + 16 > font.length) {
        break;
      }
      int  tag    = (int) uLong(entry);
      long offset = uLong(entry + 8);
      if (tag == CMAP) {
        cmap = offset;
      } else if (tag == POST) {
        post   = offset;
        length = uLong(entry + 12);
      } else if (tag == CFF && !outlines && offset < font.length) {
        outlines = true;
        CffWork.count(Arrays.copyOfRange(font,
                                                   (int) offset,
                                                   (int) Math.min(font.length,
                                                                  offset + uLong(entry + 12))),
                      budget);
      }
    }
    if (cmap >= 0 && cmap < font.length) {
      searched = characters(cmap);
    }
    if (post >= 0 && post < font.length) {
      names(post,
            length);
    }
    return searched;
  }

  private int characters(long table) {
    int count = uShort(table + 2);
    for (int i = 0; i < count; i++) {
      budget.spend(1);
      long entry = table + 4 + 8L * i;
      if (entry + 8 > font.length) {
        break;
      }
      long offset = table + uLong(entry + 4);
      switch (uShort(offset)) {
        case 0 -> budget.spend(256);
        case 4 -> {
          int segments = uShort(offset + 6) / 2;
          for (int segment = 0; segment < segments; segment++) {
            int end   = uShort(offset + 14 + 2L * segment);
            int start = uShort(offset + 16 + 2L * (segments + segment));
            budget.spend(1 + Math.max(0,
                                      end - start + 1));
          }
        }
        case 6 -> budget.spend(uShort(offset + 8));
        default -> {
        }
      }
    }
    return count;
  }

  private void names(long table,
                     long length) {
    if (uLong(table) != 0x20000) {
      return;
    }
    int  glyphs   = uShort(table + 32);
    long position = table + 34 + 2L * glyphs;
    int  names    = 0;
    while (position < Math.min(font.length,
                               table + length)) {
      position += 1 + (font[(int) position] & 0xFF);
      names++;
    }
    for (int i = 0; i < glyphs; i++) {
      int name = uShort(table + 34 + 2L * i) - PREDEFINED_NAMES;
      if (name >= 0 && name < names) {
        // The list is searched from the nearer end.
        budget.spend(1 + Math.min(name,
                                  names - name) / 4);
      }
    }
  }

  private int uShort(long position) {
    return at(position) << 8 | at(position + 1);
  }

  private long uLong(long position) {
    return (long) uShort(position) << 16 | uShort(position + 2);
  }

  /**
   * A byte, or 0 behind the end, where veraPDF stops.
   */
  private int at(long position) {
    return position < 0 || position >= font.length ?
           0 :
           font[(int) position] & 0xFF;
  }
}
