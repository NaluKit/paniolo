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
import java.util.Set;

/**
 * Counts the items of a content stream while it is decoded: operators, operands, and the characters
 * of its texts. A PDF/A check keeps an object for each of them. It also counts how often the stream
 * names each resource that has contents of its own, such as a form, and which characters it shows in
 * which font.
 *
 * <p>The stream is split like the check does it: an operator ends before a digit but not before a
 * percent sign, a sign starts another number, and an inline image ends with {@code EI} if something
 * follows that can be the next operand or operator. Where it is not certain what the check reads, in
 * comments and in images, everything that looks like an item counts.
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
   * A character code of one byte in a font, or {@link #ANY_CODE}.
   *
   * @param font the name of the font, or an empty string if the stream sets none before the text
   */
  record Shown(String font, int code) {
  }



  /**
   * The code of a character that is not decoded.
   */
  static final int ANY_CODE = -1;

  /**
   * Bytes of an inline image that count as one item; the check keeps them as they are.
   */
  private static final int         IMAGE_BYTES = 16;
  /**
   * Characters of a token that are kept; no known name is that long.
   */
  private static final int         MAX_TOKEN   = 256;
  /**
   * What shows behind an inline image that it has ended.
   */
  private static final Set<String> OPERATORS   = Set.of(("b B BMC BDC b* B* BX c cm d Do EMC EX f F f* gs h i J j l M m MP DP n Q q re ri s S sh v W w W* y " +
                                                         "CS cs SCN scn SC sc G g RG rg K k BI ID EI ET BT Td TD Tm T* Tj TJ ' \" Tc Tw Tz TL Tf Tr Ts d0 d1 true false null").split(" "));

  private enum State {
    BETWEEN,
    /**
     * An operator, which ends before white space, a digit, and some of the delimiters.
     */
    OPERATOR,
    /**
     * An operator or a word that ends before white space and every delimiter.
     */
    WORD,
    NUMBER,
    NAME,
    TEXT,
    HEXADECIMAL,
    ASCII_85,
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
  private       boolean               escaped;
  /**
   * The bytes read, those of the token, and the position at which an inline image begins.
   */
  private       long                  position;
  private       long                  tokenStart;
  private       long                  imageStart;
  private       boolean               separator;
  /**
   * The digits of a character code that is not complete, and their number.
   */
  private       int                   code;
  private       int                   digits;
  /**
   * The arrays and dictionaries that are open; a dictionary ends with the second {@code >}.
   */
  private       int                   nested;
  private       boolean               closing;
  /**
   * Whether the entries of an inline image are read, and the lengths they state.
   */
  private       boolean               image;
  private       Long                  length;
  private       Long                  shortLength;
  /**
   * Whether the name was the last token.
   */
  private       boolean               named;
  /**
   * Whether an image has ended if the next token fits.
   */
  private       boolean               afterImage;
  private       int                   last;
  private       int                   beforeLast;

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
        } else {
          hidden(c);
        }
      }
      case TEXT -> text(c);
      case HEXADECIMAL -> hexadecimal(c);
      case ASCII_85 -> {
        items++;
        if (c == '>' && last == '~' && position - tokenStart > 2) {
          state = State.BETWEEN;
        } else {
          for (int i = 0; i < (c == 'z' ? 4 : 1); i++) {
            show(ANY_CODE);
          }
        }
      }
      case INLINE_IMAGE -> image(c);
      case OPERATOR, WORD, NUMBER, NAME -> {
        if (state == State.OPERATOR && c == 'D' && last == 'I' && position == tokenStart + 1) {
          // The data begins at once, whatever follows.
          image      = false;
          afterImage = false;
          state      = State.INLINE_IMAGE;
          imageStart = position + 1;
          separator  = true;
        } else if (!endsBefore(c)) {
          if (token.size() < MAX_TOKEN) {
            token.write(c);
          }
        } else if (end()) {
          between(c);
        } else {
          state = State.INLINE_IMAGE;
          image(c);
        }
      }
      case BETWEEN -> between(c);
    }
    beforeLast = last;
    last       = c;
    position++;
  }

  @Override
  public void close() {
    if (state == State.OPERATOR || state == State.WORD || state == State.NAME) {
      end();
    }
    state = State.BETWEEN;
    fonts.clear();
  }

  /**
   * Whether the token does not contain the character.
   */
  private boolean endsBefore(int c) {
    return switch (state) {
      case NUMBER -> !isDigit(c) && c != '.';
      case OPERATOR -> isWhiteSpace(c) || c == '[' || c == ']' || c == '<' || c == '(' || c == '/' ||
                       isDigit(c) && !(last == 'd' && (c == '0' || c == '1'));
      default -> isWhiteSpace(c) || isDelimiter(c);
    };
  }

  /**
   * A character of a comment or an image: the beginning of an item, if it were read as one.
   */
  private void hidden(int c) {
    if (!isWhiteSpace(c) && (isWhiteSpace(last) || isDelimiter(last) || isDelimiter(c) || isNumber(c) != isNumber(last) || c == '-' || c == '+')) {
      items++;
    }
  }

  private void image(int c) {
    if (separator) {
      separator = false;
      if (isWhiteSpace(c)) {
        // One white space separates the operator from the data.
        imageStart++;
        return;
      }
    }
    long bytes = position - imageStart;
    if (last == 'I' && beforeLast == 'E' && isWhiteSpace(c) && bytes >= 2 && bytes >= imageLength()) {
      afterImage = true;
      state      = State.BETWEEN;
      return;
    }
    hidden(c);
    if (bytes % IMAGE_BYTES == 0) {
      items++;
    }
  }

  private long imageLength() {
    return shortLength != null ?
           shortLength :
           length != null ?
           length :
           0;
  }

  private void hexadecimal(int c) {
    if (position == tokenStart + 1 && c == '<') {
      // The start of a dictionary, not of a text.
      nested++;
      state = State.BETWEEN;
      return;
    }
    if (position == tokenStart + 1 && c == '~') {
      state = State.ASCII_85;
      return;
    }
    if (c == '>') {
      if (digits == 1) {
        // A missing last digit is zero.
        show(code * 16);
      }
      state = State.BETWEEN;
      return;
    }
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
      closing = false;
      return;
    }
    items++;
    token.reset();
    tokenStart = position;
    code       = 0;
    digits     = 0;
    boolean second = closing && c == '>';
    closing = false;
    switch (c) {
      case '(' -> {
        state = State.TEXT;
        depth = 1;
      }
      case '<' -> state = State.HEXADECIMAL;
      case '%' -> {
        // A comment is no token; the next one decides whether an image has ended.
        state = State.COMMENT;
        return;
      }
      case '/' -> {
        state      = State.NAME;
        afterImage = false;
        return;
      }
      case '[' -> {
        nested++;
        state = State.BETWEEN;
      }
      case ']' -> {
        nested = Math.max(0,
                          nested - 1);
        state  = State.BETWEEN;
      }
      default -> {
        if (c == '>' && nested > 0) {
          if (second) {
            nested--;
          } else {
            closing = true;
          }
          state = State.BETWEEN;
        } else if (isNumber(c)) {
          state = State.NUMBER;
          token.write(c);
        } else if (nested > 0 && isDelimiter(c)) {
          state = State.BETWEEN;
        } else {
          state = nested > 0 || c == 'B' || c == 'f' || c == 'n' || c == 't' ?
                  State.WORD :
                  State.OPERATOR;
          token.write(c);
          named = false;
          return;
        }
      }
    }
    afterImage = false;
    if (state != State.NUMBER) {
      named = false;
    }
  }

  /**
   * Ends a token.
   *
   * @return false if the token shows that the image before it goes on
   */
  private boolean end() {
    String text = token.toString(StandardCharsets.ISO_8859_1);
    State  kind = state;
    state = State.BETWEEN;
    switch (kind) {
      case NAME -> {
        name  = unescaped(text);
        named = true;
      }
      case NUMBER -> {
        if (image && named && nested == 0) {
          if ("L".equals(name)) {
            shortLength = number(text);
          } else if ("Length".equals(name)) {
            length = number(text);
          }
        }
        named = false;
      }
      default -> {
        if (afterImage) {
          afterImage = false;
          if (!OPERATORS.contains(text)) {
            return false;
          }
        }
        operator(text);
      }
    }
    return true;
  }

  private void operator(String text) {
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
      case "BI" -> {
        image       = true;
        length      = null;
        shortLength = null;
      }
      default -> {
        // no resource
      }
    }
  }

  /**
   * The integer, or the largest one with the sign if it is none.
   */
  private static long number(String text) {
    try {
      return (long) Double.parseDouble(text);
    } catch (NumberFormatException e) {
      return text.startsWith("-") ?
             Long.MIN_VALUE :
             Long.MAX_VALUE;
    }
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

  private static boolean isDigit(int c) {
    return c >= '0' && c <= '9';
  }

  private static boolean isNumber(int c) {
    return isDigit(c) || c == '.' || c == '-' || c == '+';
  }

  private static boolean isDelimiter(int c) {
    return c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']' || c == '{' || c == '}' || c == '/' || c == '%';
  }
}
