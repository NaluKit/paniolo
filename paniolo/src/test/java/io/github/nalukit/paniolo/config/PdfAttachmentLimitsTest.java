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
package io.github.nalukit.paniolo.config;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PdfAttachmentLimitsTest {
  private static PdfAttachment file(String name,
                                    int size) {
    return PdfAttachment.of(name,
                            new byte[size],
                            "application/octet-stream");
  }

  private static String refused(List<PdfAttachment> attachments,
                                int maxBytes,
                                long maxTotalBytes) {
    return assertThrows(IllegalArgumentException.class,
                        () -> PdfAttachmentLimits.check(attachments,
                                                        maxBytes,
                                                        maxTotalBytes)).getMessage();
  }

  @Test
  void theLimitsAreInclusive() {
    var files = List.of(file("a.bin",
                             10),
                        file("b.bin",
                             6),
                        file("c.bin",
                             0));
    assertEquals(10,
                 files.get(0)
                      .size());
    assertDoesNotThrow(() -> PdfAttachmentLimits.check(files,
                                                       10,
                                                       16));
    assertEquals("Attachment a.bin is larger than 9 bytes",
                 refused(files,
                         9,
                         16));
    assertEquals("The attachments are larger than 15 bytes together",
                 refused(files,
                         10,
                         15));
  }

  @Test
  void theNumberIsLimited() {
    var file = file("a.bin",
                    1);
    assertDoesNotThrow(() -> PdfAttachmentLimits.check(Collections.nCopies(1_000,
                                                                           file)));
    assertEquals("There are 1001 attachments, more than 1000",
                 assertThrows(IllegalArgumentException.class,
                              () -> PdfAttachmentLimits.check(Collections.nCopies(1_001,
                                                                                  file))).getMessage());
  }
}
