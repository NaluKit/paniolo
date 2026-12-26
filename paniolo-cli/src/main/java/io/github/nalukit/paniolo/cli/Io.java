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
package io.github.nalukit.paniolo.cli;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.PdfAttachment;
import io.github.nalukit.paniolo.config.PdfAttachmentLimits;
import io.github.nalukit.paniolo.xml.util.XmlDocuments;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Input and output of the commands: files, {@code -} for standard input and output.
 */
final class Io {
  /**
   * Path that stands for standard input or standard output.
   */
  static final String STANDARD_STREAM = "-";
  /**
   * System property with the largest file that is read, in bytes. The XML of a received document has a
   * limit of its own, {@link Paniolo#MAX_XML_BYTES}.
   */
  static final String MAX_FILE_BYTES = "paniolo.cli.maxFileBytes";
  /**
   * Default of {@link #MAX_FILE_BYTES}: 512 MiB.
   */
  static final int    DEFAULT_MAX_FILE_BYTES = 512 * 1024 * 1024;
  /**
   * The first bytes of a document, which tell its type; a PDF header may follow up to 1024 bytes.
   */
  private static final int START = 1024;
  /**
   * The largest limit; an array cannot have {@link Integer#MAX_VALUE} elements.
   */
  private static final int LARGEST = Integer.MAX_VALUE - 16;

  private final InputStream in;
  private final PrintStream out;

  Io(InputStream in,
     PrintStream out) {
    this.in  = in;
    this.out = out;
  }

  /**
   * Returns true if the content looks like JSON, i.e. starts with an object after white space and
   * an optional byte order mark.
   */
  static boolean isJson(byte[] content) {
    for (int i = 0; i < content.length; i++) {
      int b = content[i] & 0xFF;
      if (i < 3 && (b == 0xEF || b == 0xBB || b == 0xBF)) {
        continue;
      }
      if (!Character.isWhitespace(b)) {
        return b == '{';
      }
    }
    return false;
  }

  static boolean isStandardStream(Path path) {
    return STANDARD_STREAM.equals(path.toString());
  }

