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
package io.github.nalukit.paniolo;

import io.github.nalukit.paniolo.config.InvoiceSyntax;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static io.github.nalukit.paniolo.LimitSamples.PANIOLO;
import static io.github.nalukit.paniolo.LimitSamples.inTime;
import static io.github.nalukit.paniolo.LimitSamples.rejectedInTime;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Documents with a DOCTYPE are rejected: no entity is expanded and no other file is read.
 */
class EntityLimitsTest {
  private static final String CII = LimitSamples.invoice(InvoiceSyntax.CII);

  /**
   * Control: the unchanged document is valid. It also compiles the rules before time is measured.
   */
  @BeforeAll
  static void theUnchangedDocumentIsValid() {
    assertTrue(PANIOLO.validate(CII)
                      .isValid());
    PANIOLO.read(CII);
  }

  private static String withDoctype(String declarations,
                                    String reference) {
    return LimitSamples.with(CII,
                             "ram:Name",
                             reference)
                       .replaceFirst("(<rsm:CrossIndustryInvoice)",
                                     "<!DOCTYPE x [" + declarations + "]>$1");
  }

  @Test
  void aFileOutsideTheDocumentIsNotRead(@TempDir Path directory)
      throws Exception {
    Path secret = Files.writeString(directory.resolve("secret.txt"),
                                    "TOP-SECRET");
    String xml = withDoctype("<!ENTITY file SYSTEM \"" + secret.toUri() + "\">",
                             "&file;");
    var e = rejectedInTime(() -> PANIOLO.read(xml));
    for (Throwable cause = e; cause != null; cause = cause.getCause()) {
      assertFalse(String.valueOf(cause.getMessage())
                        .contains("TOP-SECRET"));
    }
    var result = inTime(() -> PANIOLO.validate(xml));
    assertFalse(result.isValid());
    assertFalse(result.toXml()
                      .contains("TOP-SECRET"));
  }

  @Test
  void entitiesAreNotExpanded() {
    var declarations = new StringBuilder("<!ENTITY e0 \"0123456789\">");
    for (int i = 1; i < 10; i++) {
      declarations.append("<!ENTITY e")
                  .append(i)
                  .append(" \"")
                  .append(("&e" + (i - 1) + ";").repeat(10))
                  .append("\">");
    }
    String xml = withDoctype(declarations.toString(),
                             "&e9;");
    rejectedInTime(() -> PANIOLO.read(xml));
    assertFalse(inTime(() -> PANIOLO.validate(xml)).isValid());
  }
}
