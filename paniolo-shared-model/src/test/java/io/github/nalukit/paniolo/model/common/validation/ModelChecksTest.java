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
package io.github.nalukit.paniolo.model.common.validation;

import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.TaxCategory;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The length of a decimal is known without writing it out, and a number with a huge exponent is
 * rejected before a calculation expands it.
 */
class ModelChecksTest {
  private static final Duration SHORT = Duration.ofSeconds(5);

  @Test
  void calculatesTheLengthOfTheWrittenNumber() {
    for (String number : List.of("0",
                                 "0.00",
                                 "0E+5",
                                 "0E-5",
                                 "-0.5",
                                 "1",
                                 "-1",
                                 "19",
                                 "100.10",
                                 "0.001",
                                 "-0.001",
                                 "1E+3",
                                 "-12E+3",
                                 "12E-1",
                                 "12E-2",
                                 "12E-3",
                                 "1E+62",
                                 "1E-62",
                                 "123456789.987654321")) {
      var value = new BigDecimal(number);
      assertEquals(value.toPlainString()
                        .length(),
                   ModelChecks.plainLength(value),
                   number);
    }
    assertEquals(400_000_001L,
                 ModelChecks.plainLength(new BigDecimal("1E+400000000")));
    // Beyond the range of an int.
    assertEquals(2_147_483_649L,
                 ModelChecks.plainLength(new BigDecimal("1E-2147483647")));
    assertEquals(2_147_483_648L,
                 ModelChecks.plainLength(new BigDecimal("1E+2147483647")));
  }

  @Test
  void limitsADecimalOfADocument() {
    var longest = new BigDecimal("9".repeat(ModelChecks.MAX_DECIMAL_LENGTH));
    assertSame(longest,
               ModelChecks.decimal(longest,
                                   "value"));
    assertEquals("value has 65 characters without exponent, at most 64 are allowed",
                 assertThrows(IllegalArgumentException.class,
                              () -> ModelChecks.decimal(longest.negate(),
                                                        "value")).getMessage());
  }

  @Test
  void rejectsHugeExponentsBeforeCalculating() {
    for (String number : List.of("8E+200000000",
                                 "8E-200000000")) {
      var huge = new BigDecimal(number);
      assertTimeoutPreemptively(SHORT,
                                () -> {
                                  assertThrows(IllegalArgumentException.class,
                                               () -> ModelChecks.money(huge));
                                  assertThrows(IllegalArgumentException.class,
                                               () -> ModelChecks.nonNegative(huge,
                                                                             "rate"));
                                  assertThrows(IllegalArgumentException.class,
                                               () -> ModelChecks.lineNetAmount(huge,
                                                                               BigDecimal.TEN,
                                                                               BigDecimal.ONE,
                                                                               BigDecimal.ZERO));
                                  var error = assertThrows(IllegalArgumentException.class,
                                                           () -> InvoiceLine.create()
                                                                            .id("1")
                                                                            .name("Beratung")
                                                                            .quantity(huge)
                                                                            .unitCode("HUR")
                                                                            .netUnitPrice(BigDecimal.TEN)
                                                                            .netAmount(BigDecimal.TEN)
                                                                            .tax(TaxCategory.standard(new BigDecimal("19")))
                                                                            .build());
                                  assertTrue(error.getMessage()
                                                  .contains("quantity"),
                                             error::getMessage);
                                },
                                number);
    }
  }

  @Test
  void keepsProductsOfLongNumbers() {
    // 60 decimals each: the product has more digits than a number of a document may have.
    var value = new BigDecimal("1." + "1".repeat(60));
    assertEquals(new BigDecimal("1.23"),
                 ModelChecks.lineNetAmount(value,
                                           value,
                                           BigDecimal.ONE,
                                           BigDecimal.ZERO));
    assertEquals(new BigDecimal("1.23"),
                 ModelChecks.money(value.multiply(value)));
  }
}
