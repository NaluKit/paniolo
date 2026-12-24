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
 * Counts the work for reading the widths of a CFF font program, in the way veraPDF reads them: every
 * charstring up to its first operator other than a call of a subroutine. Subroutines can call each
 * other, so the number of calls does not follow from the size of the font.
 *
 * <p>What is malformed ends the reading where it ends in veraPDF, or later.
 */
final class CffWork {
  /**
   * Most numbers and calls that are open in a charstring; the format allows 48 and 10.
   */
  private static final int MAX_NUMBERS = 10_000;
  private static final int MAX_CALLS   = 1_000;

  private final byte[]     font;
  private final WorkBudget budget;
  /**
   * What the dictionaries state. A font dictionary keeps what the one before it stated.
   */
  private       long       charStrings;
  private       long       charSet;
  private       long       privateOffset;
  private       long       privateSize;
  private       long       subroutines    = -1;
  private       long       fontDicts      = -1;
  private       long       selector       = -1;
  private       int        charStringType = 2;

  private CffWork(byte[] font,
                  WorkBudget budget) {
    this.font   = font;
    this.budget = budget;
  }

  static void count(byte[] font,
                    WorkBudget budget) {
    try {
      new CffWork(font,
                  budget).count();
    } catch (EndOfFont e) {
      // veraPDF gives up here, too.
    }
  }

  private void count() {
    Index names   = index(at(2));
    Index top     = index(names.end());
    Index strings = index(top.end());
    Index global  = index(strings.end());
    if (top.count() == 0) {
      return;
    }
    dictionary(top.start(0),
               top.start(1),
               false);
    Index glyphs = index(charStrings);
    charSet(glyphs.count(),
            strings);
    try {
      // One set of local subroutines for the whole font.
      dictionary(privateOffset,
                 privateOffset + privateSize,
                 true);
      widths(glyphs,
             local(),
             global,
             null);
    } catch (EndOfFont e) {
      // The font can still be one with font dictionaries.
    }
    if (fontDicts < 0) {
      return;
    }
    subroutines = -1;
    // A set for each font dictionary, and a dictionary for each glyph.
    Index   dicts = index(fontDicts);
    Subrs[] local = new Subrs[dicts.count()];
    for (int i = 0; i < local.length; i++) {
      dictionary(dicts.start(i),
                 dicts.start(i + 1),
                 false);
      dictionary(privateOffset,
                 privateOffset + privateSize,
                 true);
      local[i] = local();
    }
    widths(glyphs,
           null,
           global,
           local);
  }

  /**
   * Reads a dictionary: the top one, that of a font or a private one.
   */
  private void dictionary(long from,
                          long to,
                          boolean isPrivate) {
    long   position = from;
    long[] numbers  = new long[48];
    int    count    = 0;
    while (position < to) {
      budget.spend(1);
      int first = at(position++);
      if (first >= 28 && first <= 30 || first >= 32 && first != 255) {
        long number;
        if (first == 30) {
          var text = new StringBuilder();
          boolean open = true;
          while (open) {
            int pair = at(position++);
            budget.spend(1);
            for (int digit : new int[] {pair >> 4,
                                        pair & 15}) {
              if (!open || digit == 13 || digit == 15) {
                open = false;
              } else if (text.length() < 64) {
                text.append(digit < 10 ?
                            String.valueOf(digit) :
                            digit == 10 ?
                            "." :
                            digit == 11 ?
                            "E" :
                            digit == 12 ?
                            "E-" :
                            "-");
              }
            }
          }
          number = real(text.toString());
        } else if (first == 28) {
          number = at(position) << 8 | at(position + 1);
          position += 2;
        } else if (first == 29) {
          number = number(position);
          position += 4;
        } else if (first < 247) {
          number = first - 139;
        } else {
          int second = at(position++);
          number = first < 251 ?
                   (first - 247) * 256L + second + 108 :
                   -(first - 251) * 256L - second - 108;
        }
        if (count == numbers.length) {
          numbers = Arrays.copyOf(numbers,
                                  count * 2);
        }
        numbers[count++] = number;
        continue;
      }
      if (first >= 22) {
        // Neither a number nor an operator: the numbers stay.
        continue;
      }
      int operator = first == 12 ?
                     1200 + (isPrivate ?
                             0 :
                             at(position++)) :
                     first;
      if (isPrivate) {
        if (operator == 19 && count > 0) {
          subroutines = numbers[count - 1] + privateOffset;
        }
        // Without numbers, the operators keep the stack as it is: empty.
      } else {
        long last = count == 0 ?
                    0 :
                    numbers[count - 1];
        switch (operator) {
          case 15 -> charSet = last;
          case 17 -> charStrings = last;
          case 18 -> {
            privateSize   = count < 2 ?
                            0 :
                            numbers[count - 2];
            privateOffset = last;
          }
          case 1206 -> charStringType = (int) last;
          case 1236 -> fontDicts = last;
          case 1237 -> selector = last;
          default -> {
          }
        }
      }
      count = 0;
    }
  }

