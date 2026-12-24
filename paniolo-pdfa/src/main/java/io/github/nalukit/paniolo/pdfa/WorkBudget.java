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
package io.github.nalukit.paniolo.pdfa;

/**
 * The work for the fonts and character maps of one document in the PDF/A check. It does not follow from
 * their size, so it is counted here before the check runs.
 */
final class WorkBudget {
  /**
   * The steps for one document. A step takes veraPDF some ten nanoseconds; large fonts with all their
   * characters need less than a million.
   */
  static final long MAX_STEPS = 60_000_000;

  private long left;

  WorkBudget() {
    this(MAX_STEPS);
  }

  WorkBudget(long steps) {
    this.left = steps;
  }

  /**
   * Counts steps.
   *
   * @throws UncheckableException if the budget is used up
   */
  void spend(long steps) {
    // A negative count is an overflow.
    if (steps < 0 || steps > left) {
      throw new UncheckableException("its fonts need too much work");
    }
    left -= steps;
  }

  /**
   * The steps that are left.
   */
  long left() {
    return left;
  }

  /**
   * Says that the extent of a document is not supported by the PDF/A check.
   */
  static final class UncheckableException
      extends RuntimeException {
    private static final long serialVersionUID = 1L;

    UncheckableException(String reason) {
      super(reason,
            null,
            false,
            false);
    }
  }
}
