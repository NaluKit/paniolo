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
import org.verapdf.as.CharTable;
import org.verapdf.as.filters.io.ASBufferedInFilter;
import org.verapdf.as.io.ASInputStream;
import org.verapdf.as.io.ASMemoryInStream;
import org.verapdf.cos.COSName;
import org.verapdf.cos.COSObjType;
import org.verapdf.cos.COSObject;
import org.verapdf.parser.SeekableBaseParser;
import org.verapdf.parser.Token;
import org.verapdf.parser.postscript.PSObject;
import org.verapdf.parser.postscript.PSParser;
import org.verapdf.parser.postscript.PostScriptException;
import org.verapdf.pd.font.cmap.CMapBaseParser;
import org.verapdf.pd.font.cmap.PDCMap;
import org.verapdf.pd.font.type1.EexecFilterDecode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Stack;

/**
 * Counts the work for Type 1 fonts and character maps. Both are PostScript programs, which veraPDF
 * runs. They are run here in the same way, with the operators of veraPDF, on a stack and a dictionary
 * that count every access.
 */
final class PostScriptWork
    extends PSParser {
  private static final byte[] END_OF_PRIVATE = "cleartomark".getBytes(StandardCharsets.ISO_8859_1);

  private final WorkBudget             budget;
  private final Stack<COSObject>       stack;
  private final Map<ASAtom, COSObject> names;
  /**
   * The entries of the character map that are searched for each character.
   */
  private       long                   searched;
  private       COSObject              lastName;

  private PostScriptWork(byte[] program,
                         WorkBudget budget)
      throws IOException {
    super(stream(program));
    this.budget = budget;
    this.stack  = new CountingStack(budget);
    this.names  = new CountingMap(budget);
  }

  private PostScriptWork(CMapBaseParser parser,
                         WorkBudget budget) {
    super(parser);
    this.budget = budget;
    this.stack  = new CountingStack(budget);
    this.names  = new CountingMap(budget);
  }

  /**
   * Counts the work for a Type 1 font program.
   */
  static void countFont(byte[] font,
                        WorkBudget budget) {
    budget.spend(font.length / 16);
    try (var program = new PostScriptWork(font,
                                          budget)) {
      program.start();
      COSObject next = program.nextObject();
      while (!program.ended()) {
        if (next.getType() == COSObjType.COS_NAME && "eexec".equals(next.getString())) {
          program.privatePart();
        } else {
          program.run(next);
        }
        next = program.nextObject();
      }
    } catch (WorkBudget.UncheckableException e) {
      throw e;
    } catch (IOException | PostScriptException | RuntimeException e) {
      // The program is malformed; veraPDF does not run it further, either.
    }
  }

  /**
   * Counts the work for a character map.
   *
   * @return the entries that are searched for each character
   */
  static long countCharacterMap(byte[] map,
                                WorkBudget budget) {
    budget.spend(map.length / 16);
    PostScriptWork program = null;
    try {
      program = new PostScriptWork(new CMapBaseParser(stream(map)),
                                   budget);
      program.start();
      COSObject next = program.nextObject();
      while (!program.ended()) {
        program.mapping(next);
        next = program.nextObject();
      }
    } catch (WorkBudget.UncheckableException e) {
      throw e;
    } catch (IOException | PostScriptException | RuntimeException e) {
      // The map is malformed; veraPDF does not read it further, either.
    }
    return program == null ?
           0 :
           program.searched;
  }

  /**
   * The entries of a character map that veraPDF brings along, or 0 if there is none with the name.
   */
  static long predefined(COSObject name) {
    if (name == null || name.getType() != COSObjType.COS_NAME || String.valueOf(name.getString())
                                                                       .startsWith("Identity")) {
      return 0;
    }
    var map = new PDCMap(name).getCMapFile();
    return map == null ?
           0 :
           map.getCidMappings()
              .size();
  }

  private static ASInputStream stream(byte[] content)
      throws IOException {
    return new ASMemoryInStream(content,
                                content.length,
                                false);
  }

  private void start()
      throws IOException {
    getBaseParser().initializeToken();
    getBaseParser().skipSpaces(true);
  }

  private boolean ended() {
    return token().type == Token.Type.TT_EOF;
  }

  private Token token() {
    return getBaseParser().getToken();
  }

  private void run(COSObject object)
      throws PostScriptException {
    PSObject.getPSObject(object)
            .execute(stack,
                     names);
  }

  /**
   * An object of a character map: the beginning of a list, the name of another map or an operator.
   */
  private void mapping(COSObject object)
      throws IOException, PostScriptException {
    if (object.getType() == COSObjType.COS_INTEGER) {
      int       length = (int) token().integer;
      COSObject next   = nextObject();
      if (token().type != Token.Type.TT_KEYWORD || !list(length,
                                                         token().getValue())) {
        run(object);
        run(next);
      }
    } else if (object.getType() == COSObjType.COS_NAME) {
      if ("usecmap".equals(token().getValue())) {
        long used = predefined(lastName);
        budget.spend(used);
        searched += used;
        if (searched > DocumentWork.MAX_ENTRIES) {
          throw new WorkBudget.UncheckableException("a character map has too many entries");
        }
      } else {
        run(object);
        lastName = object;
      }
    } else {
      run(object);
    }
  }

  /**
   * Reads a list if the keyword begins one that has entries.
   */
  private boolean list(int length,
                       String keyword)
      throws IOException {
    if (!keyword.startsWith("begin")) {
      return false;
    }
    int spaces = 0;
    for (int i = 0; i < length; i++) {
      budget.spend(1);
      switch (keyword) {
        case "begincodespacerange" -> {
          hexadecimal();
          hexadecimal();
          // Compared with all others.
          budget.spend(++spaces);
          searched++;
        }
        case "begincidrange", "beginnotdefrange" -> {
          hexadecimal();
          hexadecimal();
          integer();
          searched++;
        }
        case "begincidchar", "beginnotdefchar" -> {
          hexadecimal();
          integer();
          searched++;
        }
        case "beginbfchar" -> {
          hexadecimal();
          text();
        }
        case "beginbfrange" -> {
          byte[] first = hexadecimal();
          byte[] last  = hexadecimal();
          getBaseParser().nextToken();
          if (token().type == Token.Type.TT_OPENARRAY) {
            // Both ends differ in the last byte only.
            for (int code = lastByte(first); code <= lastByte(last); code++) {
              text();
            }
            getBaseParser().nextToken();
          } else {
            searched++;
          }
        }
        default -> {
          return false;
        }
      }
    }
    getBaseParser().nextToken();
    return true;
  }

  private static int lastByte(byte[] code) {
    return code.length == 0 ?
           0 :
           code[code.length - 1] & 0xFF;
  }

  private byte[] hexadecimal()
      throws IOException {
    getBaseParser().nextToken();
    expect(token().type == Token.Type.TT_HEXSTRING);
    return token().getByteValue();
  }

  private void integer()
      throws IOException {
    getBaseParser().nextToken();
    expect(token().type == Token.Type.TT_INTEGER);
  }

  private void text()
      throws IOException {
    getBaseParser().nextToken();
    expect(token().type == Token.Type.TT_NAME || token().type == Token.Type.TT_HEXSTRING);
  }

  private static void expect(boolean expected)
      throws IOException {
    if (!expected) {
      throw new IOException("Unexpected entry");
    }
  }

  /**
   * The encrypted part of a font, with the outlines.
   */
  private void privatePart()
      throws IOException {
    ASBufferedInFilter source = getSource();
    while (!source.isEOF()) {
      byte next = source.readByte();
      if (next != ' ' && next != '\t' && next != '\r' && next != '\n' && next != '\f') {
        source.unread();
        break;
      }
    }
    try (var encoded = source.getStreamUntilToken(END_OF_PRIVATE);
         var decoded = new EexecFilterDecode(encoded,
                                             false)) {
      new PrivatePart(decoded).check();
    }
  }

  /**
   * Checks the lengths that the outlines state; none of them may be negative.
   */
  private static final class PrivatePart
      extends SeekableBaseParser {
    PrivatePart(InputStream content)
        throws IOException {
      super(content);
    }

    void check()
        throws IOException {
      boolean outlines = false;
      initializeToken();
      skipSpaces(true);
      while (getToken().type != Token.Type.TT_EOF && (!outlines || !getToken().getValue()
                                                                              .startsWith("closefile"))) {
        nextToken();
        if (getToken().type != Token.Type.TT_NAME) {
          continue;
        }
        String name = getToken().getValue();
        if (name.equals("CharStrings")) {
          outlines = true;
          nextToken();
          if (getToken().type == Token.Type.TT_INTEGER) {
            int glyphs = (int) getToken().integer;
            skipTokens(3);
            for (int i = 0; i < glyphs && glyph(); i++) {
              // Each one moves on.
            }
          }
        } else if (name.equals("Subrs")) {
          nextToken();
          int subroutines = (int) getToken().integer;
          nextToken();
          for (int i = 0; i < subroutines && subroutine(); i++) {
            // Each one moves on.
          }
        }
      }
    }

    @Override
    protected void readName()
        throws IOException {
      clearToken();
      while (!source.isEOF()) {
        byte next = source.readByte();
        if (CharTable.isTokenDelimiter(next)) {
          source.unread();
          return;
        }
        appendToToken(next);
      }
    }

    private boolean glyph()
        throws IOException {
      nextToken();
      if (getToken().type != Token.Type.TT_NAME) {
        if (getToken().type == Token.Type.TT_KEYWORD && "end".equals(getToken().getValue())) {
          return false;
        }
        throw new IOException("Unexpected entry");
      }
      nextToken();
      expect(getToken().type == Token.Type.TT_INTEGER);
      long length = getToken().integer;
      beginOfData();
      skipSingleSpace(false);
      skipData(length);
      nextToken();
      return true;
    }

    private boolean subroutine()
        throws IOException {
      nextToken();
      if (!"dup".equals(getToken().getValue())) {
        return false;
      }
      skipTokens(2);
      long length = getToken().integer;
      beginOfData();
      skipSpaces();
      skipData(length);
      nextToken();
      if ("noaccess".equals(getToken().getValue())) {
        nextToken();
      }
      return true;
    }

    /**
     * Skips the operator before the data, {@code RD} or {@code -|}.
     */
    private void beginOfData()
        throws IOException {
      skipSpaces();
      if (source.read() == '-') {
        source.read();
      } else {
        source.unread();
        nextToken();
      }
    }

    private void skipData(long length)
        throws IOException {
      if (length < 0) {
        throw new WorkBudget.UncheckableException("a font states a negative length");
      }
      long begin = getSource().getOffset();
      expect(length <= getSource().getStreamLength() - begin);
      getSource().seek(begin + length);
    }

    private void skipTokens(int count)
        throws IOException {
      for (int i = 0; i < count; i++) {
        nextToken();
      }
    }
  }



  /**
   * The operands of a program. Arrays count with their size, because operators create and copy them.
   */
  private static final class CountingStack
      extends Stack<COSObject> {
    private static final long serialVersionUID = 1L;
    /**
     * Most operands; a Type 1 font may use 24, a character map some hundreds.
     */
    private static final int  MAX_OPERANDS     = 200_000;

    private final transient WorkBudget budget;

    CountingStack(WorkBudget budget) {
      this.budget = budget;
    }

    @Override
    public COSObject push(COSObject object) {
      grow(1);
      budget.spend(size(object));
      return super.push(object);
    }

    @Override
    public synchronized boolean add(COSObject object) {
      grow(1);
      return super.add(object);
    }

    @Override
    public synchronized boolean addAll(Collection<? extends COSObject> objects) {
      grow(objects.size());
      return super.addAll(objects);
    }

    @Override
    public synchronized COSObject pop() {
      COSObject object = super.pop();
      budget.spend(size(object));
      return object;
    }

    @Override
    public synchronized COSObject peek() {
      budget.spend(1);
      return super.peek();
    }

    @Override
    public synchronized COSObject get(int index) {
      budget.spend(1);
      return super.get(index);
    }

    @Override
    public boolean empty() {
      budget.spend(1);
      return super.empty();
    }

    @Override
    public void clear() {
      budget.spend(1 + super.size() / 16);
      super.clear();
    }

    private void grow(int objects) {
      budget.spend(objects);
      if (super.size() + objects > MAX_OPERANDS) {
        throw new WorkBudget.UncheckableException("its fonts need too much work");
      }
    }

    private static int size(COSObject object) {
      return object != null && object.getType() == COSObjType.COS_ARRAY ?
             1 + object.size() / 8 :
             1;
    }
  }



  /**
   * The names that a program defines.
   */
  private static final class CountingMap
      extends HashMap<ASAtom, COSObject> {
    private static final long serialVersionUID = 1L;

    private final transient WorkBudget budget;

    CountingMap(WorkBudget budget) {
      this.budget = budget;
    }

    @Override
    public COSObject get(Object name) {
      budget.spend(1);
      return super.get(name);
    }

    @Override
    public COSObject put(ASAtom name,
                         COSObject value) {
      budget.spend(1);
      return super.put(name,
                       value);
    }

    @Override
    public boolean containsKey(Object name) {
      budget.spend(1);
      return super.containsKey(name);
    }
  }
}
