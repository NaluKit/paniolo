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

import java.util.List;
import java.util.Objects;

/**
 * How many further files are embedded into a PDF at once, and how large they may be. The same limits apply when
 * the attachments of a PDF are read. The files that the PDF has before do not count for embedding, those inside
 * the invoice XML (BG-24) count for the size of the XML instead.
 */
public final class PdfAttachmentLimits {
  /**
   * Most attachments, inclusive.
   */
  public static final int  MAX_COUNT       = 1_000;
  /**
   * Most bytes of one attachment, inclusive: 100 MiB.
   */
  public static final int  MAX_BYTES       = 100 * 1024 * 1024;
  /**
   * Most bytes of all attachments together, inclusive: 256 MiB.
   */
  public static final long MAX_TOTAL_BYTES = 256L * 1024 * 1024;

  private PdfAttachmentLimits() {
  }

  /**
   * Refuses attachments beyond the limits.
   *
   * @param attachments the files to embed; must not be null
   * @throws IllegalArgumentException if they are too many, or if one of them or all together are too large; the
   *                                  message names the limit
   */
  public static void check(List<PdfAttachment> attachments) {
    checkCount(Objects.requireNonNull(attachments,
                                      "attachments")
                      .size());
    check(attachments,
          MAX_BYTES,
          MAX_TOTAL_BYTES);
  }

  /**
   * Refuses too many attachments, before they are read.
   *
   * @param count the number of files to embed
   * @throws IllegalArgumentException if they are too many; the message names the limit
   */
  public static void checkCount(int count) {
    if (count > MAX_COUNT) {
      throw new IllegalArgumentException("There are " + count + " attachments, more than " + MAX_COUNT);
    }
  }

  static void check(List<PdfAttachment> attachments,
                    int maxBytes,
                    long maxTotalBytes) {
    long total = 0;
    for (var attachment : attachments) {
      if (attachment.size() > maxBytes) {
        throw new IllegalArgumentException("Attachment " + attachment.fileName() + " is larger than " + maxBytes + " bytes");
      }
      total += attachment.size();
      if (total > maxTotalBytes) {
        throw new IllegalArgumentException("The attachments are larger than " + maxTotalBytes + " bytes together");
      }
    }
  }
}
