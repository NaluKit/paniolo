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

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Counts the items of a content stream while it is decoded: operators, operands, and the characters
 * of its texts. A PDF/A check keeps an object for each of them. It also counts how often the stream
 * names each resource that has contents of its own, such as a form, and which characters it shows in
 * which font.
 */
final class ContentItems
    extends OutputStream {
  /**
   * Most different resources, and most different characters in all fonts, of one stream.
   */
  static final int MAX_NAMES = 100_000;

  /**
   * The kinds of resources with contents, by the operator that uses them.
   */
  enum Kind {
    /**
     * {@code Do}
     */
    X_OBJECT,
    /**
     * {@code scn} and {@code SCN}
     */
    PATTERN,
    /**
     * {@code gs}
     */
    GRAPHICS_STATE
  }

  /**
   * A resource the stream uses.
   */
  record Use(Kind kind, String name) {
  }



  /**
   * A character code of one byte in a font.
   *
   * @param font the name of the font, or an empty string if the stream sets none before the text
   */
  record Shown(String font, int code) {
  }



  /**
   * Bytes of an inline image that count as one item; the check keeps them as they are.
   */
  private static final int IMAGE_BYTES = 32;

  private enum State {
    BETWEEN,
    TOKEN,
    NAME,
    TEXT,
    HEXADECIMAL,
    COMMENT,
    INLINE_IMAGE
  }

  private final long                  limit;
  private final String                tooMany;
  private final Map<Use, Integer>     uses  = new HashMap<>();
  private final Map<Shown, Integer>   shown = new HashMap<>();
  private final ArrayDeque<String>    fonts = new ArrayDeque<>();
  private final ByteArrayOutputStream token = new ByteArrayOutputStream();
  private       State                 state = State.BETWEEN;
  private       String                name;
  private       String                font  = "";
  private       long                  items;
  private       int                   depth;
  private       int                   imageBytes;
  private       boolean               escaped;
  /**
   * The digits of a character code that is not complete, and their number.
   */
  private       int                   code;
  private       int                   digits;
  private       boolean               image;
  private       int                   last;
  private       int                   beforeLast;
  private       int                   secondBeforeLast;

  /**
   * @param limit   the most items; more end the decoding
   * @param tooMany the message of the {@link StreamTooLargeException} then
   */
  ContentItems(long limit,
               String tooMany) {
    this.limit   = limit;
    this.tooMany = tooMany;
  }

  /**
   * The number of items; complete after {@link #close()}.
   */
  long items() {
    return items;
  }

  Map<Use, Integer> uses() {
    return uses;
  }

  /**
   * How often each character is shown.
   */
  Map<Shown, Integer> shown() {
    return shown;
  }

  @Override
  public void write(byte[] content,
                    int offset,
                    int length) {
    for (int i = offset; i < offset + length; i++) {
      write(content[i]);
    }
    if (items > limit) {
      throw new StreamTooLargeException(tooMany);
    }
  }

  @Override
  public void write(int value) {
    int c = value & 0xFF;
    switch (state) {
      case COMMENT -> {
        if (c == '\n' || c == '\r') {
          state = State.BETWEEN;
        }
      }
      case TEXT -> text(c);
      case HEXADECIMAL -> {
        if (c == '>') {
          if (digits == 1) {
            // A missing last digit is zero.
            show(code * 16);
          }
          state = State.BETWEEN;
        } else if (last == '<' && c == '<') {
          // The start of a dictionary, not of a text.
          state = State.BETWEEN;
        } else {
          items++;
          int digit = Character.digit(c,
                                      16);
          if (digit >= 0) {
            code = code * 16 + digit;
            if (++digits == 2) {
              show(code);
              code   = 0;
              digits = 0;
            }
          }
        }
      }
      case INLINE_IMAGE -> {
        if (isWhiteSpace(secondBeforeLast) && beforeLast == 'E' && last == 'I' && isWhiteSpace(c)) {
          state = State.BETWEEN;
        }
        if (++imageBytes % IMAGE_BYTES == 0) {
          items++;
        }
      }
      case TOKEN, NAME -> {
        if (isWhiteSpace(c) || isDelimiter(c)) {
          end();
          between(c);
        } else if (token.size() < 256) {
          token.write(c);
        }
      }
      case BETWEEN -> between(c);
    }
    secondBeforeLast = beforeLast;
    beforeLast       = last;
    last             = c;
  }

  @Override
  public void close() {
    if (state == State.TOKEN || state == State.NAME) {
      end();
    }
    state = State.BETWEEN;
  }

  private void text(int c) {
    items++;
    if (digits > 0) {
      // An octal code of up to three digits.
      if (c >= '0' && c <= '7' && digits < 3) {
        code = code * 8 + c - '0';
        digits++;
        return;
      }
      show(code & 0xFF);
      code   = 0;
      digits = 0;
    }
    if (escaped) {
      escaped = false;
      if (c >= '0' && c <= '7') {
        code   = c - '0';
        digits = 1;
      } else if (c != '\n' && c != '\r') {
        show(switch (c) {
          case 'n' -> '\n';
          case 'r' -> '\r';
          case 't' -> '\t';
          case 'b' -> '\b';
          case 'f' -> '\f';
          default -> c;
        });
      }
    } else if (c == '\\') {
      escaped = true;
    } else if (c == ')' && --depth == 0) {
      state = State.BETWEEN;
    } else {
      if (c == '(') {
        depth++;
      }
      show(c);
    }
  }

  private void show(int character) {
    shown.merge(new Shown(font,
                          character),
                1,
                Integer::sum);
    checkNames(shown);
  }

  private static void checkNames(Map<?, Integer> counted) {
    if (counted.size() > MAX_NAMES) {
      throw new StreamTooLargeException("A content stream of the PDF uses more than " + MAX_NAMES + " different resources or characters");
    }
  }

  private void between(int c) {
    if (isWhiteSpace(c)) {
      return;
    }
    items++;
    token.reset();
    code   = 0;
    digits = 0;
    switch (c) {
      case '(' -> {
        state = State.TEXT;
        depth = 1;
      }
      case '<' -> state = State.HEXADECIMAL;
      case '%' -> state = State.COMMENT;
      case '/' -> state = State.NAME;
      case '[', ']', '{', '}', ')', '>' -> state = State.BETWEEN;
      default -> {
        state = State.TOKEN;
        token.write(c);
      }
    }
  }

  private void end() {
    String text = token.toString(StandardCharsets.ISO_8859_1);
    if (state == State.NAME) {
      name = unescaped(text);
    } else {
      switch (text) {
        case "Do" -> use(Kind.X_OBJECT);
        case "scn", "SCN" -> use(Kind.PATTERN);
        case "Tf" -> font = name == null ?
                            "" :
                            name;
        case "q" -> fonts.push(font);
        case "Q" -> {
          if (!fonts.isEmpty()) {
            font = fonts.pop();
          }
        }
        case "gs" -> use(Kind.GRAPHICS_STATE);
        case "BI" -> image = true;
        default -> {
          // no resource
        }
      }
      if (image && "ID".equals(text)) {
        image = false;
        state = State.INLINE_IMAGE;
        return;
      }
    }
    state = State.BETWEEN;
  }

  private void use(Kind kind) {
    if (name == null) {
      return;
    }
    uses.merge(new Use(kind,
                       name),
               1,
               Integer::sum);
    checkNames(uses);
    if (kind == Kind.PATTERN) {
      // A color without a pattern has no name of its own.
      name = null;
    }
  }

  /**
   * The name with {@code #xx} replaced by the character.
   */
  private static String unescaped(String name) {
    if (name.indexOf('#') < 0) {
      return name;
    }
    var result = new StringBuilder();
    for (int i = 0; i < name.length(); i++) {
      int high = i + 2 < name.length() ?
                 Character.digit(name.charAt(i + 1),
                                 16) :
                 -1;
      int low  = i + 2 < name.length() ?
                 Character.digit(name.charAt(i + 2),
                                 16) :
                 -1;
      if (name.charAt(i) == '#' && high >= 0 && low >= 0) {
        result.append((char) (high * 16 + low));
        i += 2;
      } else {
        result.append(name.charAt(i));
      }
    }
    return result.toString();
  }

  private static boolean isWhiteSpace(int c) {
    return c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\f' || c == 0;
  }

  private static boolean isDelimiter(int c) {
    return c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']' || c == '{' || c == '}' || c == '/' || c == '%';
  }
}
