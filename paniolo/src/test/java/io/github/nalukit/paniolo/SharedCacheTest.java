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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedCacheTest {

  @Test
  @Timeout(30)
  void concurrentRequestsOfOneKeyCreateOnce() throws Exception {
    var cache    = new SharedCache<String, Object>(4,
                                                   1);
    var created  = new AtomicInteger();
    var release  = new CountDownLatch(1);
    var executor = Executors.newFixedThreadPool(8);
    try {
      var results = new ArrayList<Future<Object>>();
      for (int i = 0; i < 8; i++) {
        results.add(executor.submit(() -> cache.get("rules",
                                                     () -> {
                                                       created.incrementAndGet();
                                                       await(release);
                                                       return new Object();
                                                     })));
      }
      waitUntil(() -> cache.building() == 1);
      Thread.sleep(100);
      release.countDown();
      var first = results.get(0)
                         .get(10,
                              TimeUnit.SECONDS);
      for (var result : results) {
        assertSame(first,
                   result.get(10,
                              TimeUnit.SECONDS));
      }
      assertEquals(1,
                   created.get());
      assertEquals(1,
                   cache.creations());
      assertEquals(0,
                   cache.building());
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  @Timeout(30)
  void failedCreationReachesAllWaitersAndIsRetried() throws Exception {
    var cache    = new SharedCache<String, Object>(4,
                                                   1);
    var attempts = new AtomicInteger();
    var release  = new CountDownLatch(1);
    var executor = Executors.newFixedThreadPool(6);
    try {
      var results = new ArrayList<Future<Object>>();
      for (int i = 0; i < 6; i++) {
        results.add(executor.submit(() -> cache.get("broken",
                                                     () -> {
                                                       attempts.incrementAndGet();
                                                       await(release);
                                                       throw new IllegalStateException("rules cannot be compiled");
                                                     })));
      }
      waitUntil(() -> cache.building() == 1);
      Thread.sleep(100);
      release.countDown();
      for (var result : results) {
        var failure = assertThrows(ExecutionException.class,
                                   () -> result.get(10,
                                                    TimeUnit.SECONDS));
        assertInstanceOf(IllegalStateException.class,
                         failure.getCause());
        assertEquals("rules cannot be compiled",
                     failure.getCause()
                            .getMessage());
      }
      assertEquals(1,
                   attempts.get());
      assertEquals(0,
                   cache.building());
      assertEquals(0,
                   cache.size());
      // The slot is free again: a later creation succeeds, exactly once.
      var created = new AtomicInteger();
      var value   = cache.get("broken",
                              () -> {
                                created.incrementAndGet();
                                return "compiled";
                              });
      assertEquals("compiled",
                   value);
      assertEquals("compiled",
                   cache.get("broken",
                             () -> {
                               created.incrementAndGet();
                               return "again";
                             }));
      assertEquals(1,
                   created.get());
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  @Timeout(30)
  void differentKeysAreCreatedWithinTheLimit() throws Exception {
    for (int limit = 1; limit <= 3; limit++) {
      var cache    = new SharedCache<Integer, Object>(16,
                                                      limit);
      var executor = Executors.newFixedThreadPool(12);
      try {
        var results = new ArrayList<Future<Object>>();
        for (int i = 0; i < 12; i++) {
          int key = i;
          results.add(executor.submit(() -> cache.get(key,
                                                      () -> {
                                                        sleep(20);
                                                        return key;
                                                      })));
        }
        for (var result : results) {
          result.get(10,
                     TimeUnit.SECONDS);
        }
        assertEquals(12,
                     cache.creations());
        assertTrue(cache.maxConcurrentCreations() <= limit,
                   "limit " + limit + ", observed " + cache.maxConcurrentCreations());
      } finally {
        executor.shutdownNow();
      }
    }
  }

  @Test
  @Timeout(30)
  void cachedValuesAreReadWhileAnotherIsCreated() throws Exception {
    var cache = new SharedCache<String, Object>(4,
                                                1);
    var ready = cache.get("ready",
                          () -> "ready");
    var release  = new CountDownLatch(1);
    var executor = Executors.newSingleThreadExecutor();
    try {
      var slow = executor.submit(() -> cache.get("slow",
                                                 () -> {
                                                   await(release);
                                                   return "slow";
                                                 }));
      waitUntil(() -> cache.building() == 1);
      // The only compilation slot is taken, reading a cached value does not wait for it.
      assertSame(ready,
                 cache.get("ready",
                           () -> {
                             throw new AssertionError("must not be created again");
                           }));
      release.countDown();
      assertEquals("slow",
                   slow.get(10,
                            TimeUnit.SECONDS));
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  @Timeout(10)
  void nestedRequestIsRejectedInsteadOfDeadlocking() {
    var cache   = new SharedCache<String, Object>(4,
                                                  1);
    var failure = assertThrows(IllegalStateException.class,
                               () -> cache.get("outer",
                                               () -> cache.get("inner",
                                                               () -> "inner")));
    assertTrue(failure.getMessage()
                      .contains("inner"),
               failure.getMessage());
    assertEquals(0,
                 cache.building());
    assertEquals("outer",
                 cache.get("outer",
                           () -> "outer"));
  }

  @Test
  void leastRecentlyUsedValueIsDroppedBeyondTheCapacity() throws Exception {
    var cache = new SharedCache<Integer, Object>(3,
                                                 1);
    for (int i = 0; i < 3; i++) {
      int key = i;
      cache.get(key,
                () -> "value " + key);
      Thread.sleep(5);
    }
    // 0 is used again, so 1 is now the least recently used.
    cache.get(0,
              () -> {
                throw new AssertionError("held");
              });
    Thread.sleep(5);
    cache.get(3,
              () -> "value 3");
    assertEquals(3,
                 cache.size());
    assertTrue(cache.contains(0));
    assertFalse(cache.contains(1));
    assertTrue(cache.contains(2));
    assertTrue(cache.contains(3));
    assertEquals(1,
                 cache.evictions());
  }

  @Test
  void sizeAndRegistryStayBoundedWithManyKeys() {
    var cache = new SharedCache<Integer, Object>(5,
                                                 1);
    for (int i = 0; i < 1_000; i++) {
      int key = i;
      cache.get(key,
                () -> "value " + key);
      assertTrue(cache.size() <= 5);
    }
    assertEquals(5,
                 cache.size());
    assertEquals(0,
                 cache.building());
    assertEquals(995,
                 cache.evictions());
    assertTrue(cache.droppedSize() <= 20,
               "dropped: " + cache.droppedSize());
  }

  @Test
  void droppedValueIsTakenBackWhileReferencedAndCreatedAgainAfterReclaim() throws Exception {
    var cache   = new SharedCache<Integer, Object>(1,
                                                   1);
    var created = new AtomicInteger();
    var first   = cache.get(1,
                            () -> {
                              created.incrementAndGet();
                              return new Object();
                            });
    Thread.sleep(5);
    cache.get(2,
              () -> "two");
    assertFalse(cache.contains(1));
    assertSame(first,
               cache.get(1,
                         () -> {
                           created.incrementAndGet();
                           return new Object();
                         }));
    assertEquals(1,
                 created.get());
    assertEquals(1,
                 cache.restorations());
    // Reclaimed by the garbage collector: created again, exactly once.
    Thread.sleep(5);
    cache.get(2,
              () -> "two");
    Thread.sleep(5);
    cache.get(3,
              () -> "three");
    cache.forgetDropped();
    var again = cache.get(1,
                          () -> {
                            created.incrementAndGet();
                            return new Object();
                          });
    assertEquals(2,
                 created.get());
    assertSame(again,
               cache.get(1,
                         () -> {
                           throw new AssertionError("held");
                         }));
  }

  @Test
  void rejectsInvalidLimits() {
    assertThrows(IllegalArgumentException.class,
                 () -> new SharedCache<>(0,
                                         1));
    assertThrows(IllegalArgumentException.class,
                 () -> new SharedCache<>(1,
                                         0));
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(10,
                       TimeUnit.SECONDS)) {
        throw new IllegalStateException("not released");
      }
    } catch (InterruptedException e) {
      Thread.currentThread()
            .interrupt();
      throw new IllegalStateException(e);
    }
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread()
            .interrupt();
      throw new IllegalStateException(e);
    }
  }

  private static void waitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (!condition.getAsBoolean()) {
      if (System.nanoTime() > end) {
        throw new AssertionError("condition not reached");
      }
      Thread.sleep(5);
    }
  }

}
