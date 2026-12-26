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
package io.github.nalukit.paniolo.model.extended;

import io.github.nalukit.paniolo.model.common.validation.ModelChecks;
import io.github.nalukit.paniolo.model.common.validation.ModelException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * An old or new price of an EXTENDED line next to the applied price (Factur-X 1.10.0 /
 * ZUGFeRD 2.6): a price group of the gross or net price with a price type code, e.g. to state the
 * price before and after a price change. The applied price stays in the line itself.
 *
 * @param gross          true for a gross price group (BT-148-00), false for a net price group (BT-146-00)
 * @param type           the price type: {@link PriceType#OLD} (BT-X-617 or BT-X-618 AAL) or
 *                       {@link PriceType#NEW} (AAK)
 * @param amount         the price per price base quantity; a gross price is not negative
 * @param baseQuantity   the quantity the price applies to, or null; positive
 * @param amountInclVat  the price including VAT, or null
 * @param adjustments    the allowances and charges on a gross price, in the order stated; empty for a
 *                       net price
 */
public record PriceVariant(boolean gross, PriceType type, BigDecimal amount, BigDecimal baseQuantity, BigDecimal amountInclVat, List<GrossPriceAdjustment> adjustments) {
  /**
   * Applies the checks of the model and copies the list.
   *
   * @throws IllegalArgumentException if a value violates the checks of the model
   */
  public PriceVariant {
    Objects.requireNonNull(type,
                           "type");
    Objects.requireNonNull(amount,
                           "amount");
    if (gross) {
      ModelChecks.nonNegative(amount,
                              "gross price");
    }
    if (baseQuantity != null && ModelChecks.nonNegative(baseQuantity,
                                                        "price base quantity")
                                           .signum() == 0) {
      throw new ModelException("price base quantity must be positive");
    }
    adjustments = adjustments == null ?
                  List.of() :
                  List.copyOf(adjustments);
    if (!gross && !adjustments.isEmpty()) {
      throw new ModelException("a net price carries no allowances or charges");
    }
  }

  /**
   * Creates a price without base quantity, price including VAT and adjustments.
   *
   * @param gross  true for a gross price
   * @param type   old or new price
   * @param amount the price
   */
  public PriceVariant(boolean gross, PriceType type, BigDecimal amount) {
    this(gross,
         type,
         amount,
         null,
         null,
         List.of());
  }
}
