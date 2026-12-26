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

import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.validation.ValidatedDocument;
import io.github.nalukit.paniolo.validation.ValidationProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The result of a file states its digest, so that a report can be matched with its document.
 */
class ValidatedDocumentTest {
  private static final Paniolo PANIOLO = Paniolo.create();

  @AfterEach
  void restoreTheDefault() {
    System.clearProperty(Paniolo.MAX_XML_BYTES);
  }

  @Test
  void theResultOfAFileStatesTheFile() {
    String xml      = LimitSamples.invoice(InvoiceSyntax.CII);
    byte[] bytes    = xml.getBytes(StandardCharsets.UTF_8);
    var    document = ValidatedDocument.of(bytes);
    assertEquals(document,
                 PANIOLO.validate(bytes)
                        .document());
    assertEquals(document,
                 PANIOLO.validate(new ByteArrayInputStream(bytes))
                        .document());
    assertEquals(document,
                 PANIOLO.validate(bytes,
                                  ValidationProfile.Syntax.CII)
                        .document());
    assertEquals(document,
                 PANIOLO.validate(bytes,
                                  FacturXProfile.EN16931)
                        .document());
    // Text has no bytes: its file may have had another encoding.
    assertNull(PANIOLO.validate(xml)
                      .document());
  }

  @Test
  void aDocumentThatIsNotReadToItsEndIsNotIdentified() {
    byte[] bytes = LimitSamples.invoice(InvoiceSyntax.CII)
                               .getBytes(StandardCharsets.UTF_8);
    System.setProperty(Paniolo.MAX_XML_BYTES,
                       "1000");
    assertNull(PANIOLO.validate(new ByteArrayInputStream(bytes))
                      .document());
    assertNull(PANIOLO.validate(bytes)
                      .document());
  }
}
