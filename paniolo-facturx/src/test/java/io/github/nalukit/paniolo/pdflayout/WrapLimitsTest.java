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

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Wrapping of long words: the time grows with the length of the text, not with its square, and the
 * lines are those of a word that is measured as a whole.
 */
class WrapLimitsTest {
  private static final float        WIDTH = 200;
  private static       PDDocument   document;
  private static       Canvas.Style style;

  @BeforeAll
  static void loadFont()
      throws IOException {
    document = new PDDocument();
    try (var font = DocumentRenderer.class.getResourceAsStream(DocumentRenderer.DEFAULT_FONT)) {
      style = new Canvas.Style(new Canvas.Font(PDType0Font.load(document,
                                                                font),
                                               false),
                               9,
                               0);
    }
  }

  @AfterAll
  static void close()
      throws IOException {
    document.close();
  }

  /**
   * The lines of a word, each as long as fits, found by measuring one character more at a time.
   */
  private static List<String> lines(String word) {
    var lines = new ArrayList<String>();
    int start = 0;
    while (start < word.length()) {
      int end = start + 1;
      while (end < word.length() && style.width(word.substring(start,
                                                               end + 1)) <= WIDTH) {
        end++;
      }
      lines.add(word.substring(start,
                               end));
      start = end;
    }
    return lines;
  }

  private static String word(int length) {
    var random = new Random(length);
    var word   = new StringBuilder(length);
    for (int i = 0; i < length; i++) {
      word.append((char) (random.nextBoolean() ?
                          'a' + random.nextInt(26) :
                          '0' + random.nextInt(10)));
    }
    return word.toString();
  }

  @Test
  void theLinesOfAWordStayTheSame() {
    for (int length : new int[] { 1,
                                  30,
                                  60,
                                  500,
                                  4_095,
                                  4_096,
                                  4_097,
                                  4_150,
                                  9_000 }) {
      String word = word(length);
      assertEquals(lines(word),
                   style.wrap(word,
                              WIDTH),
                   () -> length + " characters");
    }
  }

  /**
   * The characters of a line vary between few wide and many narrow ones.
   */
  @Test
  void theLinesOfAWordWithWideAndNarrowPartsStayTheSame() {
    String word = "iiiiiiiiii".repeat(60) + "W".repeat(300) + "\uD83D\uDE00".repeat(200) + ".".repeat(900) + "WWWWi".repeat(50) + "l".repeat(400) + "M";
    var    lines = style.wrap(word,
                              WIDTH);
    assertEquals(word,
                 String.join("",
                             lines));
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i);
      assertTrue(style.width(line) <= WIDTH,
                 line);
      assertFalse(Character.isHighSurrogate(line.charAt(line.length() - 1)),
                  line);
      if (i + 1 < lines.size()) {
        String next = lines.get(i + 1);
        assertTrue(style.width(line + next.substring(0,
                                                     next.offsetByCodePoints(0,
                                                                             1))) > WIDTH,
                   line);
      }
    }
  }

  @Test
  void theTextAroundALongWordIsKept() {
    String word  = word(5_000);
    var    lines = style.wrap("before " + word + " after it\nnext",
                              WIDTH);
    assertEquals("before",
                 lines.get(0));
    assertEquals("next",
                 lines.get(lines.size() - 1));
    assertEquals("before " + word + " after it next",
                 "before " + String.join("",
                                         lines.subList(1,
                                                       lines.size() - 1)) + " next");
  }

  @Test
  void aWordOfTenMegabytesIsWrappedInTime() {
    String word  = "x".repeat(10_000_000);
    var    lines = assertTimeoutPreemptively(Duration.ofSeconds(15),
                                             () -> style.wrap(word,
                                                              WIDTH));
    assertTrue(lines.size() > 100_000);
    assertEquals(word.length(),
                 lines.stream()
                      .mapToInt(String::length)
                      .sum());
  }
}
