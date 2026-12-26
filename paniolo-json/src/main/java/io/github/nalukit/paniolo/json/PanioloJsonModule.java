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

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.nalukit.paniolo.model.common.AccountIdType;
import io.github.nalukit.paniolo.model.common.CreditTransfer;
import io.github.nalukit.paniolo.model.common.Party;
import io.github.nalukit.paniolo.model.common.validation.ModelChecks;
import io.github.nalukit.paniolo.model.common.value.AllowanceChargeIdentification;
import io.github.nalukit.paniolo.model.common.value.CurrencyCode;
import io.github.nalukit.paniolo.model.common.value.DateTimeQualifier;
import io.github.nalukit.paniolo.model.common.value.DutyTaxFeeCategory;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.common.value.PaymentMeansCode;
import io.github.nalukit.paniolo.model.common.value.TextSubjectQualifier;
import io.github.nalukit.paniolo.model.common.value.UnitCode;
import io.github.nalukit.paniolo.model.order.OrderTypeCode;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.deser.jdk.NumberDeserializers;
import tools.jackson.databind.module.SimpleModule;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.Function;

/**
 * Jackson 3 module for the Paniolo model: code lists are written as their code, e.g. {@code "H87"}
 * for a unit or {@code "380"} for an invoice type, instead of the enum constant; dates are written
 * as ISO 8601 ({@code "2026-10-28"}). Countries and the other enums keep their constant names,
 * which are their codes. A decimal may have up to {@value ModelChecks#MAX_DECIMAL_LENGTH} characters
 * without exponent, as in XML. Register it in an own {@code ObjectMapper} together with the settings of
 * {@link PanioloJson#configure(tools.jackson.databind.json.JsonMapper.Builder)}.
 */
public final class PanioloJsonModule
    extends SimpleModule {
  /**
   * Most characters of a code or a date that a message quotes.
   */
  private static final int MAX_QUOTED_VALUE = 40;

  /**
   * Creates the module with the serializers and deserializers of the code lists.
   */
  public PanioloJsonModule() {
    super("paniolo");
    addDeserializer(BigDecimal.class,
                    new DecimalDeserializer());
    // The kind of a payment account is stored only when it is not the IBAN: JSON written before
    // the kind existed stays unchanged, and a missing kind is read as IBAN.
    setMixInAnnotation(CreditTransfer.class,
                       CreditTransferMixin.class);
    // The representatives of a party are stored only when there are some, so JSON written before
    // they existed stays unchanged.
    setMixInAnnotation(Party.class,
                       PartyMixin.class);
    code(UnitCode.class,
         UnitCode::getCode,
         UnitCode::of,
         "unit code");
    code(CurrencyCode.class,
         CurrencyCode::getCode,
         CurrencyCode::of,
         "currency code");
    code(InvoiceTypeCode.class,
         InvoiceTypeCode::getCode,
         InvoiceTypeCode::of,
         "invoice type code");
    code(PaymentMeansCode.class,
         PaymentMeansCode::getCode,
         PaymentMeansCode::of,
         "payment means code");
    code(DutyTaxFeeCategory.class,
         DutyTaxFeeCategory::getCode,
         DutyTaxFeeCategory::of,
         "VAT category code");
    code(TextSubjectQualifier.class,
         TextSubjectQualifier::getCode,
         TextSubjectQualifier::of,
         "text subject code");
    code(DateTimeQualifier.class,
         DateTimeQualifier::getCode,
         DateTimeQualifier::of,
         "date qualifier");
    code(AllowanceChargeIdentification.class,
         AllowanceChargeIdentification::getCode,
         AllowanceChargeIdentification::of,
         "allowance or charge reason code");
    code(OrderTypeCode.class,
         OrderTypeCode::getCode,
         OrderTypeCode::of,
         "order type code");
    code(LocalDate.class,
         LocalDate::toString,
         PanioloJsonModule::date,
         "date");
    code(LocalTime.class,
         LocalTime::toString,
         PanioloJsonModule::time,
         "time");
  }

  /**
   * The beginning of a value for a message.
   */
  static String shortened(String text) {
    return text.length() <= MAX_QUOTED_VALUE ?
           text :
           text.substring(0,
                          MAX_QUOTED_VALUE) + "...";
  }

  private static LocalDate date(String text) {
    try {
      return LocalDate.parse(text);
    } catch (DateTimeParseException e) {
      return null;
    }
  }

  private static LocalTime time(String text) {
    try {
      return LocalTime.parse(text);
    } catch (DateTimeParseException e) {
      return null;
    }
  }

  /**
   * Reads decimals like Jackson, but rejects a number that is too long without exponent. Jackson limits
   * the characters of a number in the JSON only: {@code 1E+400000000} has twelve of them, and
   * calculating with it or writing it as text would take minutes or all memory.
   */
  private static final class DecimalDeserializer
      extends NumberDeserializers.BigDecimalDeserializer {
    @Override
    public BigDecimal deserialize(JsonParser parser,
                                  DeserializationContext context) {
      BigDecimal value = super.deserialize(parser,
                                           context);
      if (value != null) {
        long length = ModelChecks.plainLength(value);
        if (length > ModelChecks.MAX_DECIMAL_LENGTH) {
          throw new InvalidValueException(parser,
                                          "A number has " + length + " characters without exponent, at most " + ModelChecks.MAX_DECIMAL_LENGTH + " are allowed",
                                          BigDecimal.class);
        }
      }
      return value;
    }
  }

  /**
   * Leaves out the representatives of a party while there are none.
   */
  abstract static class PartyMixin {
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    List<String> representatives;
  }

  /**
   * Leaves out the kind of the payment account (BT-84) while it is the default, the IBAN.
   */
  abstract static class CreditTransferMixin {
    @JsonInclude(value = JsonInclude.Include.CUSTOM,
                 valueFilter = IbanKind.class)
    AccountIdType idType;
  }

  /**
   * Value filter of {@link CreditTransferMixin}: Jackson leaves out a value that equals the filter.
   */
  static final class IbanKind {
    @Override
    public boolean equals(Object other) {
      return other == AccountIdType.IBAN;
    }

    @Override
    public int hashCode() {
      return AccountIdType.IBAN.hashCode();
    }
  }

  private <T> void code(Class<T> type,
                        Function<T, String> code,
                        Function<String, T> lookup,
                        String kind) {
    addSerializer(type,
                  new ValueSerializer<>() {
                    @Override
                    public void serialize(T value,
                                          JsonGenerator generator,
                                          SerializationContext context) {
                      generator.writeString(code.apply(value));
                    }
                  });
    addDeserializer(type,
                    new ValueDeserializer<>() {
                      @Override
                      public T deserialize(JsonParser parser,
                                           DeserializationContext context) {
                        if (parser.currentToken() != JsonToken.VALUE_STRING) {
                          throw new InvalidValueException(parser,
                                                          "A " + kind + " must be a string",
                                                          type);
                        }
                        String text  = parser.getString();
                        T      value = lookup.apply(text);
                        if (value == null) {
                          throw new InvalidValueException(parser,
                                                          "Unknown " + kind + ": " + shortened(text),
                                                          type);
                        }
                        return value;
                      }
                    });
  }
}
