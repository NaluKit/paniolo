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
package io.github.nalukit.paniolo;

import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.rules.xrechnung.XrechnungRules;
import io.github.nalukit.paniolo.validation.ValidationResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.validation.ValidationMessage;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validators of the packaged rules are shared between separately built instances, without mixing
 * configurations or holding on to instances and results.
 */
class SharedValidatorsTest {

  /**
   * Valid XRechnung invoice (UBL), valid XRechnung credit note (CII) and a CII invoice that does not
   * state XRechnung, which is checked with the original EN 16931 severities.
   */
  private static List<byte[]> documents;
  private static List<ValidationResult> expected;

  @BeforeAll
  static void documents() {
    var paniolo = Paniolo.create();
    documents = List.of(paniolo.toBytes(TestInvoices.invoice(InvoiceTypeCode.CODE_380,
                                                             "SHARED-1"),
                                        InvoiceSyntax.UBL),
                        paniolo.toBytes(TestInvoices.invoice(InvoiceTypeCode.CODE_381,
                                                             "SHARED-2"),
                                        InvoiceSyntax.CII),
                        plainEn16931());
    expected  = documents.stream()
                         .map(paniolo::validate)
                         .toList();
    assertTrue(expected.get(0)
                       .isValid(),
               expected.get(0)
                       .messages()
                       .toString());
    assertTrue(expected.get(1)
                       .isValid(),
               expected.get(1)
                       .messages()
                       .toString());
  }

