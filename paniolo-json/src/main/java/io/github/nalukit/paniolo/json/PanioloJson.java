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

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.validation.ModelException;
import io.github.nalukit.paniolo.model.despatch.DespatchAdvice;
import io.github.nalukit.paniolo.model.order.Order;
import io.github.nalukit.paniolo.model.quotation.Quotation;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.StreamWriteFeature;
import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.core.exc.StreamConstraintsException;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.json.JsonFactoryBuilder;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.exc.InvalidFormatException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;
import tools.jackson.databind.exc.ValueInstantiationException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Stores invoices, orders, quotations, and despatch advices of the Paniolo model as JSON and loads them again,
 * e.g. for drafts, queues, or REST interfaces. The JSON mirrors the record components of the model;
 * loading runs the same structural checks as the builders and rejects values that violate them
 * with the message of the model, without the values it names. XML schema and business rule validation are separate operations.
 * Calculated values such as totals are not stored; explicit stated amounts remain part of the
 * model and are stored.
 *
 * <pre>{@code
 * PanioloJson json = PanioloJson.create();
 * String text = json.toJson(invoice);
 * Invoice loaded = json.read(text, Invoice.class);
 * }</pre>
 *
 * <p>A document may have up to 100 MiB and 5,000,000 tokens by default; {@link JsonLimits} changes the
 * limits for an instance. A larger one is rejected with an {@link IllegalArgumentException} while it is
 * read.
 *
 * <p>Instances are immutable and thread-safe; create one and share it.
 */
public final class PanioloJson {
  /**
   * How the checks of the model name a missing property, e.g. {@code quantity (BT-129)}.
   */
  private static final Pattern PROPERTY_NAME = Pattern.compile("[A-Za-z][A-Za-z ]*( \\(B[TG]-[0-9]+\\))?");

  /**
   * How Jackson begins the message for a property that an object has twice; its name follows.
   */
  private static final String  DUPLICATE     = "Duplicate Object property \"";

  private final ObjectMapper mapper;
  private final ObjectMapper pretty;
  private final JsonLimits   limits;

  private PanioloJson(JsonLimits limits) {
    this.limits = Objects.requireNonNull(limits,
                                         "limits");
    mapper = configure(JsonMapper.builder(configure(JsonFactory.builder(),
                                                    limits).build())).build();
    pretty = mapper.rebuild()
                   .enable(SerializationFeature.INDENT_OUTPUT)
                   .build();
  }

  /**
   * Creates an instance with the settings of {@link PanioloJson#configure(JsonMapper.Builder)} and the
   * {@linkplain JsonLimits#defaults() default limits}.
   *
   * @return the instance
   * @throws IllegalArgumentException if a system property of {@link JsonLimits} is no positive integer
   */
  public static PanioloJson create() {
    return new PanioloJson(JsonLimits.defaults());
  }

  /**
   * Creates an instance with the settings of {@link PanioloJson#configure(JsonMapper.Builder)} and own
   * limits.
   *
   * @param limits how large a document may be that is read
   * @return the instance
   */
  public static PanioloJson create(JsonLimits limits) {
    return new PanioloJson(limits);
  }

  /**
   * Applies limits to the factory of an own mapper, as {@link PanioloJson} does for its own. In Jackson
   * the limits belong to the factory, so {@link #configure(JsonMapper.Builder)} cannot set them:
   *
   * <pre>{@code
   * JsonFactory factory = PanioloJson.configure(JsonFactory.builder(), JsonLimits.defaults())
   *                                  .build();
   * JsonMapper mapper = PanioloJson.configure(JsonMapper.builder(factory))
   *                                .build();
   * }</pre>
   *
   * <p>The limits replace the maximum document length and the maximum number of tokens in the
   * {@link StreamReadConstraints} of the builder, whose other constraints stay, and its
   * {@linkplain JsonFactoryBuilder#inputDecorator(tools.jackson.core.io.InputDecorator) input decorator}.
   * They apply to everything the mapper reads, also to types that are not from Paniolo. A larger document
   * ends with a {@link StreamConstraintsException}.
   *
   * @param builder the factory builder
   * @param limits  how large a document may be that is read
   * @return the configured builder
   */
  public static JsonFactoryBuilder configure(JsonFactoryBuilder builder,
                                             JsonLimits limits) {
    // The builder does not tell its constraints, but a factory does.
    return builder.streamReadConstraints(builder.build()
                                                .streamReadConstraints()
                                                .rebuild()
                                                .maxDocumentLength(limits.maxBytes())
                                                .maxTokenCount(limits.maxTokens())
                                                .build())
                  .inputDecorator(new LimitedInput(limits.maxBytes()));
  }

