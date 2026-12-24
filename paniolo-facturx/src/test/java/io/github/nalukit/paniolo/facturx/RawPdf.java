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
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Writes a PDF object by object, also one that no library would write. Object 1 is the catalog.
 */
final class RawPdf {
  static final  String                FLATE   = "/Filter/FlateDecode";
  private final ByteArrayOutputStream out     = new ByteArrayOutputStream();
  private final Map<Integer, Integer> offsets = new TreeMap<>();

  RawPdf() {
    write("%PDF-1.7\n%\u00e2\u00e3\u00cf\u00d3\n");
  }

  /**
   * The text again and again, compressed; {@code megabytes} long when it is expanded.
   */
  static byte[] repeated(String text,
                         int megabytes) {
    byte[] unit = text.repeat((1 << 20) / text.length())
                      .getBytes(StandardCharsets.ISO_8859_1);
    byte[][] parts = new byte[megabytes][];
    java.util.Arrays.fill(parts,
                          unit);
    return deflated(parts);
  }

  static byte[] deflated(byte[]... parts) {
    var out      = new ByteArrayOutputStream();
    var deflater = new Deflater();
    try (var deflate = new DeflaterOutputStream(out,
                                                deflater,
                                                1 << 16)) {
      for (byte[] part : parts) {
        deflate.write(part);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } finally {
      deflater.end();
    }
    return out.toByteArray();
  }

  RawPdf object(int number,
                String content) {
    offsets.put(number,
                out.size());
    write(number + " 0 obj\n" + content + "\nendobj\n");
    return this;
  }

  RawPdf stream(int number,
                String entries,
                byte[] content) {
    offsets.put(number,
                out.size());
    write(number + " 0 obj\n<<" + entries + "/Length " + content.length + ">>\nstream\n");
    out.writeBytes(content);
    write("\nendstream\nendobj\n");
    return this;
  }

  RawPdf write(String text) {
    out.writeBytes(text.getBytes(StandardCharsets.ISO_8859_1));
    return this;
  }

  byte[] bytes() {
    return out.toByteArray();
  }

  /**
   * Ends the PDF with a cross-reference table.
   */
  byte[] withTable() {
    int start = out.size();
    write("xref\n0 1\n0000000000 65535 f \n");
    offsets.forEach((number, offset) -> write(number + " 1\n" + String.format("%010d 00000 n \n",
                                                                              offset)));
    return write("trailer\n<</Size 1000/Root 1 0 R>>\nstartxref\n" + start + "\n%%EOF\n").bytes();
  }

  /**
   * Ends the PDF with a cross-reference stream.
   *
   * @param type       the entry with the type of the stream, or an empty string
   * @param compressed the number of the object stream for each object in one, as its only object
   * @param rest       compressed data to append to the entries
   */
  byte[] withStream(String type,
                    Map<Integer, Integer> compressed,
                    byte[]... rest) {
    int start = out.size();
    var table = new ByteArrayOutputStream();
    for (int number = 0; number < 100; number++) {
      Integer container = compressed.get(number);
      int     offset    = container == null ?
                          offsets.getOrDefault(number,
                                               0) :
                          container;
      table.write(container != null ?
                  2 :
                  offset == 0 ?
                  0 :
                  1);
      table.writeBytes(java.nio.ByteBuffer.allocate(4)
                                          .putInt(offset)
                                          .array());
      table.write(0);
    }
    byte[][] parts = new byte[rest.length + 1][];
    parts[0] = table.toByteArray();
    System.arraycopy(rest,
                     0,
                     parts,
                     1,
                     rest.length);
    stream(99,
           type + "/Size 100/W[1 4 1]/Root 1 0 R" + FLATE,
           deflated(parts));
    return write("startxref\n" + start + "\n%%EOF\n").bytes();
  }
}
