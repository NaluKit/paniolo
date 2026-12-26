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
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemLoopException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The file for a report that a command writes next to its result. The report gets a file of its own: neither the
 * result nor a file that the command reads. Files are compared, not paths, because a path may lead to the same
 * file by a symbolic link, a hard link, or another spelling.
 *
 * <p>Both contents are written completely to new files first, which only the owner can read. The result takes its
 * place first, or is written to standard output, and the report follows:
 *
 * <ul>
 *   <li>If anything fails before, both targets stay as they are.</li>
 *   <li>If the result cannot be written, the report stays as it is.</li>
 *   <li>If the report cannot take its place after that, the result is at its target and the report stays as it
 *       is; the error says so.</li>
 * </ul>
 *
 * <p>Where the paths lead is found out once. If they lead elsewhere when the files take their places, nothing
 * more is written. Java cannot make this check and the replacement one step.
 *
 * <p>A file that is replaced passes on its permissions, a new report is only for the owner, and a new result has
 * the usual permissions of new files. On a file system without POSIX permissions, the files have those that the
 * directory gives them.
 */
final class ReportTarget {
  private static final int                      MAX_LINKS  = 40;
  private static final Set<PosixFilePermission> OWNER_ONLY = Set.of(PosixFilePermission.OWNER_READ,
                                                                    PosixFilePermission.OWNER_WRITE);
  private static final Set<PosixFilePermission> GROUP      = Set.of(PosixFilePermission.GROUP_READ,
                                                                    PosixFilePermission.GROUP_WRITE,
                                                                    PosixFilePermission.GROUP_EXECUTE);

  private final Path       report;
  private final Path       reportPlace;
  private final Path       result;
  private final Path       resultPlace;
  private final List<Path> inputs;

