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

import io.github.nalukit.paniolo.Paniolo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A file that the name tree lists under several names, in any order. The files are those of the
 * visualizer, whose {@code ViewerBrowserTest} expects the same results.
 */
class InvoiceNamesTest {
  private static final Paniolo PANIOLO = Paniolo.create();

  private static byte[] sample(String name)
      throws IOException {
    return Files.readAllBytes(Path.of("..",
                                      "paniolo-visualizer",
                                      "src",
                                      "test",
                                      "resources",
                                      "samples",
                                      name));
  }

  @ParameterizedTest
  @ValueSource(strings = { "two-names-different-1.pdf",
                           "two-names-different-2.pdf" })
  void anotherInvoiceIsRefusedWhateverNameComesFirst(String name)
      throws IOException {
    byte[] pdf = sample(name);
    var error = assertThrows(IllegalArgumentException.class,
                             () -> PANIOLO.read(pdf));
    assertTrue(error.getMessage()
                    .startsWith("The PDF contains several different invoices"),
               error::getMessage);
    assertFalse(PANIOLO.validate(pdf)
                       .isValid());
  }

  @ParameterizedTest
  @ValueSource(strings = { "two-names-attachment-1.pdf",
                           "two-names-attachment-2.pdf" })
  void theInvoiceIsReadWhateverNameComesFirst(String name)
      throws IOException {
    assertEquals("INV-A",
                 PANIOLO.read(sample(name))
                        .number());
  }
}
