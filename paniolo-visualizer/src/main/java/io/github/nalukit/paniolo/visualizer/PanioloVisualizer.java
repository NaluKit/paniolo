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
package io.github.nalukit.paniolo.visualizer;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Gives access to the Paniolo web component {@code <paniolo-viewer>} and writes standalone HTML
 * pages that show a document with it.
 *
 * <p>The web component is a dependency-free ES module that runs in the browser. It accepts the
 * document as bytes (UBL, CII, ZUGFeRD 1.0, a Factur-X / ZUGFeRD PDF, Order-X, or a despatch
 * advice), reads it in the browser, and renders it. The module is packaged as
 * {@value #SCRIPT_RESOURCE}, so servlet containers, Spring Boot, and Quarkus serve it as
 * {@code /paniolo-visualizer/paniolo-visualizer.js} without configuration:
 *
 * <pre>{@code
 * <script type="module" src="/paniolo-visualizer/paniolo-visualizer.js"></script>
 * <paniolo-viewer lang="de" src="/invoices/4711"></paniolo-viewer>
 * }</pre>
 *
 * <p>{@link #toHtml(byte[], byte[], Locale)} writes one HTML file with the script and the
 * document, e.g. to archive a readable copy or to send it by e-mail; it needs no server and no
 * network access.
 *
 * <p>Instances are immutable and thread-safe; create one and share it.
 */
public final class PanioloVisualizer {
  /**
   * Class path resource of the web component.
   */
  public static final String SCRIPT_RESOURCE = "META-INF/resources/paniolo-visualizer/paniolo-visualizer.js";

  /**
   * Tag name of the web component.
   */
  public static final String TAG_NAME = "paniolo-viewer";

  /**
   * System property with the most bytes of a document in a standalone HTML page. It is read for every
   * page.
   */
  public static final String MAX_DOCUMENT_BYTES = "paniolo.visualizer.maxDocumentBytes";

  /**
   * System property with the most bytes of a validation report in a standalone HTML page. It is read
   * for every page.
   */
  public static final String MAX_REPORT_BYTES = "paniolo.visualizer.maxReportBytes";

  /**
   * Default of {@link #MAX_DOCUMENT_BYTES}: 100 MiB, like {@code inputLimits.documentBytes} of the web
   * component.
   */
  public static final int DEFAULT_MAX_DOCUMENT_BYTES = 100 * 1024 * 1024;

  /**
   * Default of {@link #MAX_REPORT_BYTES}: 64 MiB, like {@code inputLimits.reportBytes} of the web
   * component.
   */
  public static final int DEFAULT_MAX_REPORT_BYTES = 64 * 1024 * 1024;

  private static final Set<String> LANGUAGES = Set.of("de",
                                                      "en",
                                                      "fr");

  private final String script;

  private PanioloVisualizer(String script) {
    this.script = script;
  }

  /**
   * Creates a visualizer and loads the web component from the class path.
   *
   * @return the visualizer
   * @throws UncheckedIOException if the script cannot be read
   */
  public static PanioloVisualizer create() {
    try (InputStream input = PanioloVisualizer.class.getClassLoader()
                                                    .getResourceAsStream(SCRIPT_RESOURCE)) {
      if (input == null) {
        throw new IllegalStateException("resource not found: " + SCRIPT_RESOURCE);
      }
      return new PanioloVisualizer(new String(input.readAllBytes(),
                                              StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new UncheckedIOException("cannot read " + SCRIPT_RESOURCE,
                                     e);
    }
  }

  private static int limit(String property,
                           int defaultValue) {
    String value = System.getProperty(property);
    if (value == null || value.isBlank()) {
      return defaultValue;
    }
    try {
      int parsed = Integer.parseInt(value.trim());
      if (parsed > 0) {
        return parsed;
      }
    } catch (NumberFormatException ignored) {
      // reported below
    }
    throw new IllegalArgumentException("System property " + property + " must be a positive integer: " + value);
  }

  private static void checkSize(String name,
                                byte[] content,
                                int limit,
                                String property) {
    if (content != null && content.length > limit) {
      throw new IllegalArgumentException("The " + name + " is larger than " + limit + " bytes (system property " + property + ")");
    }
  }

  private static String escapeScript(String source) {
    return source.replace("</script",
                          "<\\/script")
                 .replace("<!--",
                          "<\\!--");
  }

  /**
   * Returns the source of the web component, an ES module, e.g. to serve it from an own endpoint.
   *
   * @return the JavaScript source
   */
  public String script() {
    return script;
  }

  /**
   * Writes a standalone HTML page that shows the document in German.
   *
   * @param document the document as bytes: XML or PDF
   * @return the HTML page
   */
  public String toHtml(byte[] document) {
    return toHtml(document,
                  null,
                  Locale.GERMAN);
  }

  /**
   * Writes a standalone HTML page that shows the document.
   *
   * @param document the document as bytes: XML or PDF
   * @param locale   the language of the labels; German, English, and French are supported, other
   *                 languages fall back to English
   * @return the HTML page
   */
  public String toHtml(byte[] document,
                       Locale locale) {
    return toHtml(document,
                  null,
                  locale);
  }

  /**
   * Writes a standalone HTML page that shows the document and, optionally, a validation report whose
   * source is not confirmed: the page shows its findings, but no verdict on the document.
   *
   * @param document         the document as bytes: XML or PDF
   * @param validationReport the Paniolo validation report ({@code ValidationResult.toXml()}) or an
   *                         SVRL report as bytes, or {@code null}
   * @param locale           the language of the labels; German, English, and French are supported,
   *                         other languages fall back to English
   * @return the HTML page
   * @throws IllegalArgumentException if the document or the report is too large
   * @see #toHtml(byte[], byte[], boolean, Locale)
   */
  public String toHtml(byte[] document,
                       byte[] validationReport,
                       Locale locale) {
    return toHtml(document,
                  validationReport,
                  false,
                  locale);
  }

  /**
   * Writes a standalone HTML page that shows the document and, optionally, a validation report.
   *
   * <p>The page shows the document as valid or invalid only if the report states the digest of the
   * document, as the report of a validated file does, and {@code trusted} is true. Pass true only for a
   * report your application has created itself or received from a source it trusts: anyone can write a
   * report with a matching digest.
   *
   * <p>The page contains the script and the Base64 encoded document and needs no network access.
   * The document is read in the browser when the page is opened; a document the component cannot
   * read is shown as an error message.
   *
   * <p>The document may have up to {@value #DEFAULT_MAX_DOCUMENT_BYTES} bytes and the report up to
   * {@value #DEFAULT_MAX_REPORT_BYTES}, as in the web component; the system properties
   * {@value #MAX_DOCUMENT_BYTES} and {@value #MAX_REPORT_BYTES} change the values, also those of the
   * page.
   *
   * @param document         the document as bytes: XML or PDF
   * @param validationReport the Paniolo validation report ({@code ValidationResult.toXml()}) or an
   *                         SVRL report as bytes, or {@code null}
   * @param trusted          true if the source of the report is trusted
   * @param locale           the language of the labels; German, English, and French are supported,
   *                         other languages fall back to English
   * @return the HTML page
   * @throws IllegalArgumentException if the document or the report is too large
   */
  public String toHtml(byte[] document,
                       byte[] validationReport,
                       boolean trusted,
                       Locale locale) {
    Objects.requireNonNull(document,
                           "document");
    Objects.requireNonNull(locale,
                           "locale");
    int documentBytes = limit(MAX_DOCUMENT_BYTES,
                              DEFAULT_MAX_DOCUMENT_BYTES);
    int reportBytes = limit(MAX_REPORT_BYTES,
                            DEFAULT_MAX_REPORT_BYTES);
    checkSize("document",
              document,
              documentBytes,
              MAX_DOCUMENT_BYTES);
    checkSize("validation report",
              validationReport,
              reportBytes,
              MAX_REPORT_BYTES);
    String language = LANGUAGES.contains(locale.getLanguage()) ?
                      locale.getLanguage() :
                      "en";
    var html = new StringBuilder((int) Math.min(1 << 30,
                                                script.length() + document.length * 4L / 3 + 4096));
    html.append("<!doctype html>\n")
        .append("<html lang=\"")
        .append(language)
        .append("\">\n")
        .append("<head>\n")
        .append("<meta charset=\"utf-8\">\n")
        .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
        .append("<meta name=\"generator\" content=\"Paniolo\">\n")
        .append("<title>Paniolo</title>\n")
        .append("<style>html,body{margin:0;background:Canvas;color:CanvasText}")
        .append("body{padding:16px}@media print{body{padding:0}}</style>\n")
        .append("</head>\n")
        .append("<body>\n")
        .append("<")
        .append(TAG_NAME)
        .append(" lang=\"")
        .append(language)
        .append("\"></")
        .append(TAG_NAME)
        .append(">\n")
        .append("<script type=\"application/octet-stream\" id=\"paniolo-document\">")
        .append(Base64.getEncoder()
                      .encodeToString(document))
        .append("</script>\n");
    if (validationReport != null) {
      html.append("<script type=\"application/octet-stream\" id=\"paniolo-report\">")
          .append(Base64.getEncoder()
                        .encodeToString(validationReport))
          .append("</script>\n");
    }
    html.append("<script type=\"module\">\n")
        .append(escapeScript(script))
        .append("\n")
        .append("inputLimits.documentBytes = ")
        .append(documentBytes)
        .append(";\n")
        .append("inputLimits.reportBytes = ")
        .append(reportBytes)
        .append(";\n")
        .append("const bytes = id => {\n")
        .append("  const data = document.getElementById(id);\n")
        .append("  return data ? Uint8Array.from(atob(data.textContent.trim()), c => c.charCodeAt(0)) : null;\n")
        .append("};\n")
        .append("const viewer = document.querySelector('")
        .append(TAG_NAME)
        .append("');\n")
        .append("viewer.addEventListener('paniolo-load', e => { document.title = e.detail.title; });\n")
        .append("viewer.load(bytes('paniolo-document'), { report: bytes('paniolo-report'), trusted: ")
        .append(trusted)
        .append(" }).catch(() => {});\n")
        .append("</script>\n")
        .append("</body>\n")
        .append("</html>\n");
    return html.toString();
  }
}