  private static long real(String text) {
    try {
      return (long) Float.parseFloat(text);
    } catch (NumberFormatException e) {
      return 0;
    }
  }

  /**
   * The local subroutines that the last private dictionary refers to; veraPDF copies them each time.
   */
  private Subrs local() {
    if (subroutines == -1) {
      return new Subrs(new Index(0,
                                 1,
                                 0,
                                 0),
                       0);
    }
    Index index = index(subroutines);
    budget.spend((index.end() - subroutines) / 16);
    return new Subrs(index,
                     charStringType == 1 ?
                     0 :
                     bias(index.count()));
  }

  private static int bias(int count) {
    return count < 1240 ?
           107 :
           count < 33_900 ?
           1131 :
           32_768;
  }

  /**
   * The names of the glyphs: a text is copied for each of them.
   */
  private void charSet(int glyphs,
                       Index strings) {
    if (charSet >= 0 && charSet <= 2) {
      return;
    }
    try {
      long position = charSet;
      int  format   = at(position++);
      int  glyph    = 1;
      while (format <= 2 && glyph < glyphs) {
        int first = at(position) << 8 | at(position + 1);
        position += 2;
        int more = 0;
        if (format > 0) {
          more = at(position++);
          if (format == 2) {
            more = more << 8 | at(position++);
          }
        }
        for (int i = 0; i <= more; i++) {
          int string = first + i - 391;
          budget.spend(1 + (string >= 0 && string < strings.count() ?
                            Math.max(0,
                                     strings.start(string + 1) - strings.start(string)) / 16 :
                            0));
        }
        glyph += more + 1;
      }
    } catch (EndOfFont e) {
      // Only the names end here; what follows is counted in any case.
    }
  }

  private void widths(Index glyphs,
                      Subrs local,
                      Index global,
                      Subrs[] sets) {
    var      globals   = new Subrs(global,
                                   bias(global.count()));
    int[]    selected  = sets == null ?
                         null :
                         selected(glyphs.count());
    for (int i = 0; i < glyphs.count(); i++) {
      Subrs used = local;
      if (sets != null) {
        if (selected[i] >= sets.length) {
          continue;
        }
        used = sets[selected[i]];
      }
      charString(glyphs,
                 i,
                 used,
                 globals);
    }
  }

  /**
   * The font dictionary of each glyph.
   */
  private int[] selected(int glyphs) {
    var  selected = new int[glyphs];
    long position = selector;
    int  format   = at(position++);
    if (format == 0) {
      for (int i = 0; i < glyphs; i++) {
        selected[i] = at(position++);
      }
    } else if (format == 3) {
      int ranges = at(position) << 8 | at(position + 1);
      int first  = at(position + 2) << 8 | at(position + 3);
      position += 4;
      for (int i = 0; i < ranges; i++) {
        int dict = at(position);
        int next = at(position + 1) << 8 | at(position + 2);
        position += 3;
        int end = Math.min(next,
                           glyphs);
        if (first < end) {
          budget.spend((end - first) / 8);
          Arrays.fill(selected,
                      first,
                      end,
                      dict);
        }
        first = next;
      }
    } else {
      throw new EndOfFont();
    }
    return selected;
  }

