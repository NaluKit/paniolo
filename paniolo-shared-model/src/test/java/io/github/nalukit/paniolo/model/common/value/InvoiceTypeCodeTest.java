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
package io.github.nalukit.paniolo.model.common.value;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InvoiceTypeCodeTest {

  /**
   * The UBL CreditNote list of EN 16931 (BR-CL-01) is 81 83 261 262 296 308 381 396 420 458 502 503 532.
   * 81 is also an allowed Invoice code and is written as an Invoice, so it is not a credit note here.
   */
  @Test
  void onlyTheCodesOfTheCreditNoteDocumentThatAreNotAlsoInvoiceCodesAreCreditNotes() {
    Set<String> expected = Set.of("83", "261", "262", "296", "308", "381", "396", "420", "458", "502", "503", "532");
    for (InvoiceTypeCode code : InvoiceTypeCode.values()) {
      assertEquals(expected.contains(code.getCode()),
                   code.isCreditNote(),
                   code.getCode());
      assertEquals(!code.isCreditNote(),
                   code.isInvoice(),
                   code.getCode());
    }
  }
}
