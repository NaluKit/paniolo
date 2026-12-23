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
package io.github.nalukit.paniolo.pdflayout;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.model.common.TaxCategory;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * The limit for the texts of a document that is rendered, {@link Paniolo#maxPdfTextLength()}. It
 * counts the characters of all texts of the model, as almost each of them is shown and many short
 * ones take as long as a long one. Amounts, dates, codes with a fixed list of values, and the
 * content of attachments do not count. A VAT category counts once, however many lines have it: its
 * exemption reason is shown once.
 */
final class TextLimit {
  /**
   * The accessors of the components of a record that may contain texts.
   */
  private static final ClassValue<Method[]> ACCESSORS = new ClassValue<>() {
    @Override
    protected Method[] computeValue(Class<?> type) {
      return Arrays.stream(type.getRecordComponents())
                   .filter(component -> mayContainText(component.getType()))
                   .map(RecordComponent::getAccessor)
                   .toArray(Method[]::new);
    }
  };

  private final int              limit;
  private final Set<TaxCategory> categories = new HashSet<>();
  private       int              left;

  private TextLimit(int limit) {
    this.limit = limit;
    this.left  = limit;
  }

  /**
   * @param document the invoice, order, quotation, or despatch advice
   * @throws IllegalArgumentException if its texts are longer than the limit
   */
  static void check(Record document) {
    new TextLimit(Paniolo.maxPdfTextLength()).count(document);
  }

  private static boolean mayContainText(Class<?> type) {
    return type == String.class || type.isRecord() || Iterable.class.isAssignableFrom(type);
  }

  private void count(Object value) {
    if (value instanceof String text) {
      if (text.length() > left) {
        throw new IllegalArgumentException("The texts of the document are longer than " + limit + " characters and are not rendered as PDF (system property " + Paniolo.MAX_PDF_TEXT_LENGTH + ")");
      }
      left -= text.length();
    } else if (value instanceof Iterable<?> values) {
      for (Object element : values) {
        count(element);
      }
    } else if (value instanceof Record part && (!(part instanceof TaxCategory category) || categories.add(category))) {
      for (Method accessor : ACCESSORS.get(part.getClass())) {
        count(component(part,
                        accessor));
      }
    }
  }

  private static Object component(Record part,
                                  Method accessor) {
    try {
      return accessor.invoke(part);
    } catch (IllegalAccessException | InvocationTargetException e) {
      throw new IllegalStateException("Cannot read " + accessor,
                                      e);
    }
  }
}
