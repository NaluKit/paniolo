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

/**
 * Type of a further price group of an EXTENDED line (price type code of UNTDID 5387).
 */
public enum PriceType {
  /**
   * The price before a price change.
   */
  OLD("AAL"),
  /**
   * The price after a price change.
   */
  NEW("AAK");

  private final String code;

  PriceType(String code) {
    this.code = code;
  }

  /**
   * Returns the code of the type.
   *
   * @return {@code AAL} or {@code AAK}
   */
  public String code() {
    return code;
  }

  /**
   * Finds the type of a code.
   *
   * @param code the code, or null
   * @return the type, or null for another code
   */
  public static PriceType ofCode(String code) {
    for (var type : values()) {
      if (type.code.equals(code)) {
        return type;
      }
    }
    return null;
  }
}
