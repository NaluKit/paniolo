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
package io.github.nalukit.paniolo.validation;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Identifies the file a {@link ValidationResult} belongs to by its content, so that a report can be
 * matched with its document later. For a PDF, it is the PDF file; {@link #xml()} identifies the XML in it
 * that was validated, because another reader may find other XML in the same PDF.
 *
 * <p>The digest protects against mixing up documents. It does not prove who wrote a report.
 *
 * @param sha256 SHA-256 of the file as 64 lower-case hexadecimal digits
 * @param size   size of the file in bytes
 * @param xml    the XML in a PDF that was validated, or null if the file is no PDF or no XML in it could
 *               be validated
 */
public record ValidatedDocument(String sha256, long size, ValidatedDocument xml) {
  private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

  /**
   * Checks the values.
   *
   * @throws NullPointerException     if the digest is null
   * @throws IllegalArgumentException if the digest is no SHA-256 in lower case, the size is negative, or
   *                                  the XML contains XML itself
   */
  public ValidatedDocument {
    Objects.requireNonNull(sha256,
                           "sha256");
    if (!SHA256.matcher(sha256)
               .matches()) {
      throw new IllegalArgumentException("sha256 must have 64 lower-case hexadecimal digits");
    }
    if (size < 0) {
      throw new IllegalArgumentException("size must not be negative");
    }
    if (xml != null && xml.xml() != null) {
      throw new IllegalArgumentException("xml must not contain another document");
    }
  }

  /**
   * A file without XML in it.
   *
   * @param sha256 SHA-256 of the file as 64 lower-case hexadecimal digits
   * @param size   size of the file in bytes
   */
  public ValidatedDocument(String sha256,
                           long size) {
    this(sha256,
         size,
         null);
  }

  /**
   * Identifies a file.
   *
   * @param content the file as bytes
   * @return digest and size of the file
   */
  public static ValidatedDocument of(byte[] content) {
    Objects.requireNonNull(content,
                           "content");
    try {
      return new ValidatedDocument(HexFormat.of()
                                            .formatHex(MessageDigest.getInstance("SHA-256")
                                                                    .digest(content)),
                                   content.length);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available",
                                      e);
    }
  }

  /**
   * Copy of this identification of a PDF that states the validated XML in it.
   *
   * @param xml the XML, or null
   * @return the copy
   */
  public ValidatedDocument withXml(ValidatedDocument xml) {
    return new ValidatedDocument(sha256,
                                 size,
                                 xml);
  }
}
