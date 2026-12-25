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

import io.github.nalukit.paniolo.model.Invoice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.function.Executable;
import tools.jackson.core.JsonToken;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.core.exc.StreamConstraintsException;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The size of a JSON document in bytes and tokens, at the limit and one beyond, for every way to read it.
 */
@Timeout(value = 60, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class JsonLimitsTest {
  /**
   * Characters with 1, 2, 3, and 4 bytes, so characters and bytes differ.
   */
  private static final String TEXT  = PanioloJson.create()
                                                 .toJson(PanioloJsonTest.invoice())
                                                 .replaceFirst("\"number\":\"[^\"]*\"",
                                                               "\"number\":\"R-\u00e4\u20ac\ud83d\ude00\"");
  private static final byte[] BYTES = TEXT.getBytes(StandardCharsets.UTF_8);

  @AfterEach
  void restoreTheDefaults() {
    System.clearProperty(JsonLimits.MAX_BYTES);
    System.clearProperty(JsonLimits.MAX_TOKENS);
  }

  /**
   * Counts what is read from it; after its content it ends or repeats a blank without end.
   */
  private static final class Counting
      extends InputStream {
    private final byte[]  content;
    private final boolean endless;
    private       int     read;
    private       boolean closed;

    private Counting(byte[] content,
                     boolean endless) {
      this.content = content;
      this.endless = endless;
    }

    @Override
    public int read() {
      if (read >= content.length && !endless) {
        return -1;
      }
      int next = read < content.length ?
                 content[read] & 0xFF :
                 ' ';
      read++;
      return next;
    }

    @Override
    public void close() {
      closed = true;
    }
  }

  private static List<Function<PanioloJson, Invoice>> overloads() {
    return List.of(json -> json.read(TEXT,
                                     Invoice.class),
                   json -> json.read(BYTES,
                                     Invoice.class),
                   json -> json.read(new ByteArrayInputStream(BYTES),
                                     Invoice.class));
  }

  private static JsonLimits limits(long bytes,
                                   long tokens) {
    return new JsonLimits(bytes,
                          tokens);
  }

  private static int tokens(String json) {
    try (var parser = new JsonFactory().createParser(tools.jackson.core.ObjectReadContext.empty(),
                                                     json)) {
      int count = 0;
      for (JsonToken token = parser.nextToken(); token != null; token = parser.nextToken()) {
        count++;
      }
      return count;
    }
  }

  private static void assertRejected(String message,
                                     Executable call) {
    assertEquals(message,
                 assertThrows(IllegalArgumentException.class,
                              call).getMessage());
  }

  @Test
  void bytesAreCountedInUtf8() {
    assertTrue(BYTES.length > TEXT.length());
    Invoice expected = PanioloJson.create()
                                  .read(TEXT,
                                        Invoice.class);
    for (var read : overloads()) {
      assertEquals(expected,
                   read.apply(PanioloJson.create(limits(BYTES.length,
                                                        JsonLimits.DEFAULT_MAX_TOKENS))));
      var smaller = PanioloJson.create(limits(BYTES.length - 1,
                                              JsonLimits.DEFAULT_MAX_TOKENS));
      assertRejected("The JSON is larger than " + (BYTES.length - 1) + " bytes",
                     () -> read.apply(smaller));
    }
  }

  @Test
  void whiteSpaceAfterTheDocumentCounts() {
    var    json   = PanioloJson.create(limits(BYTES.length,
                                              JsonLimits.DEFAULT_MAX_TOKENS));
    String longer = TEXT + " ";
    byte[] bytes  = longer.getBytes(StandardCharsets.UTF_8);
    for (Executable call : List.<Executable>of(() -> json.read(longer,
                                                               Invoice.class),
                                               () -> json.read(bytes,
                                                               Invoice.class),
                                               () -> json.read(new ByteArrayInputStream(bytes),
                                                               Invoice.class))) {
      assertRejected("The JSON is larger than " + BYTES.length + " bytes",
                     call);
    }
  }

  @Test
  void tokensAreCounted() {
    int tokens = tokens(TEXT);
    for (var read : overloads()) {
      read.apply(PanioloJson.create(limits(BYTES.length,
                                           tokens)));
      var smaller = PanioloJson.create(limits(BYTES.length,
                                              tokens - 1));
      assertRejected("The JSON has more than " + (tokens - 1) + " tokens",
                     () -> read.apply(smaller));
    }
  }

  @Test
  void aStreamIsReadUpToOneByteBeyondTheLimitAndNotClosed() {
    int limit = BYTES.length + 20_000;
    var json  = PanioloJson.create(limits(limit,
                                          JsonLimits.DEFAULT_MAX_TOKENS));
    var endless = new Counting(BYTES,
                               true);
    assertRejected("The JSON is larger than " + limit + " bytes",
                   () -> json.read(endless,
                                   Invoice.class));
    assertEquals(limit + 1,
                 endless.read);
    assertFalse(endless.closed);

    var complete = new Counting(BYTES,
                                false);
    json.read(complete,
              Invoice.class);
    assertFalse(complete.closed);
  }

  @Test
  void anIoErrorIsNoSizeError() {
    var failure = new IOException("connection lost");
    var failing = new InputStream() {
      private int read;

      @Override
      public int read()
          throws IOException {
        if (read == 100) {
          throw failure;
        }
        return BYTES[read++];
      }
    };
    var json = PanioloJson.create(limits(BYTES.length,
                                         JsonLimits.DEFAULT_MAX_TOKENS));
    assertSame(failure,
               assertThrows(UncheckedIOException.class,
                            () -> json.read(failing,
                                            Invoice.class)).getCause());
  }

  /**
   * The document ends after the limit, but nothing behind it is looked at.
   */
  @Test
  void aLargeDocumentIsNotReadCompletely() {
    var    json  = PanioloJson.create(limits(1_000_000,
                                             1_000));
    String lines = "{\"lines\":[" + "{},".repeat(5_000) + "broken";
    assertRejected("The JSON has more than 1000 tokens",
                   () -> json.read("{\"unread\":" + lines,
                                   Object.class));
  }

  @Test
  void theDefaultsComeFromTheSystemProperties() {
    assertEquals(limits(104_857_600,
                        5_000_000),
                 JsonLimits.defaults());
    System.setProperty(JsonLimits.MAX_BYTES,
                       "10");
    System.setProperty(JsonLimits.MAX_TOKENS,
                       " 20 ");
    assertEquals(limits(10,
                        20),
                 JsonLimits.defaults());
    assertRejected("The JSON is larger than 10 bytes",
                   () -> PanioloJson.create()
                                    .read(TEXT,
                                          Invoice.class));
    for (String invalid : List.of("0",
                                  "-1",
                                  "many")) {
      System.setProperty(JsonLimits.MAX_TOKENS,
                         invalid);
      assertRejected("System property paniolo.json.maxTokens must be a positive integer: " + invalid,
                     PanioloJson::create);
    }
  }

  @Test
  void limitsArePositive() {
    assertRejected("maxBytes must be positive: 0",
                   () -> JsonLimits.defaults()
                                   .withMaxBytes(0));
    assertRejected("maxTokens must be positive: -1",
                   () -> JsonLimits.defaults()
                                   .withMaxTokens(-1));
    assertEquals(limits(1,
                        2),
                 JsonLimits.defaults()
                           .withMaxBytes(1)
                           .withMaxTokens(2));
  }

  private static JsonMapper mapper(JsonLimits limits) {
    var factory = JsonFactory.builder()
                             .streamReadConstraints(StreamReadConstraints.builder()
                                                                         .maxNestingDepth(77)
                                                                         .build());
    return PanioloJson.configure(JsonMapper.builder(PanioloJson.configure(factory,
                                                                          limits)
                                                               .build()))
                      .build();
  }

  @Test
  void anOwnMapperHasTheSameLimits() {
    int     tokens   = tokens(TEXT);
    Invoice expected = PanioloJson.create()
                                  .read(TEXT,
                                        Invoice.class);
    List<Function<JsonMapper, Invoice>> sources = List.of(mapper -> mapper.readValue(TEXT,
                                                                                     Invoice.class),
                                                          mapper -> mapper.readValue(BYTES,
                                                                                     Invoice.class),
                                                          mapper -> mapper.readValue(new ByteArrayInputStream(BYTES),
                                                                                     Invoice.class),
                                                          mapper -> mapper.readValue(new StringReader(TEXT),
                                                                                     Invoice.class));
    for (var read : sources) {
      assertEquals(expected,
                   read.apply(mapper(limits(BYTES.length,
                                            tokens))));
      var fewerBytes = mapper(limits(BYTES.length - 1,
                                     tokens));
      assertEquals("The JSON is larger than " + (BYTES.length - 1) + " bytes",
                   assertThrows(StreamConstraintsException.class,
                                () -> read.apply(fewerBytes)).getOriginalMessage());
      var fewerTokens = mapper(limits(BYTES.length,
                                      tokens - 1));
      assertThrows(StreamConstraintsException.class,
                   () -> read.apply(fewerTokens));
    }
    // Other constraints of the application stay.
    assertEquals(77,
                 mapper(JsonLimits.defaults()).tokenStreamFactory()
                                              .streamReadConstraints()
                                              .getMaxNestingDepth());
  }

  /**
   * Jackson reads this source byte by byte and cannot see its end.
   */
  @Test
  void anOwnMapperLimitsADataInput() {
    var small = mapper(limits(100,
                              1_000));
    assertThrows(StreamConstraintsException.class,
                 () -> small.readValue((java.io.DataInput) new DataInputStream(new ByteArrayInputStream(BYTES)),
                                       Invoice.class));
  }

  @Test
  void anOwnMapperKeepsIoErrorsAndOtherMappersAreNotLimited() {
    var failure = new IOException("connection lost");
    var limited = mapper(limits(10,
                                10));
    assertSame(failure,
               assertThrows(JacksonIOException.class,
                            () -> limited.readValue(new InputStream() {
                                                      @Override
                                                      public int read()
                                                          throws IOException {
                                                        throw failure;
                                                      }
                                                    },
                                                    Invoice.class)).getCause());
    // The limits belong to the mapper, not to Jackson.
    assertTrue(JsonMapper.shared()
                         .readTree(BYTES)
                         .has("lines"));
  }
}