  private static byte[] plainEn16931() {
    try (var in = SharedValidatorsTest.class.getResourceAsStream("/regression/severity/CONTROL-CII-CII-SR-465.xml")) {
      return in.readAllBytes();
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
  }

  @Test
  @Timeout(60)
  void eightColdInstancesCompileEachValidatorOnce() throws Exception {
    var cache = Paniolo.sharedValidators();
    cache.clear();
    var sequential = Paniolo.create();
    for (var document : documents) {
      sequential.validate(document);
    }
    long distinct = cache.creations();
    assertEquals(distinct,
                 cache.size());
    assertTrue(distinct >= 2,
               "distinct validators: " + distinct);

    cache.clear();
    var instances = new ArrayList<Paniolo>();
    for (int i = 0; i < 8; i++) {
      instances.add(Paniolo.builder()
                           .calculationCheck(false)
                           .build());
    }
    var start    = new CountDownLatch(1);
    var executor = Executors.newFixedThreadPool(instances.size());
    try {
      var jobs = new ArrayList<Future<List<ValidationResult>>>();
      for (var instance : instances) {
        jobs.add(executor.submit(() -> {
          assertTrue(start.await(10,
                                 TimeUnit.SECONDS));
          var results = new ArrayList<ValidationResult>();
          for (int round = 0; round < 3; round++) {
            for (var document : documents) {
              results.add(instance.validate(document));
            }
          }
          return results;
        }));
      }
      start.countDown();
      for (var job : jobs) {
        var results = job.get(60,
                              TimeUnit.SECONDS);
        for (int i = 0; i < results.size(); i++) {
          assertSameFindings(expected.get(i % documents.size()),
                             results.get(i));
        }
      }
    } finally {
      executor.shutdownNow();
    }
    assertEquals(distinct,
                 cache.creations(),
                 "one compilation per distinct validator, not one per instance");
    assertEquals(distinct,
                 cache.size());
    assertEquals(0,
                 cache.building());
    assertTrue(cache.maxConcurrentCreations() <= Paniolo.validatorCompilationLimit());
  }

  @Test
  void ruleStatisticsAreNotShared() {
    var cache   = Paniolo.sharedValidators();
    var plain   = Paniolo.create();
    var counted = Paniolo.builder()
                         .ruleStatistics(true)
                         .build();
    var document = documents.get(0);
    var without  = plain.validate(document);
    var with     = counted.validate(document);
    var again    = plain.validate(document);
    assertNull(without.statistics());
    assertNull(again.statistics());
    assertNotNull(with.statistics());
    assertSameFindings(without,
                       with);
    long statisticsKeys = cache.sharedKeys()
                               .stream()
                               .filter(Paniolo.SharedValidatorKey::ruleStatistics)
                               .count();
    assertTrue(statisticsKeys >= 1);
    assertTrue(cache.sharedKeys()
                    .stream()
                    .anyMatch(key -> !key.ruleStatistics()));
  }

  @Test
  void severityModesAreNotShared() {
    var paniolo = Paniolo.create();
    // The plain EN 16931 invoice is checked with the original EN 16931 severities, the others
    // with the XRechnung severities: both kinds of validators are held side by side.
    for (int round = 0; round < 2; round++) {
      for (int i = 0; i < documents.size(); i++) {
        assertSameFindings(expected.get(i),
                           paniolo.validate(documents.get(i)));
      }
    }
    var keys = Paniolo.sharedValidators()
                      .sharedKeys()
                      .stream()
                      .map(key -> key.key()
                                     .toString())
                      .toList();
    assertTrue(keys.stream()
                   .anyMatch(key -> key.contains("mode=XRECHNUNG")),
               keys.toString());
    assertTrue(keys.stream()
                   .anyMatch(key -> key.contains("EN16931")),
               keys.toString());
  }

  @Test
  @Timeout(120)
  void configuredRulesAreCompiledPerInstance(@TempDir Path directory) {
    var cache  = Paniolo.sharedValidators();
    var rules  = XrechnungRules.bundle(directory.resolve("xrechnung"));
    var shared = Paniolo.create();
    shared.validate(documents.get(0));
    long before = cache.creations();
    var first   = Paniolo.builder()
                         .rules(rules)
                         .build();
    var second  = Paniolo.builder()
                         .rules(rules)
                         .build();
    assertSameFindings(expected.get(0),
                       first.validate(documents.get(0)));
    assertSameFindings(expected.get(0),
                       second.validate(documents.get(0)));
    assertEquals(before,
                 cache.creations(),
                 "configured rules must not enter the shared cache");
  }

  @Test
  @Timeout(120)
  void discardedInstancesDoNotGrowTheCache() {
    var cache = Paniolo.sharedValidators();
    var document = documents.get(0);
    Paniolo.create()
           .validate(document);
    long creations = cache.creations();
    int  size      = cache.size();
    for (int i = 0; i < 1_000; i++) {
      assertTrue(Paniolo.builder()
                        .calculationCheck(false)
                        .build()
                        .validate(document)
                        .isValid());
    }
    assertEquals(creations,
                 cache.creations());
    assertEquals(size,
                 cache.size());
    assertEquals(0,
                 cache.building());
  }

  @Test
  @Timeout(60)
  void cacheDoesNotHoldInstancesOrResults() throws Exception {
    var instance = Paniolo.create();
    var result   = instance.validate(documents.get(0));
    var report   = result.toXml();
    var instanceReference = new WeakReference<>(instance);
    var resultReference   = new WeakReference<>(result);
    var reportReference   = new WeakReference<>(report);
    assertFalse(Paniolo.sharedValidators()
                       .sharedKeys()
                       .isEmpty());
    instance = null;
    result   = null;
    report   = null;
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
    while (instanceReference.get() != null || resultReference.get() != null || reportReference.get() != null) {
      if (System.nanoTime() > end) {
        throw new AssertionError("still reachable: instance " + (instanceReference.get() != null) + ", result " + (resultReference.get() != null) + ", report " + (reportReference.get() != null));
      }
      System.gc();
      Thread.sleep(50);
    }
  }

  @Test
  @Timeout(120)
  void ruleRevisionsAreKeptApartInParallel() throws Exception {
    var current = documents.get(0);
    var older   = olderVersion(InvoiceSyntax.CII,
                               InvoiceTypeCode.CODE_381,
                               "2.3");
    var oldest  = olderVersion(InvoiceSyntax.UBL,
                               InvoiceTypeCode.CODE_381,
                               "2.0");
    var reference = Paniolo.create();
    var expectedCurrent = reference.validate(current);
    var expectedOlder   = reference.validate(older);
    var expectedOldest  = reference.validate(oldest);
    assertTrue(expectedOlder.profileName()
                            .endsWith(", XRechnung 2.3.1"),
               expectedOlder.profileName());
    assertTrue(expectedOldest.profileName()
                             .endsWith(", XRechnung 2.0.1"),
               expectedOldest.profileName());
    assertFalse(expectedCurrent.profileName()
                               .contains(", XRechnung 2."),
                expectedCurrent.profileName());

    Paniolo.sharedValidators()
           .clear();
    // Eight separate instances validate the three revisions in parallel, each in another order.
    var documents = List.of(current,
                            older,
                            oldest);
    var expected  = List.of(expectedCurrent,
                            expectedOlder,
                            expectedOldest);
    var jobs = new ArrayList<Callable<Void>>();
    for (int worker = 0; worker < 8; worker++) {
      var instance = Paniolo.builder()
                            .calculationCheck(false)
                            .build();
      int offset = worker;
      jobs.add(() -> {
        for (int round = 0; round < 6; round++) {
          int index = (offset + round) % documents.size();
          assertSameFindings(expected.get(index),
                             instance.validate(documents.get(index)));
        }
        return null;
      });
    }
    runAll(jobs);
    var keys = Paniolo.sharedValidators()
                      .sharedKeys()
                      .stream()
                      .map(key -> key.key()
                                     .toString())
                      .toList();
    assertTrue(keys.stream()
                   .anyMatch(key -> key.startsWith("OlderXrechnungKey") && key.contains("version=2.3")),
               keys.toString());
    assertTrue(keys.stream()
                   .anyMatch(key -> key.startsWith("OlderXrechnungKey") && key.contains("version=2.0")),
               keys.toString());
    assertTrue(keys.stream()
                   .anyMatch(key -> key.startsWith("ValidatorKey")),
               keys.toString());
    assertEquals(keys.size(),
                 Paniolo.sharedValidators()
                        .creations(),
                 "each revision compiled once for all instances");
  }

  @Test
  @Timeout(180)
  void equallyNamedRuleDirectoriesWithDifferentRulesAreKeptApart(@TempDir Path directory) throws Exception {
    var original = XrechnungRules.bundle(directory.resolve("a")
                                                  .resolve("xrechnung"));
    var changed  = XrechnungRules.bundle(directory.resolve("b")
                                                  .resolve("xrechnung"));
    assertEquals(original.getFileName(),
                 changed.getFileName());
    // The second directory carries other rules: the text of BR-DE-15 differs.
    String marker = "[BR-DE-15] CHANGED RULES";
    try (var files = Files.walk(changed)) {
      var stylesheets = files.filter(file -> file.getFileName()
                                                 .toString()
                                                 .startsWith("XRechnung-") && file.toString()
                                                                                  .endsWith("-validation.xsl"))
                             .toList();
      assertFalse(stylesheets.isEmpty());
      for (var stylesheet : stylesheets) {
        var text = Files.readString(stylesheet,
                                    StandardCharsets.UTF_8);
        assertTrue(text.contains("[BR-DE-15]"),
                   stylesheet.toString());
        Files.writeString(stylesheet,
                          text.replace("[BR-DE-15]",
                                       marker),
                          StandardCharsets.UTF_8);
      }
    }
    var withoutBuyerReference = Paniolo.create()
                                       .toBytes(TestInvoices.builder(InvoiceTypeCode.CODE_380,
                                                                     "SHARED-DIRS")
                                                            .buyerReference(null)
                                                            .build(),
                                                InvoiceSyntax.UBL);
    long shared = Paniolo.sharedValidators()
                         .creations();
    var jobs = new ArrayList<Callable<Void>>();
    for (int worker = 0; worker < 8; worker++) {
      boolean useChanged = worker % 2 == 1;
      var instance = Paniolo.builder()
                            .rules(useChanged ?
                                   changed :
                                   original)
                            .build();
      jobs.add(() -> {
        for (int round = 0; round < 3; round++) {
          var result = instance.validate(withoutBuyerReference);
          assertFalse(result.isValid());
          var texts = result.messages()
                            .stream()
                            .filter(message -> "BR-DE-15".equals(message.ruleId()))
                            .map(ValidationMessage::message)
                            .toList();
          assertFalse(texts.isEmpty(),
                      result.messages()
                            .toString());
          for (var text : texts) {
            assertEquals(useChanged,
                         text.contains("CHANGED RULES"),
                         text);
          }
        }
        return null;
      });
    }
    runAll(jobs);
    assertEquals(shared,
                 Paniolo.sharedValidators()
                        .creations(),
                 "configured rules must not enter the shared cache");
  }

  private static byte[] olderVersion(InvoiceSyntax syntax,
                                     InvoiceTypeCode type,
                                     String version) {
    var paniolo = Paniolo.create();
    return paniolo.toXml(TestInvoices.invoice(type,
                                              "SHARED-V-" + version),
                         syntax)
                  .replace(ProcessControl.XRECHNUNG_3,
                           "urn:cen.eu:en16931:2017#compliant#urn:xoev-de:kosit:standard:xrechnung_" + version)
                  .getBytes(StandardCharsets.UTF_8);
  }

  private static void runAll(List<Callable<Void>> jobs) throws Exception {
    var start    = new CountDownLatch(1);
    var executor = Executors.newFixedThreadPool(jobs.size());
    try {
      var futures = new ArrayList<Future<Void>>();
      for (var job : jobs) {
        futures.add(executor.submit(() -> {
          assertTrue(start.await(10,
                                 TimeUnit.SECONDS));
          return job.call();
        }));
      }
      start.countDown();
      for (var future : futures) {
        future.get(120,
                   TimeUnit.SECONDS);
      }
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void defaultCapacityFollowsTheHeap() {
    long mib = 1024L * 1024;
    assertEquals(4,
                 Paniolo.defaultValidatorCacheCapacity(128 * mib));
    assertEquals(8,
                 Paniolo.defaultValidatorCacheCapacity(512 * mib));
    assertEquals(32,
                 Paniolo.defaultValidatorCacheCapacity(2048 * mib));
    assertEquals(32,
                 Paniolo.defaultValidatorCacheCapacity(64 * 1024 * mib));
    assertEquals(32,
                 Paniolo.defaultValidatorCacheCapacity(Long.MAX_VALUE));
    assertTrue(Paniolo.validatorCacheCapacity() >= 4);
    assertTrue(Paniolo.validatorCompilationLimit() >= 1);
  }

  private static void assertSameFindings(ValidationResult expected,
                                         ValidationResult actual) {
    assertEquals(expected.isValid(),
                 actual.isValid());
    assertEquals(expected.profileName(),
                 actual.profileName());
    assertEquals(expected.messages(),
                 actual.messages());
  }

}
