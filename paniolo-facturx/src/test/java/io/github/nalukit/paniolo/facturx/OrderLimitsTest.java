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
import io.github.nalukit.paniolo.model.order.OrderTypeCode;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The limits for decimals and nesting apply to Order-X as well.
 */
class OrderLimitsTest {
  private static final Paniolo PANIOLO = Paniolo.create();
  private static final String  ORDER   = PANIOLO.toOrderX(OrderSamples.comfort(OrderTypeCode.ORDER)
                                                                      .build());

  /**
   * Control: the unchanged order is read and valid. It also compiles the rules before time is
   * measured.
   */
  @BeforeAll
  static void theUnchangedOrderIsValid() {
    assertDoesNotThrow(() -> PANIOLO.readOrder(ORDER));
    assertTrue(PANIOLO.validateOrder(bytes(ORDER))
                      .isValid());
  }

  private static byte[] bytes(String xml) {
    return xml.getBytes(StandardCharsets.UTF_8);
  }

  private static void assertRejected(String xml,
                                     String reason) {
    for (boolean lenient : new boolean[] { false,
                                           true }) {
      var e = assertTimeoutPreemptively(Duration.ofSeconds(1),
                                        () -> assertThrows(IllegalArgumentException.class,
                                                           () -> PANIOLO.readOrder(bytes(xml),
                                                                                   lenient)));
      assertTrue(e.getMessage()
                  .contains(reason) && e.getMessage()
                                        .length() < 500,
                 e.getMessage());
    }
  }

  @Test
  void otherFormsOfDecimalsAreRejected() {
    for (String element : List.of("ram:RequestedQuantity",
                                  "ram:ChargeAmount")) {
      for (String value : List.of("1E999999999",
                                  "1E-999999999",
                                  "1E99999999",
                                  "1".repeat(1_000_000))) {
        String changed = ORDER.replaceFirst("(<" + element + "(?: [^>]*)?>)[^<]*",
                                            "$1" + value);
        assertFalse(changed.equals(ORDER),
                    element);
        assertRejected(changed,
                       element);
      }
    }
  }

  @Test
  void deepNestingIsRejected() {
    int end = ORDER.lastIndexOf("</");
    for (int levels : new int[] { 10_000,
                                  300_000 }) {
      String deep = ORDER.substring(0,
                                    end) + "<x>".repeat(levels) + "</x>".repeat(levels) + ORDER.substring(end);
      assertRejected(deep,
                     "nesting depth");
      var result = assertTimeoutPreemptively(Duration.ofSeconds(1),
                                             () -> PANIOLO.validateOrder(bytes(deep)));
      assertFalse(result.isValid());
      assertTrue(result.messages()
                       .get(0)
                       .message()
                       .contains("nesting depth"));
    }
  }
}
