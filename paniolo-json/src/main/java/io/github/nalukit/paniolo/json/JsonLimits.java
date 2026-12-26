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
package io.github.nalukit.paniolo.json;

/**
 * How large a JSON document may be that is read with {@link PanioloJson}, or with an own mapper whose
 * factory was built with {@link PanioloJson#configure(tools.jackson.core.json.JsonFactoryBuilder,
 * JsonLimits)}. Reading ends with an error as soon as a limit is exceeded. The limits apply to this
 * instance or mapper only, not to other users of Jackson, and not to writing.
 *
 * <pre>{@code
 * PanioloJson json = PanioloJson.create(JsonLimits.defaults()
 *                                                 .withMaxBytes(10 * 1024 * 1024));
 * }</pre>
 *
 * @param maxBytes  most bytes of a document. A {@code byte[]} and a stream count as they are, a string
 *                  or a reader as if it were encoded in UTF-8, so a character counts up to 4 bytes.
 *                  White space counts
 * @param maxTokens most tokens of a document: every property name, every value, and every beginning and
 *                  end of an object or array is one
 */
public record JsonLimits(long maxBytes, long maxTokens) {
  /**
   * System property with the default of {@link #maxBytes()}.
   */
  public static final String MAX_BYTES          = "paniolo.json.maxBytes";
  /**
   * System property with the default of {@link #maxTokens()}.
   */
  public static final String MAX_TOKENS         = "paniolo.json.maxTokens";
  /**
   * Default without the system property {@value #MAX_BYTES}: 100 MiB.
   */
  public static final long   DEFAULT_MAX_BYTES  = 100L * 1024 * 1024;
  /**
   * Default without the system property {@value #MAX_TOKENS}. An invoice line has about 25 to 60 tokens.
   */
  public static final long   DEFAULT_MAX_TOKENS = 5_000_000;

  /**
   * Creates the limits.
   *
   * @throws IllegalArgumentException if a limit is not positive
   */
  public JsonLimits {
    if (maxBytes < 1) {
      throw new IllegalArgumentException("maxBytes must be positive: " + maxBytes);
    }
    if (maxTokens < 1) {
      throw new IllegalArgumentException("maxTokens must be positive: " + maxTokens);
    }
  }

  /**
   * Returns the default limits: those of the system properties {@value #MAX_BYTES} and
   * {@value #MAX_TOKENS}, which are read at each call, otherwise {@value #DEFAULT_MAX_BYTES} bytes and
   * {@value #DEFAULT_MAX_TOKENS} tokens.
   *
   * @return the limits
   * @throws IllegalArgumentException if a property is set to something else than a positive integer
   */
  public static JsonLimits defaults() {
    return new JsonLimits(property(MAX_BYTES,
                                   DEFAULT_MAX_BYTES),
                          property(MAX_TOKENS,
                                   DEFAULT_MAX_TOKENS));
  }

  private static long property(String name,
                               long defaultValue) {
    String value = System.getProperty(name);
    if (value == null || value.isBlank()) {
      return defaultValue;
    }
    try {
      long parsed = Long.parseLong(value.trim());
      if (parsed > 0) {
        return parsed;
      }
    } catch (NumberFormatException ignored) {
      // reported below
    }
    throw new IllegalArgumentException("System property " + name + " must be a positive integer: " + value);
  }

  /**
   * Returns the limits with another number of bytes.
   *
   * @param maxBytes most bytes of a document
   * @return the changed limits
   * @throws IllegalArgumentException if the number is not positive
   */
  public JsonLimits withMaxBytes(long maxBytes) {
    return new JsonLimits(maxBytes,
                          maxTokens);
  }

  /**
   * Returns the limits with another number of tokens.
   *
   * @param maxTokens most tokens of a document
   * @return the changed limits
   * @throws IllegalArgumentException if the number is not positive
   */
  public JsonLimits withMaxTokens(long maxTokens) {
    return new JsonLimits(maxBytes,
                          maxTokens);
  }
}
