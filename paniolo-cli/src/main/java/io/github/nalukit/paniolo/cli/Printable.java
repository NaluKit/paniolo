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
package io.github.nalukit.paniolo.cli;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.logging.LogRecord;
import java.util.logging.SimpleFormatter;

/**
 * Text of documents, files, and messages as the commands print it for people: one value stays in its
 * line, and control characters are shown as Unicode escapes. Documents and files that a
 * command writes are not changed.
 */
final class Printable {
  /**
   * Spaces before a further line of a message; every line of the commands starts with fewer.
   */
  private static final int INDENTATION = 5;

  private Printable() {
  }

  /**
   * A value within a line, e.g. a file name or an identifier.
   */
  static String value(Object value) {
    return escaped(String.valueOf(value),
                   false);
  }

  /**
   * The text of a message. The official rules have messages of several lines; a line break stays if the
   * next line is indented like in those.
   */
  static String message(String message) {
    return escaped(String.valueOf(message),
                   true);
  }

  /**
   * JSON with the same content, in which the control characters that JSON allows in a string are
   * escaped like the others.
   */
  static String json(String json) {
    StringBuilder result = null;
    for (int i = 0; i < json.length(); i++) {
      char c = json.charAt(i);
      if (c >= 0x7F && c <= 0x9F) {
        if (result == null) {
          result = new StringBuilder(json.substring(0,
                                                    i));
        }
        escape(result,
               c);
      } else if (result != null) {
        result.append(c);
      }
    }
    return result == null ?
           json :
           result.toString();
  }

  /**
   * The stack trace of an exception with its causes.
   */
  static String stackTrace(Throwable exception) {
    var text = new StringWriter();
    exception.printStackTrace(new PrintWriter(text,
                                              true));
    return withMessages(text.toString(),
                        exception);
  }

  /**
   * Replaces the messages of an exception and its causes in a text of several lines.
   */
  private static String withMessages(String text,
                                     Throwable exception) {
    var seen = Collections.<Throwable>newSetFromMap(new IdentityHashMap<>());
    var open = new ArrayDeque<Throwable>();
    if (exception != null) {
      open.add(exception);
    }
    while (!open.isEmpty()) {
      Throwable next = open.remove();
      if (seen.add(next)) {
        if (next.getCause() != null) {
          open.add(next.getCause());
        }
        Collections.addAll(open,
                           next.getSuppressed());
      }
    }
    // The longest first: a message may contain the one of its cause.
    var messages = seen.stream()
                       .map(Throwable::toString)
                       .filter(message -> !message.isEmpty())
                       .sorted(Comparator.comparingInt(String::length)
                                         .reversed())
                       .toList();
    for (String message : messages) {
      text = text.replace(message,
                          message(message));
    }
    var result = new StringBuilder(text.length());
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (isControl(c) && c != '\n' && c != '\t' && !(c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n')) {
        escape(result,
               c);
      } else {
        result.append(c);
      }
    }
    return result.toString();
  }

  private static String escaped(String text,
                                boolean lines) {
    if (text.chars()
            .noneMatch(Printable::isControl)) {
      return text;
    }
    var result = new StringBuilder(text.length() + 16);
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (isControl(c) && !(lines && c == '\n' && isIndented(text,
                                                             i + 1))) {
        escape(result,
               c);
      } else {
        result.append(c);
      }
    }
    return result.toString();
  }

  private static boolean isIndented(String text,
                                    int start) {
    for (int i = start; i < start + INDENTATION; i++) {
      if (i >= text.length() || text.charAt(i) != ' ') {
        return false;
      }
    }
    return true;
  }

  private static boolean isControl(int c) {
    return c < 0x20 || c >= 0x7F && c <= 0x9F;
  }

  private static void escape(StringBuilder result,
                             char c) {
    result.append("\\u%04X".formatted((int) c));
  }



  /**
   * Prints log records like the {@link SimpleFormatter}.
   */
  static final class LogFormatter
      extends SimpleFormatter {
    @Override
    public String formatMessage(LogRecord entry) {
      return message(super.formatMessage(entry));
    }

    @Override
    public String format(LogRecord entry) {
      return withMessages(super.format(entry),
                          entry.getThrown());
    }
  }
}