  private ReportTarget(Path report,
                       Path result,
                       List<Path> inputs)
      throws IOException {
    this.report      = report;
    this.reportPlace = place(report);
    this.result      = result;
    // null for standard output, a device, or a pipe, which cannot be replaced
    this.resultPlace = result == null || isSpecial(result) ?
                       null :
                       place(result);
    this.inputs      = inputs;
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
    try {
      var target = new ReportTarget(report,
                                    result == null || Io.isStandardStream(result) ?
                                    null :
                                    result,
                                    List.copyOf(inputs));
      target.check();
      return target;
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + report + ": " + e.getMessage(),
                                     e);
    }
  }

  /**
   * Writes both. If this returns, each content is at its target, unless standard output has failed, which the
   * command line reports at the end.
   */
  void write(Io io,
             String reportContent,
             byte[] resultContent) {
    write(io,
          reportContent,
          resultContent,
          ReportTarget::replace);
  }

  /**
   * @param replacement puts a prepared file in its place; tests look at the file before, or let it fail
   */
  void write(Io io,
             String reportContent,
             byte[] resultContent,
             Replacement replacement) {
    byte[] text = (reportContent.endsWith("\n") ?
                   reportContent :
                   reportContent + "\n").getBytes(StandardCharsets.UTF_8);
    Prepared preparedReport = null;
    Prepared preparedResult = null;
    Path     current        = report;
    String   state          = "";
    try {
      preparedReport = prepare(reportPlace,
                               text,
                               true);
      if (resultPlace != null) {
        current        = result;
        preparedResult = prepare(resultPlace,
                                 resultContent,
                                 false);
        // The files may have changed since the first check, e.g. while a large invoice was validated.
        check();
        replacement.replace(preparedResult);
      } else {
        check();
        io.write(result,
                 resultContent);
        if (result == null && io.hasFailed()) {
          return;
        }
      }
      current = report;
      state   = "; the PDF was written";
      check();
      replacement.replace(preparedReport);
    } catch (IOException | IllegalArgumentException e) {
      if (e instanceof IllegalArgumentException refused && state.isEmpty()) {
        throw refused;
      }
      throw new UncheckedIOException("Cannot write " + current + ": " + e.getMessage() + state,
                                     e instanceof IOException failed ?
                                     failed :
                                     new IOException(e));
    } finally {
      delete(preparedReport);
      delete(preparedResult);
    }
  }

  /**
   * Refuses targets that are not files of their own or that lead elsewhere than at first.
   */
  private void check()
      throws IOException {
    if (!place(report).equals(reportPlace) || resultPlace != null && !place(result).equals(resultPlace)) {
      throw new IOException("the path leads to another file than before");
    }
    if (Files.exists(reportPlace) && !Files.isRegularFile(reportPlace)) {
      throw new IllegalArgumentException("--report needs a file");
    }
    if (result == null ?
        isStream("/dev/stdout") :
        isSame(reportPlace,
               resultPlace == null ?
               result :
               resultPlace)) {
      throw new IllegalArgumentException("--report and --output need different files");
    }
    for (Path input : inputs) {
      if (Io.isStandardStream(input) ?
          isStream("/dev/stdin") :
          isSame(reportPlace,
                 place(input))) {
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
    if (!Files.isRegularFile(stream) || !Files.exists(reportPlace)) {
      return false;
    }
    try {
      String attributes = "unix:ino,size,lastModifiedTime";
      return Files.readAttributes(stream,
                                  attributes)
                  .equals(Files.readAttributes(reportPlace,
                                               attributes));
    } catch (IOException | UnsupportedOperationException e) {
      return false;
    }
  }

  /**
   * Whether two places, see {@link #place(Path)}, are the same file, or would be if they were written.
   */
  private static boolean isSame(Path one,
                                Path other)
      throws IOException {
    boolean exists = Files.exists(one);
    if (exists != Files.exists(other)) {
      return false;
    }
    // A file system may ignore the case, which cannot be told before the files exist.
    return exists ?
           Files.isSameFile(one,
                            other) :
           Io.collisionKey(one.toString())
             .equals(Io.collisionKey(other.toString()));
  }

  /**
   * The path without symbolic links and {@code ..}, also if the file does not exist yet.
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
   * Writes a new file in the directory of the target, which nobody else can read from the start.
   */
  private static Prepared prepare(Path place,
                                  byte[] content,
                                  boolean confidential)
      throws IOException {
    if (Files.isDirectory(place)) {
      throw new IOException("it is a directory");
    }
    if (Files.exists(place) && !Files.isWritable(place)) {
      throw new IOException("it is read-only");
    }
    Files.createDirectories(place.getParent());
    boolean posix = Files.getFileStore(place.getParent())
                         .supportsFileAttributeView(PosixFileAttributeView.class);
    var permissions = posix && !confidential && !Files.exists(place) ?
                      usualPermissions(place) :
                      OWNER_ONLY;
    Path file = temporary(place);
    try {
      try (var channel = Files.newByteChannel(file,
                                              Set.of(StandardOpenOption.CREATE_NEW,
                                                     StandardOpenOption.WRITE),
                                              posix ?
                                              new FileAttribute<?>[] { PosixFilePermissions.asFileAttribute(OWNER_ONLY) } :
                                              new FileAttribute<?>[0]);
           var output = Channels.newOutputStream(channel)) {
        output.write(content);
      }
      return new Prepared(file,
                          place,
                          posix ?
                          permissions :
                          null);
    } catch (IOException e) {
      Files.deleteIfExists(file);
      throw e;
    }
  }

  /**
   * The permissions of a new file in this directory. They are read from an empty file of its own: the file for the
   * content must not have them, because whoever opens it before they are taken away could read it later.
   */
  private static Set<PosixFilePermission> usualPermissions(Path place)
      throws IOException {
    Path file = Files.createFile(temporary(place));
    try {
      return Files.getPosixFilePermissions(file);
    } finally {
      Files.deleteIfExists(file);
    }
  }

  private static Path temporary(Path place) {
    return place.resolveSibling(".paniolo-" + UUID.randomUUID() + ".tmp");
  }

  /**
   * Puts a prepared file in its place, with the permissions of the file that it replaces.
   */
  static void replace(Prepared prepared)
      throws IOException {
    if (prepared.permissions() != null) {
      Files.setPosixFilePermissions(prepared.file(),
                                    Files.exists(prepared.place()) ?
                                    permissionsOf(prepared.place(),
                                                  prepared.file()) :
                                    prepared.permissions());
    }
    Files.move(prepared.file(),
               prepared.place(),
               StandardCopyOption.ATOMIC_MOVE,
               StandardCopyOption.REPLACE_EXISTING);
  }

  /**
   * The permissions of a file for the one that replaces it. Those of the group only count for the same group.
   */
  private static Set<PosixFilePermission> permissionsOf(Path replaced,
                                                        Path file)
      throws IOException {
    var attributes  = Files.readAttributes(replaced,
                                           PosixFileAttributes.class);
    var permissions = EnumSet.copyOf(attributes.permissions());
    var view        = Files.getFileAttributeView(file,
                                                 PosixFileAttributeView.class);
    if (!view.readAttributes()
             .group()
             .equals(attributes.group())) {
      try {
        view.setGroup(attributes.group());
      } catch (IOException e) {
        permissions.removeAll(GROUP);
      }
    }
    return permissions;
  }

  /**
   * Removes a file that did not get to its place.
   */
  private static void delete(Prepared prepared) {
    try {
      if (prepared != null) {
        Files.deleteIfExists(prepared.file());
      }
    } catch (IOException e) {
      // the error that kept it from its place is reported
    }
  }

  /**
   * Puts a prepared file in its place.
   */
  @FunctionalInterface
  interface Replacement {
    void replace(Prepared prepared)
        throws IOException;
  }

  /**
   * A file with the complete content next to its place.
   *
   * @param permissions the permissions if the place is new; null without POSIX permissions
   */
  record Prepared(Path file, Path place, Set<PosixFilePermission> permissions) {}
}
