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

import java.lang.ref.SoftReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * A bounded cache of expensive, immutable and thread-safe values that several owners share, such as
 * the compiled validators of the packaged rules used by all {@link Paniolo} instances of a class
 * loader.
 *
 * <ul>
 *   <li>At most {@link #capacity()} values are held, strongly, so the garbage collector does not
 *       discard values that are in use. When a new value exceeds the capacity, the value used least
 *       recently is dropped.</li>
 *   <li>Dropped values stay referenced softly, for at most four times the capacity of keys: while
 *       the heap has room they are taken back instead of created again; under memory pressure the
 *       garbage collector reclaims them.</li>
 *   <li>A value is created at most once at a time per key; other callers of the same key wait for
 *       that creation and receive its value or its failure.</li>
 *   <li>At most {@link #compilationLimit()} values of different keys are created at the same time,
 *       so the temporary memory of several creations does not add up.</li>
 *   <li>A failed creation is not remembered; the next call tries again.</li>
 *   <li>Reading a cached value takes no lock.</li>
 * </ul>
 *
 * <p>A creation must not request another value of the same cache: with a compilation limit of one it
 * would wait forever for itself, so such a request is rejected with an
 * {@link IllegalStateException}.
 *
 * @param <K> the key type, with value equality
 * @param <V> the value type
 */
final class SharedCache<K, V> {

  /**
   * Accesses within this many nanoseconds do not update the last use again, which keeps frequent
   * reads of the same value from writing to shared memory every time.
   */
  private static final long                                  TOUCH_INTERVAL = 1_000_000L;
  /**
   * Dropped values are kept softly for at most this many times the capacity of keys.
   */
  private static final int                                   DROPPED_PER_CAPACITY = 4;
  /**
   * Values dropped beyond the capacity, held softly with the oldest first: the garbage collector
   * may reclaim them, but while the heap has room they are taken back instead of created again.
   * Guarded by {@link #evictionLock}.
   */
  private final        LinkedHashMap<K, SoftReference<V>>     dropped        = new LinkedHashMap<>();
  private final        AtomicLong                            restorations   = new AtomicLong();
  private final        int                                   capacity;
  private final        int                                   compilationLimit;
  private final        Semaphore                             compilationSlots;
  private final        Map<K, Entry<V>>                      entries        = new ConcurrentHashMap<>();
  private final        Map<K, CompletableFuture<V>>          building       = new ConcurrentHashMap<>();
  private final        ThreadLocal<SharedCache<?, ?>>        creating       = new ThreadLocal<>();
  private final        Object                                evictionLock   = new Object();
  private final        AtomicInteger                         running        = new AtomicInteger();
  private final        AtomicInteger                         maxRunning     = new AtomicInteger();
  private final        AtomicLong                            creations      = new AtomicLong();
  private final        AtomicLong                            evictions      = new AtomicLong();

  /**
   * Creates an empty cache.
   *
   * @param capacity         the number of values held, at least 1
   * @param compilationLimit the number of values created at the same time, at least 1
   */
  SharedCache(int capacity,
              int compilationLimit) {
    if (capacity < 1) {
      throw new IllegalArgumentException("capacity must be at least 1: " + capacity);
    }
    if (compilationLimit < 1) {
      throw new IllegalArgumentException("compilation limit must be at least 1: " + compilationLimit);
    }
    this.capacity         = capacity;
    this.compilationLimit = compilationLimit;
    this.compilationSlots = new Semaphore(compilationLimit,
                                          true);
  }

  /**
   * Returns the value of the key, creating it if it is not held.
   *
   * @param key     the key
   * @param creator creates the value; it must not return null
   * @return the value
   * @throws IllegalStateException if called while this thread creates a value of this cache
   */
  V get(K key,
        Supplier<? extends V> creator) {
    Objects.requireNonNull(key,
                           "key");
    var entry = entries.get(key);
    if (entry != null) {
      return entry.use();
    }
    if (creating.get() == this) {
      throw new IllegalStateException("A value of the shared cache was requested while another one is created: " + key);
    }
    var future  = new CompletableFuture<V>();
    var running = building.putIfAbsent(key,
                                       future);
    if (running != null) {
      return await(running);
    }
    try {
      // Another thread may have stored the value between the first look-up and the registration.
      entry = entries.get(key);
      V value = entry != null ?
                entry.use() :
                restore(key);
      if (value == null) {
        value = create(key,
                       creator);
      }
      future.complete(value);
      return value;
    } catch (RuntimeException | Error e) {
      future.completeExceptionally(e);
      throw e;
    } finally {
      building.remove(key,
                      future);
    }
  }

  private V create(K key,
                   Supplier<? extends V> creator) {
    compilationSlots.acquireUninterruptibly();
    creating.set(this);
    maxRunning.accumulateAndGet(running.incrementAndGet(),
                                Math::max);
    V value;
    try {
      value = Objects.requireNonNull(creator.get(),
                                     "created value");
      creations.incrementAndGet();
    } finally {
      running.decrementAndGet();
      creating.remove();
      compilationSlots.release();
    }
    store(key,
          value);
    return value;
  }

  /**
   * Takes a dropped value back from the soft references if the garbage collector kept it.
   */
  private V restore(K key) {
    synchronized (evictionLock) {
      var reference = dropped.remove(key);
      V   value     = reference == null ?
                      null :
                      reference.get();
      if (value != null) {
        restorations.incrementAndGet();
        store(key,
              value);
      }
      return value;
    }
  }

  private void store(K key,
                     V value) {
    synchronized (evictionLock) {
      entries.put(key,
                  new Entry<>(value));
      dropped.remove(key);
      while (entries.size() > capacity) {
        Map.Entry<K, Entry<V>> eldest = null;
        for (var candidate : entries.entrySet()) {
          if (!candidate.getKey()
                        .equals(key) && (eldest == null || candidate.getValue().lastUse - eldest.getValue().lastUse < 0)) {
            eldest = candidate;
          }
        }
        if (eldest == null) {
          break;
        }
        entries.remove(eldest.getKey());
        evictions.incrementAndGet();
        dropped.put(eldest.getKey(),
                    new SoftReference<>(eldest.getValue().value));
      }
      dropped.values()
             .removeIf(reference -> reference.get() == null);
      var oldest = dropped.keySet()
                          .iterator();
      while (dropped.size() > droppedCapacity()) {
        oldest.next();
        oldest.remove();
      }
    }
  }

  private int droppedCapacity() {
    return capacity * DROPPED_PER_CAPACITY;
  }

  private static <V> V await(CompletableFuture<V> future) {
    try {
      return future.join();
    } catch (CompletionException e) {
      var cause = e.getCause();
      if (cause instanceof RuntimeException runtime) {
        throw runtime;
      }
      if (cause instanceof Error error) {
        throw error;
      }
      throw e;
    }
  }

  /**
   * The number of values held.
   */
  int capacity() {
    return capacity;
  }

  /**
   * The number of values created at the same time.
   */
  int compilationLimit() {
    return compilationLimit;
  }

  /**
   * The number of values held now.
   */
  int size() {
    return entries.size();
  }

  /**
   * Whether a value of the key is held now.
   */
  boolean contains(K key) {
    return entries.containsKey(key);
  }

  /**
   * The keys of the values held now.
   */
  java.util.Set<K> sharedKeys() {
    return java.util.Set.copyOf(entries.keySet());
  }

  /**
   * The number of creations in progress or awaited now.
   */
  int building() {
    return building.size();
  }

  /**
   * The number of successful creations since the cache was created or last cleared.
   */
  long creations() {
    return creations.get();
  }

  /**
   * The number of values dropped because the capacity was exceeded.
   */
  long evictions() {
    return evictions.get();
  }

  /**
   * The number of dropped values that were taken back from the soft references instead of created.
   */
  long restorations() {
    return restorations.get();
  }

  /**
   * The number of dropped values referenced softly now, cleared references included.
   */
  int droppedSize() {
    synchronized (evictionLock) {
      return dropped.size();
    }
  }

  /**
   * Drops the soft references to dropped values, as the garbage collector would under memory
   * pressure. For tests.
   */
  void forgetDropped() {
    synchronized (evictionLock) {
      dropped.clear();
    }
  }

  /**
   * The highest number of creations that ran at the same time.
   */
  int maxConcurrentCreations() {
    return maxRunning.get();
  }

  /**
   * Drops all values and resets the counters; creations in progress are not affected. For tests.
   */
  void clear() {
    synchronized (evictionLock) {
      entries.clear();
      dropped.clear();
      restorations.set(0);
      creations.set(0);
      evictions.set(0);
      maxRunning.set(0);
    }
  }

  private static final class Entry<V> {

    private final    V    value;
    private volatile long lastUse = System.nanoTime();

    private Entry(V value) {
      this.value = value;
    }

    private V use() {
      long now = System.nanoTime();
      if (now - lastUse > TOUCH_INTERVAL) {
        lastUse = now;
      }
      return value;
    }

  }

}
