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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Shared structural checks; business rules are checked by the XML validator.
 */
public final class ModelChecks {
  /**
   * Most characters of a decimal of a document when it is written out, i.e. with sign, decimal point,
   * and all zeros but without exponent; far above any amount, quantity, or rate.
   */
  public static final  int MAX_DECIMAL_LENGTH    = 64;
  /**
   * Most characters of a decimal that is calculated with. A product of values of a document may have
   * more digits than the values, but never as many as this.
   */
  private static final int MAX_CALCULATED_LENGTH = 1_000;

  private ModelChecks() {
  }

  /**
   * The number of characters of a decimal when it is written out like by
   * {@link BigDecimal#toPlainString()}. It is calculated from precision and scale: a number such as
   * {@code 1E+400000000} is short in memory, but its text would need hundreds of megabytes.
   *
   * @param value the decimal; must not be null
   * @return the number of characters
   */
  public static long plainLength(BigDecimal value) {
    long digits = value.precision();
    long scale  = value.scale();
    long length;
    if (scale <= 0) {
      length = value.signum() == 0 ?
               1 :
               digits - scale;
    } else {
      length = Math.max(digits,
                        scale + 1) + 1;
    }
    return value.signum() < 0 ?
           length + 1 :
           length;
  }

  /**
   * Rejects a decimal that is too long to be written into a document.
   *
   * @param value the decimal; must not be null
   * @param name  name of the value for the error message
   * @return the decimal
   * @throws IllegalArgumentException if it has more than {@link #MAX_DECIMAL_LENGTH} characters
   */
  public static BigDecimal decimal(BigDecimal value,
                                   String name) {
    return limited(value,
                   name,
                   MAX_DECIMAL_LENGTH);
  }

  private static BigDecimal limited(BigDecimal value,
                                    String name,
                                    int limit) {
    long length = plainLength(value);
    if (length > limit) {
      throw new IllegalArgumentException(name + " has " + length + " characters without exponent, at most " + limit + " are allowed");
    }
    return value;
  }

  /**
   * Rejects a number whose exponent is so large that calculating with it would take minutes or all
   * memory. The limit is far above {@link #MAX_DECIMAL_LENGTH}, because results may have more digits
   * than the values of a document.
   *
   * @param value the number; must not be null
   * @param name  name of the value for the error message
   * @return the number
   * @throws IllegalArgumentException if it has more than 1,000 characters without exponent
   */
  public static BigDecimal calculable(BigDecimal value,
                                      String name) {
    return limited(value,
                   name,
                   MAX_CALCULATED_LENGTH);
  }

  /**
   * Rejects a null or blank text.
   *
   * @param value the text
   * @param name  name of the value for the error message
   * @return the text
   * @throws IllegalArgumentException if the text is null or blank
   */
  public static String required(String value,
                                String name) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(name + " must not be blank");
    }
    return value;
  }

  /**
   * Rejects a null or negative number and one that is not {@link #calculable calculable}.
   *
   * @param value the number
   * @param name  name of the value for the error message
   * @return the number
   * @throws NullPointerException     if the number is null
   * @throws IllegalArgumentException if the number is negative or its exponent is too large
   */
  public static BigDecimal nonNegative(BigDecimal value,
                                       String name) {
    Objects.requireNonNull(value,
                           name);
    if (value.signum() < 0) {
      throw new IllegalArgumentException(name + " must not be negative");
    }
    return calculable(value,
                      name);
  }

  /**
   * Rounds an amount half up to cents.
   *
   * @param value the amount; must not be null
   * @return the amount with two decimal places
   * @throws IllegalArgumentException if the exponent of the amount is too large to calculate with it
   */
  public static BigDecimal money(BigDecimal value) {
    return calculable(value,
                      "The amount").setScale(2,
                                             RoundingMode.HALF_UP);
  }

  /**
   * The net amount of a line in cents: {@code (quantity x price + adjustment x base) / base}, rounded
   * half up once. The quotient is not rounded before; a rounding to a fixed number of decimals first
   * can move the result across a half cent.
   *
   * @param quantity          the quantity; must not be null
   * @param netUnitPrice      the net price; must not be null
   * @param priceBaseQuantity the quantity the price refers to; must be positive
   * @param adjustment        line charges minus line allowances; must not be null
   * @return the line net amount with two decimal places
   * @throws IllegalArgumentException if the exponent of a value is too large to calculate with it
   */
  public static BigDecimal lineNetAmount(BigDecimal quantity,
                                         BigDecimal netUnitPrice,
                                         BigDecimal priceBaseQuantity,
                                         BigDecimal adjustment) {
    calculable(quantity,
               "The quantity");
    calculable(netUnitPrice,
               "The net price");
    calculable(priceBaseQuantity,
               "The price base quantity");
    calculable(adjustment,
               "The sum of the line allowances and charges");
    return quantity.multiply(netUnitPrice)
                   .add(adjustment.multiply(priceBaseQuantity))
                   .divide(priceBaseQuantity,
                           2,
                           RoundingMode.HALF_UP);
  }
}
