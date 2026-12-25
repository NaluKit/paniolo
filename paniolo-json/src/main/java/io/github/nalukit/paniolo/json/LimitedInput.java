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
package io.github.nalukit.paniolo.json;

import tools.jackson.core.io.IOContext;
import tools.jackson.core.io.InputDecorator;

import java.io.DataInput;
import java.io.FilterInputStream;
import java.io.FilterReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;

/**
 * Counts the bytes of a JSON document while Jackson reads it. Jackson's own limit for the length of a
 * document is checked only when the next part is loaded, so it is not exact, and it counts characters
 * for a string.
 */
final class LimitedInput
    extends InputDecorator {
  private static final long serialVersionUID = 1L;

  private final long maxBytes;

  LimitedInput(long maxBytes) {
    this.maxBytes = maxBytes;
  }

  @Override
  public InputStream decorate(IOContext context,
                              InputStream in) {
    return new LimitedStream(in,
                             maxBytes);
  }

  @Override
  public InputStream decorate(IOContext context,
                              byte[] source,
                              int offset,
                              int length) {
    if (length > maxBytes) {
      throw new JsonTooLargeException(maxBytes);
    }
    // Jackson reads the array itself.
    return null;
  }

  /**
   * Jackson reads this source byte by byte and checks its own limit exactly.
   */
  @Override
  public DataInput decorate(IOContext context,
                            DataInput input) {
    return input;
  }

  @Override
  public Reader decorate(IOContext context,
                         Reader reader) {
    return new LimitedReader(reader,
                             maxBytes);
  }

  /**
   * Reads at most one byte beyond the limit.
   */
  private static final class LimitedStream
      extends FilterInputStream {
    private final long maxBytes;
    private       long left;

    private LimitedStream(InputStream in,
                          long maxBytes) {
      super(in);
      this.maxBytes = maxBytes;
      this.left     = maxBytes;
    }

    private void count(long bytes) {
      left -= bytes;
      if (left < 0) {
        throw new JsonTooLargeException(maxBytes);
      }
    }

    @Override
    public int read()
        throws IOException {
      int next = super.read();
      if (next >= 0) {
        count(1);
      }
      return next;
    }

    @Override
    public int read(byte[] target,
                    int offset,
                    int length)
        throws IOException {
      int count = super.read(target,
                             offset,
                             left < length ?
                             (int) left + 1 :
                             length);
      if (count > 0) {
        count(count);
      }
      return count;
    }

    @Override
    public long skip(long bytes)
        throws IOException {
      long skipped = super.skip(Math.min(bytes,
                                         left + 1));
      count(skipped);
      return skipped;
    }

    @Override
    public boolean markSupported() {
      return false;
    }
  }

  /**
   * Counts the characters as if they were encoded in UTF-8.
   */
  private static final class LimitedReader
      extends FilterReader {
    private final long maxBytes;
    private       long left;

    private LimitedReader(Reader reader,
                          long maxBytes) {
      super(reader);
      this.maxBytes = maxBytes;
      this.left     = maxBytes;
    }

    private void count(char character) {
      // The two halves of a character beyond the basic plane have 4 bytes together.
      left -= character < 0x80 ?
              1 :
              character < 0x800 || Character.isSurrogate(character) ?
              2 :
              3;
      if (left < 0) {
        throw new JsonTooLargeException(maxBytes);
      }
    }

    @Override
    public int read()
        throws IOException {
      int next = super.read();
      if (next >= 0) {
        count((char) next);
      }
      return next;
    }

    @Override
    public int read(char[] target,
                    int offset,
                    int length)
        throws IOException {
      int count = super.read(target,
                             offset,
                             length);
      for (int i = offset; i < offset + count; i++) {
        count(target[i]);
      }
      return count;
    }

    @Override
    public boolean markSupported() {
      return false;
    }
  }
}