  /**
   * Applies the settings Paniolo JSON uses to a mapper builder: the {@link PanioloJsonModule},
   * record components as the only properties in the order of the record, no {@code null} values,
   * missing lists as empty lists, exact decimals without exponent, and rejection of unknown
   * properties, of properties that an object has twice, of numbers for enums, and of trailing content.
   * Settings whose default changed between Jackson 2 and 3 are set explicitly, so the JSON stays the
   * same whatever the defaults of the builder are. The size of the documents is limited by
   * {@link #configure(JsonFactoryBuilder, JsonLimits)}.
   *
   * @param builder the mapper builder
   * @return the configured builder
   */
  public static JsonMapper.Builder configure(JsonMapper.Builder builder) {
    return builder.addModule(new PanioloJsonModule())
                  // Only the record components are stored, not derived methods like isCountryOnly().
                  .changeDefaultVisibility(visibility -> visibility.withVisibility(PropertyAccessor.ALL,
                                                                                   JsonAutoDetect.Visibility.NONE)
                                                                   .withVisibility(PropertyAccessor.FIELD,
                                                                                   JsonAutoDetect.Visibility.ANY))
                  .changeDefaultPropertyInclusion(inclusion -> inclusion.withValueInclusion(JsonInclude.Include.NON_NULL))
                  // Lists may be left out or null; they are empty then, as in the builders.
                  .withConfigOverride(List.class,
                                      override -> override.setNullHandling(JsonSetter.Value.forValueNulls(Nulls.AS_EMPTY)))
                  .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
                  .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                  .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                  .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                  // Another parser may take the first of two values and this one the last.
                  .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                  // Messages must not quote the document; line and column are known without it.
                  .disable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION)
                  // Properties in the order of the record components, as in the stored JSON.
                  .disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                  // Enums without own serializer, e.g. countries, by their constant name.
                  .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING,
                           EnumFeature.READ_ENUMS_USING_TO_STRING)
                  // A number would be the position of the constant: the country 1 would be Egypt.
                  .enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                  // A null primitive, e.g. "charge": null, is read as its default value.
                  .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES);
  }

  private static String write(ObjectMapper mapper,
                              Object value) {
    Objects.requireNonNull(value,
                           "value");
    try {
      return mapper.writeValueAsString(value);
    } catch (JacksonException e) {
      throw new IllegalArgumentException("Cannot write " +
                                         value.getClass()
                                              .getSimpleName() +
                                         " as JSON: " +
                                         e.getOriginalMessage(),
                                         e);
    }
  }

  /**
   * Model checks fail inside the record constructors; their message is the useful one, without the values
   * it names. Neither the failure of the model nor that of Jackson is passed on as cause: its message may
   * quote the document, and applications log the messages of all causes.
   */
  private RuntimeException failure(JacksonException e) {
    if (e instanceof ValueInstantiationException instantiation) {
      return new IllegalArgumentException(modelProblem(instantiation.getCause()) +
                                          " (" +
                                          instantiation.getType()
                                                       .getRawClass()
                                                       .getSimpleName() +
                                          ") at " +
                                          place(e));
    }
    // Only a failing stream is an I/O problem; everything else is an invalid document.
    if (e instanceof JacksonIOException io && io.getCause() instanceof IOException cause) {
      return new UncheckedIOException(cause);
    }
    if (e instanceof JsonTooLargeException) {
      return new IllegalArgumentException(e.getOriginalMessage());
    }
    if (e instanceof StreamConstraintsException && startsWithOneOf(e.getOriginalMessage(),
                                                                   "Token count (")) {
      return new IllegalArgumentException("The JSON has more than " + limits.maxTokens() + " tokens");
    }
    return new IllegalArgumentException("Invalid Paniolo JSON: " + problem(e) + " at " + place(e));
  }

  /**
   * What a constructor of the model rejects, without values of the document. Only messages that are known
   * to contain none are used.
   */
  private static String modelProblem(Throwable cause) {
    if (cause instanceof ModelException model) {
      return model.messageWithoutValues();
    }
    if (cause instanceof NullPointerException && cause.getMessage() != null) {
      // The name of the property, sometimes after the line: "Line 1: quantity (BT-129)".
      String name = cause.getMessage()
                         .substring(cause.getMessage()
                                         .lastIndexOf(": ") + 1)
                         .strip();
      if (PROPERTY_NAME.matcher(name)
                       .matches()) {
        return name + " is missing";
      }
    }
    return "The value violates a check of the model";
  }

  /**
   * What is wrong, without values of the document except for codes and dates. Only messages of Jackson
   * that are known to quote none are used; the others are replaced.
   */
  private static String problem(JacksonException e) {
    String message = String.valueOf(e.getOriginalMessage());
    if (e instanceof InvalidValueException || e instanceof UnrecognizedPropertyException || e instanceof StreamConstraintsException) {
      return message;
    }
    if (message.startsWith(DUPLICATE)) {
      int end = message.lastIndexOf('"');
      return "The property \"" +
             PanioloJsonModule.shortened(message.substring(DUPLICATE.length(),
                                                           Math.max(DUPLICATE.length(),
                                                                    end))) +
             "\" is given more than once";
    }
    if (e instanceof InvalidFormatException format) {
      Class<?> type = format.getTargetType();
      return type != null && type.isEnum() ?
             "Unknown " + type.getSimpleName() + ": " + PanioloJsonModule.shortened(String.valueOf(format.getValue())) :
             "The value is no valid " + name(type);
    }
    if (e instanceof MismatchedInputException mismatch) {
      return startsWithOneOf(message,
                             "Cannot deserialize value of type",
                             "Trailing token",
                             "No content to map") ?
             message :
             "The value is no valid " + name(mismatch.getTargetType());
    }
    return startsWithOneOf(message,
                           "Unexpected character (",
                           "Unexpected end-of-input") ?
           message :
           "The JSON is malformed";
  }

  private static boolean startsWithOneOf(String message,
                                         String... beginnings) {
    return Arrays.stream(beginnings)
                 .anyMatch(message::startsWith);
  }

  private static String name(Class<?> type) {
    return type == null ?
           "value of the model" :
           type.getSimpleName();
  }

  /**
   * The path of the property, line and column, or both, as far as they are known.
   */
  private static String place(JacksonException e) {
    var location = e.getLocation();
    if ((location == null || location.getLineNr() < 1) && e.processor() instanceof JsonParser parser) {
      // Jackson does not state the location of a duplicate property.
      location = parser.currentLocation();
    }
    String position = location == null || location.getLineNr() < 1 ?
                      null :
                      "line " + location.getLineNr() + ", column " + location.getColumnNr();
    if (e.getPath()
         .isEmpty()) {
      return position == null ?
             "unknown location" :
             position;
    }
    return position == null ?
           e.getPathReference() :
           e.getPathReference() + " (" + position + ")";
  }

  /**
   * Writes a model object, e.g. an {@link Invoice}, {@link Order}, {@link Quotation}, or
   * {@link DespatchAdvice}, as
   * compact JSON.
   *
   * @param value the model object
   * @return the JSON
   * @throws IllegalArgumentException if the object cannot be written as JSON
   */
  public String toJson(Object value) {
    return write(mapper,
                 value);
  }

  /**
   * Writes a model object as indented JSON.
   *
   * @param value the model object
   * @return the JSON
   * @throws IllegalArgumentException if the object cannot be written as JSON
   */
  public String toPrettyJson(Object value) {
    return write(pretty,
                 value);
  }

  /**
   * Writes a model object as UTF-8 JSON.
   *
   * @param value the model object
   * @return the UTF-8 encoded JSON
   * @throws IllegalArgumentException if the object cannot be written as JSON
   */
  public byte[] toBytes(Object value) {
    return toJson(value).getBytes(StandardCharsets.UTF_8);
  }

  /**
   * Loads a model object.
   *
   * @param <T>  the model type
   * @param json the JSON
   * @param type the model class, e.g. {@code Invoice.class}
   * @return the model object
   * @throws IllegalArgumentException if the JSON is malformed, has unknown properties, violates a
   *                                  check of the model, or exceeds the {@link JsonLimits}
   */
  public <T> T read(String json,
                    Class<T> type) {
    Objects.requireNonNull(json,
                           "json");
    Objects.requireNonNull(type,
                           "type");
    try {
      return mapper.readValue(json,
                              type);
    } catch (JacksonException e) {
      throw failure(e);
    }
  }

  /**
   * Loads a model object from UTF-8 JSON.
   *
   * @param <T>  the model type
   * @param json the JSON
   * @param type the model class, e.g. {@code Invoice.class}
   * @return the model object
   * @throws IllegalArgumentException if the JSON is malformed, has unknown properties, violates a
   *                                  check of the model, or exceeds the {@link JsonLimits}
   */
  public <T> T read(byte[] json,
                    Class<T> type) {
    Objects.requireNonNull(json,
                           "json");
    Objects.requireNonNull(type,
                           "type");
    try {
      return mapper.readValue(json,
                              type);
    } catch (JacksonException e) {
      throw failure(e);
    }
  }

  /**
   * Loads a model object from a stream, which is not closed. At most one byte beyond
   * {@link JsonLimits#maxBytes()} is read from it.
   *
   * @param <T>  the model type
   * @param json the JSON
   * @param type the model class, e.g. {@code Invoice.class}
   * @return the model object
   * @throws IllegalArgumentException if the JSON is malformed, has unknown properties, violates a
   *                                  check of the model, or exceeds the {@link JsonLimits}
   * @throws UncheckedIOException     if the stream cannot be read
   */
  public <T> T read(InputStream json,
                    Class<T> type) {
    Objects.requireNonNull(json,
                           "json");
    Objects.requireNonNull(type,
                           "type");
    try {
      return mapper.readerFor(type)
                   .without(StreamReadFeature.AUTO_CLOSE_SOURCE)
                   .readValue(json);
    } catch (JacksonException e) {
      throw failure(e);
    }
  }
}
