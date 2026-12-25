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

import tools.jackson.core.JsonParser;
import tools.jackson.databind.exc.MismatchedInputException;

/**
 * A value that {@link PanioloJsonModule} rejects. Its message is written by Paniolo: it quotes a code
 * or a date at most, so {@link PanioloJson} passes it on, unlike most messages of Jackson.
 */
final class InvalidValueException
    extends MismatchedInputException {
  private static final long serialVersionUID = 1L;

  InvalidValueException(JsonParser parser,
                        String message,
                        Class<?> type) {
    super(parser,
          message,
          type);
  }
}
