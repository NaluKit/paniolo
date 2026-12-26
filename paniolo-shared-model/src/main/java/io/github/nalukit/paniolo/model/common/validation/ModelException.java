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

/**
 * A value violates a check of the model. The message names the values it rejects, such as an amount or the
 * identifier of a line; {@link #messageWithoutValues()} says the same without them, for logs and for
 * callers that must not see the document.
 */
public final class ModelException
    extends IllegalArgumentException {
  private static final long   serialVersionUID = 1L;
  private static final String PLACEHOLDER      = "{}";
  private static final String OMITTED          = "...";

  /**
   * The message with {@code ...} in place of the values of the document.
   */
  private final String messageWithoutValues;

  /**
   * Creates the exception with a message that contains no value of the document.
   *
   * @param message the message; it is also the {@link #messageWithoutValues()}
   */
  public ModelException(String message) {
    this(message,
         message);
  }

  private ModelException(String message,
                         String messageWithoutValues) {
    super(message);
    this.messageWithoutValues = messageWithoutValues;
  }

  /**
   * Creates the exception with a message that contains values of the document.
   *
   * @param template the message with {@code {}} in place of every value
   * @param values   the values in the order of the message, as many as there are places
   * @return the exception
   */
  public static ModelException of(String template,
                                  Object... values) {
    var full    = new StringBuilder();
    var without = new StringBuilder();
    int from    = 0;
    for (Object value : values) {
      int    at   = template.indexOf(PLACEHOLDER,
                                     from);
      String text = template.substring(from,
                                       at);
      full.append(text)
          .append(value);
      without.append(text)
             .append(OMITTED);
      from = at + PLACEHOLDER.length();
    }
    String rest = template.substring(from);
    return new ModelException(full.append(rest)
                                  .toString(),
                              without.append(rest)
                                     .toString());
  }

  /**
   * Returns the message with {@code ...} in place of every value of the document. Names of properties and
   * rules stay.
   *
   * @return the message without values
   */
  public String messageWithoutValues() {
    return messageWithoutValues;
  }
}
