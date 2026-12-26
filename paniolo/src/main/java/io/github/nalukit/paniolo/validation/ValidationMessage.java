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
package io.github.nalukit.paniolo.validation;

import java.util.regex.Pattern;

/**
 * A finding with the original rule identifier and XML location, where provided.
 *
 * <p>The message may quote the document, e.g. an amount or a bank account, and so does
 * {@link #toString()}. Write {@link #toLogString()} to logs, and use {@link #withoutText()} for responses
 * to callers that must not see the document.
 *
 * @param ruleId   original rule identifier, or a Paniolo check identifier; never empty. A Schematron
 *                 assert or report that the rule file states without an id has
 *                 {@link #RULE_SCHEMATRON_ASSERT} or {@link #RULE_SCHEMATRON_REPORT}
 * @param severity severity used to determine validity
 * @param message  human-readable explanation of the finding
 * @param location XML location supplied by the rule, or null when unavailable
 * @param stage    stage that produced this finding
 */
public record ValidationMessage(String ruleId, Severity severity, String message, String location, Stage stage) {
  /**
   * Rule identifier of a failed Schematron assert that the rule file states without an id (for
   * example in the ZUGFeRD 1.0 rules). The message and location tell which check failed.
   */
  public static final String RULE_SCHEMATRON_ASSERT = "SCHEMATRON-ASSERT";
  /**
   * Rule identifier of a successful Schematron report that the rule file states without an id (for
   * example the "not used in the given context" reports of the Factur-X rules). Use it as a key of
   * {@code ValidationProfile.severityOverrides()} to change the severity of these reports.
   */
  public static final String RULE_SCHEMATRON_REPORT = "SCHEMATRON-REPORT";

  /**
   * The code at the start of the message of an XML schema validator, in every language.
   */
  private static final Pattern SCHEMA_CODE         = Pattern.compile("^(cvc-[A-Za-z0-9.-]{1,60}): ");
  /**
   * A namespace in a path of Saxon, e.g. {@code Q{urn:...}Invoice}.
   */
  private static final Pattern NAMESPACE           = Pattern.compile("Q\\{[^{}]*}");
  private static final Pattern CONTROL             = Pattern.compile("[\\p{Cntrl}\\u2028\\u2029]");
  private static final String  EMBEDDED_FILES      = "/Root/Names/EmbeddedFiles";
  private static final int     MAX_LOGGED_LOCATION = 500;

  /**
   * One line for a log, without the message, which may quote the document: severity, rule identifier, the
   * code of a schema error, and the location, e.g.
   * {@code ERROR XSD (cvc-datatype-valid.1.2.1) at /rsm:CrossIndustryInvoice/...} or
   * {@code FATAL BR-DE-15 at /Invoice[1]}. Names in the location that the document chooses freely are
   * left out, such as those of attachments, fonts, and lines; the names of XML elements stay.
   *
   * @return the finding without its message
   */
  public String toLogString() {
    var    text  = new StringBuilder(severity.name()).append(' ')
                                                     .append(ruleId);
    String code  = schemaCode();
    String place = NAMESPACE.matcher(safeLocation())
                            .replaceAll("");
    if (code != null) {
      text.append(" (")
          .append(code)
          .append(')');
    }
    if (!place.isBlank()) {
      // The end of a location tells more than its start.
      text.append(" at ")
          .append(place.length() <= MAX_LOGGED_LOCATION ?
                  place :
                  "..." + place.substring(place.length() - MAX_LOGGED_LOCATION));
    }
    return CONTROL.matcher(text)
                  .replaceAll(" ");
  }

  /**
   * Copy of this finding without anything that may quote the document, e.g. for the response of a service.
   * The message is the code of a schema error, otherwise it is empty; rule identifier, severity, stage, and
   * location stay, the location without the names that {@link #toLogString()} leaves out.
   *
   * @return the copy
   */
  public ValidationMessage withoutText() {
    String code = schemaCode();
    return new ValidationMessage(ruleId,
                                 severity,
                                 code == null ?
                                 "" :
                                 code,
                                 location == null ?
                                 null :
                                 safeLocation(),
                                 stage);
  }

  private String schemaCode() {
    if (stage != Stage.XSD || message == null) {
      return null;
    }
    // A finding without text has only the code as message.
    var matcher = SCHEMA_CODE.matcher(message + ": ");
    return matcher.find() ?
           matcher.group(1) :
           null;
  }

  private String safeLocation() {
    if (location == null || stage == null) {
      return "";
    }
    return switch (stage) {
      case XML, XSD, SCHEMATRON -> location;
      // An embedded file is named by its file name, the properties of its entry are not.
      case HYBRID -> location.startsWith(EMBEDDED_FILES + "/") && !location.equals(EMBEDDED_FILES + "/EF") && !location.startsWith(EMBEDDED_FILES + "/EF/") ?
                     EMBEDDED_FILES :
                     location;
      // The line is named by its identifier.
      case CALCULATION -> {
        int line = location.indexOf("[line=");
        yield line < 0 ?
              location :
              location.substring(0,
                                 line);
      }
      case PDF_A -> withoutNames(location);
    };
  }

  /**
   * A location of veraPDF without the names it states in parentheses, such as those of fonts and files.
   */
  private static String withoutNames(String location) {
    var text  = new StringBuilder();
    int depth = 0;
    for (int i = 0; i < location.length(); i++) {
      char c = location.charAt(i);
      if (c == '(') {
        depth++;
      } else if (c == ')' && depth > 0) {
        depth--;
      } else if (depth == 0) {
        text.append(c);
      }
    }
    return text.toString();
  }

  /**
   * Processing stage that produced a finding. Use the stage to distinguish XML, schema, business
   * rule and PDF failures without parsing the human-readable message.
   */
  public enum Stage {
    /**
     * XML parsing.
     */
    XML,
    /**
     * XML schema validation.
     */
    XSD,
    /**
     * Schematron business rules (EN 16931, XRechnung).
     */
    SCHEMATRON,
    /**
     * PDF/A conformance of a hybrid invoice (ISO 19005).
     */
    PDF_A,
    /**
     * Factur-X / ZUGFeRD container: embedded file, relationship and XMP metadata.
     */
    HYBRID,
    /**
     * Optional recalculation of the amounts with the invoice model; findings in addition to the
     * official rules, with identifiers starting with {@code PANIOLO-CALC-}.
     */
    CALCULATION
  }
}