  /**
   * Reads a charstring up to its first operator.
   */
  private void charString(Index glyphs,
                          int glyph,
                          Subrs local,
                          Subrs global) {
    int[]  numbers   = new int[48];
    int    count     = 0;
    long[] positions = new long[16];
    long[] ends      = new long[16];
    int    open      = 1;
    positions[0] = glyphs.start(glyph);
    ends[0]      = glyphs.start(glyph + 1);
    budget.spend(1 + Math.max(0,
                              ends[0] - positions[0]) / 64);
    int[] operand = new int[4];
    while (true) {
      budget.spend(1);
      // An exhausted subroutine continues where it was called.
      while (open > 0 && ended(positions[open - 1],
                               ends[open - 1])) {
        open--;
        budget.spend(1);
      }
      if (open == 0) {
        return;
      }
      int first = font[(int) positions[open - 1]++] & 0xFF;
      int bytes = first == 28 ?
                  2 :
                  first == 255 ?
                  4 :
                  first > 246 ?
                  1 :
                  0;
      for (int i = 0; i < bytes; i++) {
        while (open > 0 && ended(positions[open - 1],
                                 ends[open - 1])) {
          open--;
        }
        operand[i] = open == 0 ?
                     0 :
                     font[(int) positions[open - 1]++] & 0xFF;
      }
      if (first == 28 || first > 31) {
        if (count == numbers.length) {
          if (count >= MAX_NUMBERS) {
            throw new WorkBudget.UncheckableException("its fonts need too much work");
          }
          numbers = Arrays.copyOf(numbers,
                                  count * 2);
        }
        numbers[count++] = first == 28 ?
                           (short) (operand[0] << 8 | operand[1]) :
                           first < 247 ?
                           first - 139 :
                           first < 251 ?
                           (first - 247) * 256 + operand[0] + 108 :
                           first < 255 ?
                           -(first - 251) * 256 - operand[0] - 108 :
                           // A number with a fraction of 16 bits.
                           (int) ((float) (operand[0] << 24 | operand[1] << 16 | operand[2] << 8 | operand[3]) / 65_536);
      } else if (first == 10 || first == 29) {
        if (count > 0) {
          Subrs called = first == 10 ?
                         local :
                         global;
          int number = numbers[--count] + called.bias();
          if (called.index()
                    .count() > Math.max(number,
                                        0)) {
            if (number < 0) {
              return;
            }
            if (open == positions.length) {
              if (open >= MAX_CALLS) {
                throw new WorkBudget.UncheckableException("its fonts need too much work");
              }
              positions = Arrays.copyOf(positions,
                                        open * 2);
              ends      = Arrays.copyOf(ends,
                                        open * 2);
            }
            positions[open] = called.index()
                                    .start(number);
            ends[open]      = called.index()
                                    .start(number + 1);
            budget.spend(1 + Math.max(0,
                                      ends[open] - positions[open]) / 64);
            open++;
          }
        }
      } else if (first != 11) {
        return;
      }
    }
  }

  private boolean ended(long position,
                        long end) {
    return position >= end || position < 0 || position >= font.length;
  }

  private Index index(long offset) {
    int count = at(offset) << 8 | at(offset + 1);
    if (count == 0) {
      return new Index(0,
                       1,
                       offset + 2,
                       offset + 2);
    }
    int size = at(offset + 2);
    if (size < 1 || size > 4) {
      throw new EndOfFont();
    }
    budget.spend(count / 4);
    long data = offset + 3 + (count + 1L) * size - 1;
    long end  = 0;
    for (int i = 0; i < size; i++) {
      end = end << 8 | at(offset + 3 + (long) count * size + i);
    }
    if (end < 1 || data + end > font.length) {
      throw new EndOfFont();
    }
    return new Index(count,
                     size,
                     offset,
                     data + end);
  }

  private int number(long position) {
    return at(position) << 24 | at(position + 1) << 16 | at(position + 2) << 8 | at(position + 3);
  }

  private int at(long position) {
    if (position < 0 || position >= font.length) {
      throw new EndOfFont();
    }
    return font[(int) position] & 0xFF;
  }

  /**
   * A list of byte strings.
   *
   * @param offset where the list begins
   * @param end    the position behind the list
   */
  private final class Index {
    private final int  count;
    private final int  size;
    private final long offset;
    private final long end;

    Index(int count,
          int size,
          long offset,
          long end) {
      this.count  = count;
      this.size   = size;
      this.offset = offset;
      this.end    = end;
    }

    int count() {
      return count;
    }

    long end() {
      return end;
    }

    /**
     * Where an entry begins; the one before it ends there.
     */
    long start(int entry) {
      long position = offset + 3 + (long) entry * size;
      int  start    = 0;
      for (int i = 0; i < size; i++) {
        start = start << 8 | at(position + i);
      }
      return offset + 3 + (count + 1L) * size - 1 + start;
    }
  }



  /**
   * Subroutines and what is added to the numbers that call them.
   */
  private record Subrs(Index index,
                       int bias) {
  }



  private static final class EndOfFont
      extends RuntimeException {
    private static final long serialVersionUID = 1L;

    EndOfFont() {
      super(null,
            null,
            false,
            false);
    }
  }
}
