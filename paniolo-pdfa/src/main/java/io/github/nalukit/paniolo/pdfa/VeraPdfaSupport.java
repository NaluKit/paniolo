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

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.PdfaScriptCache;
import io.github.nalukit.paniolo.spi.FacturXSupport;
import io.github.nalukit.paniolo.spi.PdfaSupport;
import io.github.nalukit.paniolo.validation.PdfaStatistics;
import io.github.nalukit.paniolo.validation.Severity;
import io.github.nalukit.paniolo.validation.ValidationMessage;
import io.github.nalukit.paniolo.validation.ValidationResult;
import io.github.nalukit.paniolo.validation.ValidationStatistics;
import org.verapdf.core.EncryptedPdfException;
import org.verapdf.core.ModelParsingException;
import org.verapdf.cos.COSDocument;
import org.verapdf.exceptions.LoopedException;
import org.verapdf.gf.foundry.VeraGreenfieldFoundryProvider;
import org.verapdf.gf.model.GFModelParser;
import org.verapdf.pdfa.Foundries;
import org.verapdf.pdfa.PDFAParser;
import org.verapdf.pdfa.flavours.PDFAFlavour;
import org.verapdf.pdfa.results.TestAssertion;
import org.verapdf.pdfa.validation.validators.JavaScriptEvaluator;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * PDF/A validation with veraPDF, registered for {@link java.util.ServiceLoader}. The document is
 * validated against the PDF/A flavour its XMP metadata declares; Factur-X requires part 3.
 * Thread-safe; checks run in parallel without a shared lock.
 *
 * <p>veraPDF compiles the JavaScript test of each PDF/A rule to a class with its own class loader
 * and caches it per thread ({@code JavaScriptEvaluator}), keyed by the rule text. The caches belong
 * to the thread that ran the check. {@link #check(byte[], boolean, PdfaScriptCache)} with
 * {@link PdfaScriptCache#CLEAR_AFTER_CHECK} releases them after every check, and
 * {@link #releaseThreadCaches()} at any time; both act on the calling thread only. They also clear
 * the rules compiled by other veraPDF validations on the same thread, which compile them again
 * when needed.
 *
 * <p>veraPDF runs only for a document of a supported extent, however this class is called. A PDF beyond
 * {@link Paniolo#maxPdfBytes()} is not parsed. {@code paniolo-facturx} looks at every other PDF first
 * ({@link FacturXSupport#checkBeforePdfa(byte[], AtomicLong)}). Another implementation of
 * {@link FacturXSupport} takes its place only if it enforces the limits
 * ({@link FacturXSupport#limitsPdfa()}). Without such an implementation, the PDF is not checked and has
 * the fatal finding {@code PDFA-NOT-CHECKED}. The PDF documents that are embedded in a PDF and checked
 * with it share its limits.
 *
 * <p>{@link DocumentWork} measures the fonts, the character maps and the references between the objects
 * of a document before the check. Documents beyond a limit get the fatal finding {@code PDFA-LIMIT}, which
 * says nothing about their conformance.
 */
public final class VeraPdfaSupport
    implements PdfaSupport {
  private static final System.Logger LOGGER             = System.getLogger(VeraPdfaSupport.class.getName());
  /**
   * Most embedded documents inside of each other.
   */
  private static final int           MAX_EMBEDDED_DEPTH = 3;
  /**
   * Most embedded documents that are checked with a document, at all depths.
   */
  static final         int           MAX_EMBEDDED       = 1_000;

  private final        Consumer<PDFAFlavour>              afterValidation;
  private final        Supplier<Optional<FacturXSupport>> facturX;

  static {
    VeraGreenfieldFoundryProvider.initialise();
  }

  /**
   * Creates the implementation; {@link java.util.ServiceLoader} calls it.
   */
  public VeraPdfaSupport() {
    this(flavour -> {
    });
  }

  /**
   * For tests: runs a step after veraPDF validated the document, when its rules are compiled.
   */
  VeraPdfaSupport(Consumer<PDFAFlavour> afterValidation) {
    this(afterValidation,
         () -> FacturXHolder.SUPPORT);
  }

  /**
   * For tests: also replaces the check that runs before veraPDF.
   */
  VeraPdfaSupport(Consumer<PDFAFlavour> afterValidation,
                  Supplier<Optional<FacturXSupport>> facturX) {
    this.afterValidation = afterValidation;
    this.facturX         = facturX;
  }

  /**
   * Releases the JavaScript rules veraPDF compiled and cached for the calling thread
   * ({@code JavaScriptEvaluator.clearScripts()}); later checks on the thread compile them again.
   * Safe to call with empty caches. The caches of other threads are not affected.
   */
  @Override
  public void releaseThreadCaches() {
    JavaScriptEvaluator.clearScripts();
  }

  /**
   * Looks up the check that runs before veraPDF once, on first use.
   */
  private static final class FacturXHolder {
    private static final Optional<FacturXSupport> SUPPORT = limiting(VeraPdfaSupport.class.getClassLoader());
  }

  /**
   * The first implementation that enforces the limits; others may be installed before it.
   */
  static Optional<FacturXSupport> limiting(ClassLoader loader) {
    return ServiceLoader.load(FacturXSupport.class,
                              loader)
                        .stream()
                        .map(ServiceLoader.Provider::get)
                        .filter(FacturXSupport::limitsPdfa)
                        .findFirst();
  }

  private static PDFAFlavour declaredFlavour(byte[] pdf)
      throws Exception {
    try (var parser = Foundries.defaultInstance()
                               .createParser(new ByteArrayInputStream(pdf))) {
      // getFlavour() fails when no flavour is declared; the list is empty then.
      var flavours = parser.getFlavours();
      return flavours == null || flavours.isEmpty() ?
             PDFAFlavour.NO_FLAVOUR :
             flavours.get(0);
    }
  }

  /**
   * Measures a document and the PDF documents that are embedded in it: except for PDF/A-3, veraPDF also
   * checks the embedded ones. All of them share the limits.
   *
   * @throws WorkBudget.UncheckableException if the extent of a document is not supported
   */
  private static void checkWork(byte[] pdf,
                                PDFAFlavour flavour,
                                Limits limits,
                                int depth)
      throws Exception {
    var embedded = new ArrayList<byte[]>();
    try (var parser = Foundries.defaultInstance()
                               .createParser(new ByteArrayInputStream(pdf),
                                             flavour)) {
      for (var file : DocumentWork.check(document(parser),
                                         limits.work())) {
        byte[] content = DocumentWork.read(file);
        if (isPdf(content)) {
          embedded.add(content);
        }
      }
    }
    for (byte[] content : embedded) {
      if (depth == MAX_EMBEDDED_DEPTH) {
        throw new WorkBudget.UncheckableException("its embedded documents are nested too deeply");
      }
      if (limits.documents()
                .decrementAndGet() < 0) {
        throw new WorkBudget.UncheckableException("it has more than " + MAX_EMBEDDED + " embedded documents");
      }
      var refused = limits.facturX()
                          .checkBeforePdfa(content,
                                           limits.contents());
      if (!refused.isEmpty()) {
        throw new EmbeddedException(refused.getFirst());
      }
      PDFAFlavour declared;
      try {
        declared = declaredFlavour(content);
      } catch (Exception e) {
        // veraPDF does not get further, either.
        continue;
      }
      if (declared != PDFAFlavour.NO_FLAVOUR) {
        checkWork(content,
                  declared,
                  limits,
                  depth + 1);
      }
    }
  }

  private static COSDocument document(PDFAParser parser) {
    return ((GFModelParser) parser).getPDDocument()
                                   .getDocument();
  }

  /**
   * Whether veraPDF can find the objects of a document in the content.
   */
  private static boolean isPdf(byte[] content) {
    return new String(content,
                      StandardCharsets.ISO_8859_1).contains("startxref");
  }

  /**
   * The finding for a document that veraPDF could not check because of its content, or empty if the
   * check failed for another reason. The memory for a large document may not be sufficient; veraPDF
   * partly wraps these errors in exceptions.
   */
  private static Optional<ValidationMessage> exhausted(Throwable failure) {
    int depth = 0;
    for (Throwable cause = failure; cause != null && depth < 20; cause = cause.getCause()) {
      if (cause instanceof StackOverflowError || cause instanceof LoopedException) {
        return Optional.of(message("PDFA-PARSE",
                                   Severity.FATAL,
                                   "The PDF cannot be parsed: its content is nested too deeply",
                                   ""));
      }
      if (cause instanceof OutOfMemoryError) {
        return Optional.of(message("PDFA-MEMORY",
                                   Severity.FATAL,
                                   "The PDF/A conformance could not be checked: the check needs more memory than is available",
                                   ""));
      }
      depth++;
    }
    return Optional.empty();
  }

  /**
   * One finding per failed rule; repeated failures of the same rule are counted.
   */
  private static List<ValidationMessage> failures(List<TestAssertion> assertions,
                                                  PDFAFlavour flavour) {
    Map<String, TestAssertion> first = new LinkedHashMap<>();
    Map<String, Integer>       count = new LinkedHashMap<>();
    for (TestAssertion assertion : assertions) {
      if (assertion.getStatus() != TestAssertion.Status.FAILED) {
        continue;
      }
      String rule = "PDFA-" +
                    flavour.getId()
                           .toUpperCase(java.util.Locale.ROOT) +
                    "-" +
                    assertion.getRuleId()
                             .getClause() +
                    "-" +
                    assertion.getRuleId()
                             .getTestNumber();
      first.putIfAbsent(rule,
                        assertion);
      count.merge(rule,
                  1,
                  Integer::sum);
    }
    var result = new ArrayList<ValidationMessage>();
    first.forEach((rule, assertion) -> {
      String text = assertion.getErrorMessage() != null &&
                    !assertion.getErrorMessage()
                              .isBlank() ?
                    assertion.getErrorMessage() :
                    assertion.getMessage();
      int times = count.get(rule);
      result.add(message(rule,
                         Severity.ERROR,
                         times > 1 ?
                         text + " (" + times + " occurrences)" :
                         text,
                         assertion.getLocation() == null ?
                         assertion.getLocationContext() :
                         assertion.getLocation()
                                  .getContext()));
    });
    return result;
  }

  private static ValidationMessage message(String rule,
                                           Severity severity,
                                           String text,
                                           String location) {
    return new ValidationMessage(rule,
                                 severity,
                                 text,
                                 location,
                                 ValidationMessage.Stage.PDF_A);
  }

  /**
   * Statistics of a veraPDF result: checks, failed checks, and failures per rule.
   */
  private static PdfaStatistics statistics(org.verapdf.pdfa.results.ValidationResult result,
                                           PDFAFlavour flavour) {
    var failedRules = new LinkedHashMap<String, Integer>();
    int failed      = 0;
    for (var entry : result.getFailedChecks()
                           .entrySet()) {
      failedRules.merge(entry.getKey()
                             .getClause() +
                        "-" +
                        entry.getKey()
                             .getTestNumber(),
                        entry.getValue(),
                        Integer::sum);
      failed += entry.getValue();
    }
    var details = result.getProfileDetails();
    return new PdfaStatistics(flavour.getId(),
                              details == null ?
                              null :
                              details.getName(),
                              result.isCompliant(),
                              result.getTotalAssertions(),
                              failed,
                              failedRules);
  }

  @Override
  public List<ValidationMessage> validate(byte[] pdf) {
    return check(pdf,
                 false).messages();
  }

  @Override
  public ValidationResult check(byte[] pdf,
                                boolean statistics) {
    Objects.requireNonNull(pdf,
                           "pdf");
    long           start    = System.nanoTime();
    var            findings = new ArrayList<ValidationMessage>();
    PdfaStatistics checked  = null;
    var before   = facturX.get()
                          .filter(FacturXSupport::limitsPdfa);
    var contents = new AtomicLong(FacturXSupport.MAX_PDFA_CONTENTS);
    var refused  = pdf.length > Paniolo.maxPdfBytes() ?
                   List.of(message("PDFA-LIMIT",
                                   Severity.FATAL,
                                   "The PDF is larger than " + Paniolo.maxPdfBytes() + " bytes (system property " + Paniolo.MAX_PDF_BYTES + "); its PDF/A conformance was not checked",
                                   "")) :
                   before.isEmpty() ?
                   List.of(message("PDFA-NOT-CHECKED",
                                   Severity.FATAL,
                                   "The PDF/A conformance was not checked: the limits for the PDF need paniolo-facturx on the classpath",
                                   "")) :
                   before.get()
                         .checkBeforePdfa(pdf,
                                          contents);
    if (!refused.isEmpty()) {
      return new ValidationResult("PDF/A",
                                  refused,
                                  null,
                                  statistics ?
                                  new ValidationStatistics(List.of(),
                                                           List.of()) :
                                  null);
    }
    try {
      PDFAFlavour declared = declaredFlavour(pdf);
      PDFAFlavour flavour  = declared;
      Integer part = declared == PDFAFlavour.NO_FLAVOUR || declared.getPart() == null ?
                     null :
                     declared.getPart()
                             .getPartNumber();
      if (part == null || part == 0) {
        findings.add(message("PDFA-NOT-DECLARED",
                             Severity.ERROR,
                             "The document does not declare PDF/A conformance in its XMP metadata (pdfaid); checked as PDF/A-3b",
                             "XMP pdfaid"));
        flavour = PDFAFlavour.PDFA_3_B;
      } else if (part != 3) {
        findings.add(message("PDFA-PART",
                             Severity.ERROR,
                             "Factur-X / ZUGFeRD requires PDF/A-3, but the document declares " + declared.getId(),
                             "XMP pdfaid:part"));
      }
      boolean alone = flavour.getPart()
                             .getPartNumber() == 3;
      if (!alone) {
        checkWork(pdf,
                  flavour,
                  new Limits(before.get(),
                             contents,
                             new WorkBudget(),
                             new AtomicLong(MAX_EMBEDDED)),
                  0);
      }
      try (var parser = Foundries.defaultInstance()
                                 .createParser(new ByteArrayInputStream(pdf),
                                               flavour)) {
        if (alone) {
          DocumentWork.check(document(parser),
                             new WorkBudget());
        }
        var result = Foundries.defaultInstance()
                              .createValidator(flavour,
                                               false)
                              .validate(parser);
        afterValidation.accept(flavour);
        findings.addAll(failures(result.getTestAssertions(),
                                 flavour));
        if (statistics) {
          checked = statistics(result,
                               flavour);
        }
      }
    } catch (WorkBudget.UncheckableException e) {
      findings.add(message("PDFA-LIMIT",
                           Severity.FATAL,
                           "The PDF/A conformance cannot be checked: " + e.getMessage(),
                           ""));
    } catch (EmbeddedException e) {
      findings.add(e.finding);
    } catch (EncryptedPdfException e) {
      findings.add(message("PDFA-ENCRYPTED",
                           Severity.FATAL,
                           "Encrypted documents cannot be PDF/A",
                           "/Encrypt"));
    } catch (ModelParsingException e) {
      findings.add(message("PDFA-PARSE",
                           Severity.FATAL,
                           "The PDF cannot be parsed: " + e.getMessage(),
                           ""));
    } catch (Exception | StackOverflowError | OutOfMemoryError e) {
      findings.add(exhausted(e).orElseThrow(() -> new IllegalStateException("PDF/A validation failed",
                                                                            e)));
    }
    LOGGER.log(System.Logger.Level.DEBUG,
               "PDF/A validation finished with {0} findings in {1} ms",
               findings.size(),
               (System.nanoTime() - start) / 1_000_000);
    return new ValidationResult("PDF/A",
                                findings,
                                null,
                                statistics ?
                                new ValidationStatistics(List.of(),
                                                         checked == null ?
                                                         List.of() :
                                                         List.of(checked)) :
                                null);
  }



  /**
   * What a document and the documents embedded in it may need together.
   *
   * @param facturX   the check that runs before veraPDF
   * @param contents  the bytes their contents may still expand to
   * @param work      the work for their fonts
   * @param documents the number of embedded documents that may follow
   */
  private record Limits(FacturXSupport facturX, AtomicLong contents, WorkBudget work, AtomicLong documents) {
  }



  /**
   * An embedded document that cannot be checked; the document that contains it cannot, either.
   */
  private static final class EmbeddedException
      extends Exception {
    private static final long serialVersionUID = 1L;

    private final transient ValidationMessage finding;

    private EmbeddedException(ValidationMessage refused) {
      super(refused.ruleId(),
            null,
            false,
            false);
      this.finding = message(refused.ruleId(),
                             refused.severity(),
                             "An embedded document: " + refused.message(),
                             refused.location());
    }
  }
}
