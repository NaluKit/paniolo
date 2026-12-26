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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What becomes of the report and the result if something changes or fails while they are written.
 */
class ReportTargetTest {
  private static final byte[] PDF = "new pdf".getBytes(StandardCharsets.UTF_8);

  @TempDir
  Path dir;

  private Path input;
  private Path report;
  private Path result;

  @BeforeEach
  void files()
      throws IOException {
    input  = Files.writeString(dir.resolve("input.xml"),
                               "input");
    report = Files.writeString(dir.resolve("report.xml"),
                               "old report");
    result = Files.writeString(dir.resolve("result.pdf"),
                               "old pdf");
  }

  private ReportTarget target(Path result) {
    return ReportTarget.of(report,
                           result,
                           List.of(input));
  }

  private static Io io(OutputStream out) {
    return new Io(InputStream.nullInputStream(),
                  new PrintStream(out,
                                  true));
  }

  private static Io io() {
    return io(OutputStream.nullOutputStream());
  }

  private void assertContents(String reportContent,
                              String resultContent)
      throws IOException {
    assertEquals(reportContent,
                 Files.readString(report));
    assertEquals(resultContent,
                 Files.readString(result));
    assertEquals("input",
                 Files.readString(input));
    try (var files = Files.list(dir)) {
      assertTrue(files.noneMatch(file -> file.toString()
                                             .endsWith(".tmp")));
    }
  }

  private static String permissions(Path file)
      throws IOException {
    return PosixFilePermissions.toString(Files.getPosixFilePermissions(file));
  }

  /**
   * The prepared files are only for the owner, whatever the permissions of the target are, which stay.
   */
  @Test
  @DisabledOnOs(OS.WINDOWS)
  void nobodyElseReadsThePreparedFiles()
      throws IOException {
    String usual = permissions(input);
    for (String existing : new String[] { "rw-------",
                                          "rw-r-----",
                                          "rw-r--r--",
                                          null }) {
      for (Path file : List.of(report,
                               result)) {
        if (existing == null) {
          Files.delete(file);
        } else {
          Files.setPosixFilePermissions(file,
                                        PosixFilePermissions.fromString(existing));
        }
      }
      var prepared = new ArrayList<String>();
      target(result).write(io(),
                           "new report",
                           PDF,
                           file -> {
                             // the report is prepared before the result takes its place
                             try (var files = Files.list(dir)) {
                               for (Path one : files.filter(path -> path.toString()
                                                                        .endsWith(".tmp"))
                                                    .toList()) {
                                 prepared.add(permissions(one));
                               }
                             }
                             ReportTarget.replace(file);
                           });
      assertEquals(List.of("rw-------",
                           "rw-------",
                           "rw-------"),
                   prepared);
      assertContents("new report\n",
                     "new pdf");
      assertEquals(existing == null ?
                   "rw-------" :
                   existing,
                   permissions(report));
      assertEquals(existing == null ?
                   usual :
                   existing,
                   permissions(result));
    }
  }

  @Test
  void aFailureBeforeTheResultLeavesBoth()
      throws IOException {
    var failed = assertThrows(UncheckedIOException.class,
                              () -> target(result).write(io(),
                                                         "new report",
                                                         PDF,
                                                         file -> {
                                                           throw new IOException("no space");
                                                         }));
    assertEquals("Cannot write " + result + ": no space",
                 failed.getMessage());
    assertContents("old report",
                   "old pdf");
  }

  /**
   * The state that the class documents: the new result, the old report, and an error that names both.
   */
  @Test
  void aFailureOfTheReportLeavesTheNewResult()
      throws IOException {
    var failed = assertThrows(UncheckedIOException.class,
                              () -> target(result).write(io(),
                                                         "new report",
                                                         PDF,
                                                         file -> {
                                                           if (file.place()
                                                                   .endsWith("report.xml")) {
                                                             throw new IOException("no space");
                                                           }
                                                           ReportTarget.replace(file);
                                                         }));
    assertEquals("Cannot write " + report + ": no space; the PDF was written",
                 failed.getMessage());
    assertContents("old report",
                   "new pdf");
  }

  @Test
  void theReportFollowsStandardOutput()
      throws IOException {
    var out = new ByteArrayOutputStream();
    target(null).write(io(out),
                       "new report",
                       PDF);
    assertEquals("new pdf",
                 out.toString(StandardCharsets.UTF_8));
    assertContents("new report\n",
                   "old pdf");

    Files.writeString(report,
                      "old report");
    // A closed pipe: the command line reports it with exit code 3.
    target(null).write(io(new OutputStream() {
                         @Override
                         public void write(int b)
                             throws IOException {
                           throw new IOException("closed");
                         }
                       }),
                       "new report",
                       PDF);
    assertContents("old report",
                   "old pdf");
  }

  /**
   * Between the first check and the end, a path is made to lead to another file.
   */
  @Test
  @DisabledOnOs(OS.WINDOWS)
  void aTargetThatLeadsElsewhereIsNotWritten()
      throws IOException {
    // a link instead of a file
    Path other  = Files.writeString(dir.resolve("other.xml"),
                                    "other");
    var  target = target(result);
    Files.delete(report);
    Files.createSymbolicLink(report,
                             other);
    assertThrows(UncheckedIOException.class,
                 () -> target.write(io(),
                                    "new report",
                                    PDF));
    assertContents("other",
                   "old pdf");

    // a directory of the path
    Path one    = Files.createDirectories(dir.resolve("one"));
    Path two    = Files.createDirectories(dir.resolve("two"));
    Path folder = Files.createSymbolicLink(dir.resolve("folder"),
                                           one);
    var  moved  = ReportTarget.of(folder.resolve("report.xml"),
                                  result,
                                  List.of(input));
    Files.delete(folder);
    Files.createSymbolicLink(folder,
                             two);
    assertThrows(UncheckedIOException.class,
                 () -> moved.write(io(),
                                   "new report",
                                   PDF));
    for (Path directory : List.of(one,
                                  two)) {
      try (var files = Files.list(directory)) {
        assertEquals(0,
                     files.count());
      }
    }
    assertContents("other",
                   "old pdf");

    // the input under the name of the report
    Files.delete(report);
    var linked = target(result);
    Files.createLink(report,
                     input);
    assertThrows(IllegalArgumentException.class,
                 () -> linked.write(io(),
                                    "new report",
                                    PDF));
    assertContents("input",
                   "old pdf");

    // while the result is written to standard output
    Files.delete(report);
    var late = target(null);
    var failed = assertThrows(UncheckedIOException.class,
                              () -> late.write(io(new OutputStream() {
                                                 @Override
                                                 public void write(int b) {}

                                                 @Override
                                                 public void write(byte[] content,
                                                                   int offset,
                                                                   int length)
                                                     throws IOException {
                                                   Files.createLink(report,
                                                                    input);
                                                 }
                                               }),
                                               "new report",
                                               PDF));
    assertEquals("Cannot write " + report + ": --report must not replace a file that is read; the PDF was written",
                 failed.getMessage());
    assertContents("input",
                   "old pdf");
  }
}