  private static String mimeType(Path file) {
    try {
      String probed = Files.probeContentType(file);
      if (probed != null) {
        return probed;
      }
    } catch (IOException e) {
      // fall back to the file extension
    }
    String name = file.getFileName()
                      .toString()
                      .toLowerCase(Locale.ROOT);
    if (name.endsWith(".pdf")) {
      return "application/pdf";
    }
    if (name.endsWith(".xml")) {
      return "text/xml";
    }
    if (name.endsWith(".csv")) {
      return "text/csv";
    }
    if (name.endsWith(".txt")) {
      return "text/plain";
    }
    if (name.endsWith(".png")) {
      return "image/png";
    }
    if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
      return "image/jpeg";
    }
    if (name.endsWith(".xlsx")) {
      return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    }
    return "application/octet-stream";
  }

  private static int maxFileBytes() {
    return Math.min(XmlDocuments.positiveProperty(MAX_FILE_BYTES,
                                                  DEFAULT_MAX_FILE_BYTES),
                    LARGEST);
  }

  /**
   * Reads a file of the user, such as a logo, a font, or an attachment, or standard input for
   * {@code -}. At most one byte beyond {@link #MAX_FILE_BYTES} is read.
   *
   * @throws IllegalArgumentException if the file is larger
   */
  byte[] read(Path path) {
    return read(path,
                false,
                fileLimit(path));
  }

  /**
   * Reads a received document, or standard input for {@code -}. Of XML, at most one byte more than
   * {@link Paniolo#maxXmlBytes()} is read, so that Paniolo reports the limit like for the whole
   * document; use {@link #checkXmlSize} where Paniolo does not parse the content. PDF and JSON are read
   * like by {@link #read(Path)}.
   *
   * @throws IllegalArgumentException if a PDF or JSON file is larger than {@link #MAX_FILE_BYTES}
   */
  byte[] readDocument(Path path) {
    return read(path,
                true,
                fileLimit(path));
  }

  /**
   * Reads a text file in UTF-8; {@code -} is no standard input here. The limit is that of
   * {@link #read(Path)}.
   *
   * @throws IOException              if the file cannot be read or is not UTF-8
   * @throws IllegalArgumentException if the file is larger than {@link #MAX_FILE_BYTES}
   */
  static String readText(Path path)
      throws IOException {
    try (InputStream input = Files.newInputStream(path)) {
      return StandardCharsets.UTF_8.newDecoder()
                                   .decode(ByteBuffer.wrap(read(input,
                                                                false,
                                                                fileLimit(path))))
                                   .toString();
    }
  }

  /**
   * Refuses XML of {@link #readDocument(Path)} that was not read completely.
   *
   * @throws IllegalArgumentException if the XML is larger than {@link Paniolo#maxXmlBytes()}
   */
  static void checkXmlSize(Path path,
                           byte[] content) {
    if (isXml(content) && content.length > Paniolo.maxXmlBytes()) {
      throw new IllegalArgumentException(path + " is larger than " + Paniolo.maxXmlBytes() + " bytes (system property " + Paniolo.MAX_XML_BYTES + ")");
    }
  }

  /**
   * Everything that is neither PDF nor JSON is read as XML.
   */
  private static boolean isXml(byte[] content) {
    return !Paniolo.isPdf(content) && !isJson(content);
  }

  private byte[] read(Path path,
                      boolean document,
                      Limit limit) {
    try {
      if (isStandardStream(path)) {
        return read(in,
                    document,
                    limit);
      }
      try (InputStream input = Files.newInputStream(path)) {
        return read(input,
                    document,
                    limit);
      }
    } catch (NoSuchFileException e) {
      throw new UncheckedIOException("File not found: " + path,
                                     e);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + path + ": " + e.getMessage(),
                                     e);
    }
  }

  private static byte[] read(InputStream input,
                             boolean document,
                             Limit limit)
      throws IOException {
    byte[] start = input.readNBytes(START);
    if (start.length < START) {
      return limit.checked(start);
    }
    if (document && isXml(start)) {
      return append(start,
                    input,
                    Math.min(Paniolo.maxXmlBytes(),
                             LARGEST));
    }
    return limit.checked(append(start,
                                input,
                                limit.bytes()));
  }

  /**
   * Reads on until the content has one byte more than the limit.
   */
  private static byte[] append(byte[] start,
                               InputStream input,
                               int limit)
      throws IOException {
    byte[] rest = input.readNBytes(Math.max(0,
                                            limit + 1 - start.length));
    byte[] content = Arrays.copyOf(start,
                                   start.length + rest.length);
    System.arraycopy(rest,
                     0,
                     content,
                     start.length,
                     rest.length);
    return content;
  }

  private static Limit fileLimit(Path path) {
    int bytes = maxFileBytes();
    return new Limit(bytes,
                     path + " is larger than " + bytes + " bytes (system property " + MAX_FILE_BYTES + ")");
  }

  /**
   * Whether a write to standard output has failed, which a {@link PrintStream} does not throw.
   */
  boolean hasFailed() {
    return out.checkError();
  }

  /**
   * Writes to a file, or to standard output for {@code null} and {@code -}.
   */
  void write(Path path,
             byte[] content) {
    try {
      if (path == null || isStandardStream(path)) {
        out.write(content);
        out.flush();
        return;
      }
      Path parent = path.toAbsolutePath()
                        .getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
      Files.write(path,
                  content);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + path + ": " + e.getMessage(),
                                     e);
    }
  }

  /**
   * Chooses the file name of every attachment in a directory before anything is written: names
   * that repeat, ignoring case and Unicode normalization (see {@link #collisionKey}), get a
   * numeric suffix before the extension. An existing target is refused, a symbolic link always, a regular file unless {@code overwrite} is set.
   */
  List<String> extractionNames(Path directory,
                               List<String> names,
                               boolean overwrite) {
    var used   = new java.util.HashSet<String>();
    var result = new ArrayList<String>();
    for (String name : names) {
      String candidate = name;
      int    dot       = name.lastIndexOf('.');
      String stem      = dot > 0 ?
                         name.substring(0,
                                        dot) :
                         name;
      String extension = dot > 0 ?
                         name.substring(dot) :
                         "";
      for (int count = 2; !used.add(collisionKey(candidate)); count++) {
        candidate = stem + "-" + count + extension;
      }
      Path target = directory.resolve(candidate);
      if (!directory.equals(target.getParent())) {
        throw new UncheckedIOException("Refusing to write outside " + directory + ": " + name,
                                       new IOException("path"));
      }
      if (Files.isSymbolicLink(target)) {
        throw new UncheckedIOException("Refusing to write " + target + ": it is a symbolic link",
                                       new IOException("symbolic link"));
      }
      if (Files.exists(target,
                       java.nio.file.LinkOption.NOFOLLOW_LINKS) && !(overwrite && Files.isRegularFile(target,
                                                                                                        java.nio.file.LinkOption.NOFOLLOW_LINKS))) {
        throw new UncheckedIOException(target + " exists already; use --overwrite to replace a regular file",
                                       new IOException("exists"));
      }
      result.add(candidate);
    }
    return result;
  }

  /**
   * Names that a file system may treat as the same file. The key is deliberately coarse, so two names
   * of one key never share a file on any system: compatibility decomposition (\u00e9 as one or two
   * characters, ligatures, full-width letters) and full case folding, which upper-cases first so that
   * multi-character and final forms agree ({@code \u00df} and {@code ss}, {@code \u03c2} and
   * {@code \u03c3}). Applied everywhere, so the result does not depend on the machine.
   */
  static String collisionKey(String name) {
    var form = java.text.Normalizer.Form.NFKD;
    return java.text.Normalizer.normalize(java.text.Normalizer.normalize(name,
                                                                         form)
                                                              .toUpperCase(java.util.Locale.ROOT)
                                                              .toLowerCase(java.util.Locale.ROOT),
                                          form);
  }

  /**
   * Writes a file that must not follow a symbolic link and, without {@code overwrite}, must not
   * exist.
   */
  void writeFile(Path path,
                 byte[] content,
                 boolean overwrite) {
    try {
      Files.createDirectories(path.toAbsolutePath()
                                  .getParent());
      if (overwrite) {
        Files.write(path,
                    content,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
                    java.nio.file.StandardOpenOption.WRITE,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS);
      } else {
        Files.write(path,
                    content,
                    java.nio.file.StandardOpenOption.CREATE_NEW,
                    java.nio.file.StandardOpenOption.WRITE);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + path + ": " + e.getMessage(),
                                     e);
    }
  }

  /**
   * Writes text as UTF-8, followed by a line break if it does not end with one.
   */
  void write(Path path,
             String text) {
    write(path,
          (text.endsWith("\n") ?
           text :
           text + "\n").getBytes(StandardCharsets.UTF_8));
  }

  /**
   * Writes JSON like {@link #write(Path, String)}.
   */
  void writeJson(Path path,
                 String json) {
    write(path,
          Printable.json(json));
  }

  /**
   * Reads files to embed into a PDF; the MIME type is guessed from the file name. If there are too many, none is
   * read. Otherwise, reading ends at the first byte beyond a limit, see {@link PdfAttachmentLimits}.
   *
   * @throws IllegalArgumentException if the files exceed a limit
   */
  List<PdfAttachment> attachments(List<Path> files) {
    PdfAttachmentLimits.checkCount(files.size());
    return attachments(files,
                       PdfAttachmentLimits.MAX_BYTES,
                       PdfAttachmentLimits.MAX_TOTAL_BYTES);
  }

  List<PdfAttachment> attachments(List<Path> files,
                                  int maxBytes,
                                  long maxTotalBytes) {
    var  attachments = new ArrayList<PdfAttachment>();
    long left        = maxTotalBytes;
    for (Path file : files) {
      var limit = fileLimit(file).or(maxBytes,
                                     file + " is larger than " + maxBytes + " bytes, the most for an attachment")
                                 .or(left,
                                     "The attachments are larger than " + maxTotalBytes + " bytes together");
      byte[] content = read(file,
                            false,
                            limit);
      left -= content.length;
      attachments.add(PdfAttachment.of(file.getFileName()
                                           .toString(),
                                       content,
                                       mimeType(file)));
    }
    return attachments;
  }

  /**
   * Most bytes of a file, inclusive, and what is said about a larger one.
   */
  private record Limit(int bytes, String exceeded) {
    /**
     * The smaller one of two limits.
     */
    Limit or(long otherBytes,
             String otherExceeded) {
      return otherBytes < bytes ?
             new Limit((int) otherBytes,
                       otherExceeded) :
             this;
    }

    byte[] checked(byte[] content) {
      if (content.length > bytes) {
        throw new IllegalArgumentException(exceeded);
      }
      return content;
    }
  }
}
