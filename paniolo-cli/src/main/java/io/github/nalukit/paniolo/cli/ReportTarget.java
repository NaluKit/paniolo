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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemLoopException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.List;
import java.util.UUID;

/**
 * The file for a report that a command writes next to its result. The report gets a file of its own: neither the
 * result nor a file that the command reads. Files are compared, not paths, because a path may lead to the same
 * file by a symbolic link, a hard link, or another spelling.
 *
 * <p>Both contents are written completely to new files first, which then take the place of the targets. A write
 * that fails therefore leaves the targets as they are, and nothing is written through a link that was created
 * after the check.
 */
final class ReportTarget {
  private static final int MAX_LINKS = 40;

  private final Path       report;
  private final Path       result;
  private final List<Path> inputs;

  private ReportTarget(Path report,
                       Path result,
                       List<Path> inputs) {
    this.report = report;
    this.result = result;
    this.inputs = inputs;
  }

  /**
   * Checks the targets before the command reads anything.
   *
   * @param report the file for the report
   * @param result the file for the result; null or {@code -} for standard output
   * @param inputs the files that the command reads; {@code -} for standard input
   * @throws IllegalArgumentException if the report has no file of its own
   */
  static ReportTarget of(Path report,
                         Path result,
                         List<Path> inputs) {
    if (Io.isStandardStream(report)) {
      throw new IllegalArgumentException("--report needs a file");
    }
    var target = new ReportTarget(report,
                                  result == null || Io.isStandardStream(result) ?
                                  null :
                                  result,
                                  List.copyOf(inputs));
    target.check();
    return target;
  }

  /**
   * Writes both; if this returns, each content is at its target.
   */
  void write(Io io,
             String reportContent,
             byte[] resultContent) {
    byte[] text = (reportContent.endsWith("\n") ?
                   reportContent :
                   reportContent + "\n").getBytes(StandardCharsets.UTF_8);
    // A device or a pipe cannot be replaced.
    boolean replaced   = result != null && !isSpecial(result);
    Path    reportFile = null;
    Path    resultFile = null;
    Path    current    = report;
    try {
      Path reportPlace = place(report);
      reportFile = writeNextTo(reportPlace,
                               text);
      Path resultPlace = null;
      if (replaced) {
        current     = result;
        resultPlace = place(result);
        resultFile  = writeNextTo(resultPlace,
                                  resultContent);
      }
      // The files may have changed since the first check, e.g. while a large invoice was validated.
      check();
      current = report;
      move(reportFile,
           reportPlace);
      if (replaced) {
        current = result;
        move(resultFile,
             resultPlace);
        if (Files.isSameFile(reportPlace,
                             resultPlace)) {
          throw new IOException("it is the file of --report as well");
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + current + ": " + e.getMessage(),
                                     e);
    } finally {
      delete(reportFile);
      delete(resultFile);
    }
    if (!replaced) {
      io.write(result,
               resultContent);
    }
  }

  private void check() {
    if (Files.exists(report) && !Files.isRegularFile(report)) {
      throw new IllegalArgumentException("--report needs a file");
    }
    if (result == null ?
        isStream("/dev/stdout") :
        isSame(report,
               result)) {
      throw new IllegalArgumentException("--report and --output need different files");
    }
    for (Path input : inputs) {
      if (Io.isStandardStream(input) ?
          isStream("/dev/stdin") :
          isSame(report,
                 input)) {
        throw new IllegalArgumentException("--report must not replace a file that is read");
      }
    }
  }

  /**
   * Whether a standard stream is redirected to or from the report file. The device of such a path may differ from
   * that of the file, so the file is recognized by its other attributes. Without such a path, e.g. on Windows,
   * it cannot be told.
   */
  private boolean isStream(String device) {
    Path stream = Path.of(device);
    if (!Files.isRegularFile(stream) || !Files.exists(report)) {
      return false;
    }
    try {
      String attributes = "unix:ino,size,lastModifiedTime";
      return Files.readAttributes(stream,
                                  attributes)
                  .equals(Files.readAttributes(report,
                                               attributes));
    } catch (IOException | UnsupportedOperationException e) {
      return false;
    }
  }

  /**
   * Whether two paths lead to the same file, or would do so if they were written.
   */
  private static boolean isSame(Path one,
                                Path other) {
    try {
      // where they are written, which exists also for a path such as missing/../file
      Path    first  = place(one);
      Path    second = place(other);
      boolean exists = Files.exists(first);
      if (exists != Files.exists(second)) {
        return false;
      }
      // A file system may ignore the case, which cannot be told before the files exist.
      return exists ?
             Files.isSameFile(first,
                              second) :
             Io.collisionKey(first.toString())
               .equals(Io.collisionKey(second.toString()));
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot compare " + one + " and " + other + ": " + e.getMessage(),
                                     e);
    }
  }

  /**
   * The path without symbolic links, also if the file does not exist yet.
   */
  private static Path place(Path path)
      throws IOException {
    Path place = path.toAbsolutePath();
    for (int links = 0; Files.isSymbolicLink(place); links++) {
      if (links == MAX_LINKS) {
        throw new FileSystemLoopException(path.toString());
      }
      place = place.resolveSibling(Files.readSymbolicLink(place));
    }
    if (Files.exists(place)) {
      return place.toRealPath();
    }
    Path parent = place.getParent();
    return parent == null ?
           place :
           place(parent).resolve(place.getFileName())
                        .normalize();
  }

  private static boolean isSpecial(Path path) {
    return Files.exists(path) && !Files.isRegularFile(path) && !Files.isDirectory(path) || path.toAbsolutePath()
                                                                                               .startsWith("/dev");
  }

  /**
   * Writes a new file in the directory of the target, with the permissions of the file that it replaces.
   */
  private static Path writeNextTo(Path target,
                                  byte[] content)
      throws IOException {
    if (Files.isDirectory(target)) {
      throw new IOException("it is a directory");
    }
    if (Files.exists(target) && !Files.isWritable(target)) {
      throw new IOException("it is read-only");
    }
    Files.createDirectories(target.getParent());
    Path file = target.resolveSibling(".paniolo-" + UUID.randomUUID() + ".tmp");
    try {
      Files.write(file,
                  content,
                  StandardOpenOption.CREATE_NEW,
                  StandardOpenOption.WRITE);
      var permissions = Files.getFileAttributeView(target,
                                                   PosixFileAttributeView.class,
                                                   LinkOption.NOFOLLOW_LINKS);
      if (permissions != null && Files.exists(target)) {
        Files.setPosixFilePermissions(file,
                                      permissions.readAttributes()
                                                 .permissions());
      }
      return file;
    } catch (IOException e) {
      delete(file);
      throw e;
    }
  }

  private static void move(Path file,
                           Path target)
      throws IOException {
    Files.move(file,
               target,
               StandardCopyOption.ATOMIC_MOVE,
               StandardCopyOption.REPLACE_EXISTING);
  }

  /**
   * Removes a file that did not get to its target.
   */
  private static void delete(Path file) {
    try {
      if (file != null) {
        Files.deleteIfExists(file);
      }
    } catch (IOException e) {
      // the error that kept it from its target is reported
    }
  }
}
