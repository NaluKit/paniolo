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
import io.github.nalukit.paniolo.model.Invoice;
import io.github.nalukit.paniolo.model.common.CreditTransfer;
import io.github.nalukit.paniolo.model.common.PaymentInstruction;
import io.github.nalukit.paniolo.model.common.value.InvoiceTypeCode;
import io.github.nalukit.paniolo.model.common.value.PaymentMeansCode;
import io.github.nalukit.paniolo.xml.ReadMode;
import io.github.nalukit.paniolo.xml.ReadWarning;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.regex.Matcher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Several payment means blocks: accounts of the same payment means keep their own BIC; a block
 * with another payment means is not merged into the payment instruction (Mustang issues #583, #596,
 * and #795).
 */
class PaymentMeansBlocksTest {
  private static final Paniolo        PANIOLO = Paniolo.create();
  private static final CreditTransfer FIRST   = new CreditTransfer("DE89370400440532013000",
                                                                   "Muster GmbH",
                                                                   "COBADEFFXXX");
  private static final CreditTransfer SECOND  = new CreditTransfer("DE02120300000000202051",
                                                                   "Muster GmbH",
                                                                   "BYLADEM1001");

  private static final String         REFERENCE = "Deb. 12345 / Fact. 9876543";

  private static Invoice invoice() {
    return invoice(InvoiceTypeCode.CODE_380);
  }

  private static Invoice invoice(InvoiceTypeCode type) {
    return TestInvoices.builder(type,
                                "Z-1")
                       .paymentInstruction(PaymentInstruction.create()
                                                             .meansCode(PaymentMeansCode.CODE_58)
                                                             .addCreditTransfer(FIRST)
                                                             .addCreditTransfer(SECOND)
                                                             .remittanceInformation("Z-1")
                                                             .build())
                       .build();
  }

  @Test
  void keepsEveryAccountWithItsBic() {
    var invoice = invoice();
    for (var syntax : List.of(InvoiceSyntax.CII,
                              InvoiceSyntax.UBL)) {
      String xml = PANIOLO.toXml(invoice,
                                 syntax);
      var result = PANIOLO.validate(xml);
      assertTrue(result.isValid(),
                 () -> syntax + ": " + result.messages());
      var read = PANIOLO.read(xml,
                              ReadMode.STRICT);
      assertEquals(List.of(),
                   read.warnings());
      assertEquals(List.of(FIRST,
                           SECOND),
                   read.invoice()
                       .paymentInstruction()
                       .creditTransfers(),
                   syntax::toString);
    }
  }

  @Test
  void doesNotMergeABlockWithOtherPaymentMeans() {
    // The second block becomes a credit transfer (30) with its own text.
    String xml = PANIOLO.toXml(invoice(),
                               InvoiceSyntax.CII);
    int second = xml.indexOf("<ram:SpecifiedTradeSettlementPaymentMeans>",
                             xml.indexOf("<ram:SpecifiedTradeSettlementPaymentMeans>") + 1);
    String changed = xml.substring(0,
                                   second) + xml.substring(second)
                                                .replaceFirst("<ram:TypeCode>58</ram:TypeCode>",
                                                              "<ram:TypeCode>30</ram:TypeCode><ram:Information>Inlandsüberweisung</ram:Information>");
    var strict = assertThrows(IllegalArgumentException.class,
                              () -> PANIOLO.read(changed,
                                                 ReadMode.STRICT));
    assertTrue(strict.getMessage()
                     .contains("Payment means 2 (code 30"),
               strict::getMessage);
    var lenient = PANIOLO.read(changed,
                               ReadMode.LENIENT);
    var instruction = lenient.invoice()
                             .paymentInstruction();
    assertEquals(PaymentMeansCode.CODE_58,
                 instruction.meansCode());
    // The account of the other block is not attributed to payment means 58.
    assertEquals(List.of(FIRST),
                 instruction.creditTransfers());
    var warning = lenient.warnings()
                         .stream()
                         .filter(each -> each.code()
                                             .equals(ReadWarning.PAYMENT_MEANS))
                         .findFirst()
                         .orElseThrow();
    assertTrue(warning.message()
                      .contains("DE02120300000000202051") && warning.message()
                                                                    .contains("BYLADEM1001") && warning.message()
                                                                                                       .contains("Inlandsüberweisung"),
               warning::message);
  }

  /**
   * A UBL document with two accounts, whose payment means blocks state the given references; null
   * for a block without {@code PaymentID}.
   */
  private static String ubl(String type,
                            String first,
                            String second) {
    String xml = PANIOLO.toXml(invoice(InvoiceTypeCode.of(type)),
                               InvoiceSyntax.UBL)
                        .replaceAll("\\s*<cbc:PaymentID>[^<]*</cbc:PaymentID>",
                                    "");
    String code = "(<cbc:PaymentMeansCode[^>]*>58</cbc:PaymentMeansCode>)";
    assertEquals(3,
                 xml.split(code,
                           -1).length);
    // The marker keeps the first block from being matched again.
    return xml.replaceFirst(code,
                            "@FIRST@")
              .replaceFirst(code,
                            "$1" + Matcher.quoteReplacement(paymentId(second)))
              .replace("@FIRST@",
                       "<cbc:PaymentMeansCode>58</cbc:PaymentMeansCode>" + paymentId(first));
  }

  private static String paymentId(String reference) {
    return reference == null ?
           "" :
           "<cbc:PaymentID>" + reference + "</cbc:PaymentID>";
  }

  /**
   * The payment reference (BT-83) is kept whichever block states it (Mustang issue #1422).
   */
  @ParameterizedTest
  @CsvSource(nullValues = "-",
             ignoreLeadingAndTrailingWhitespace = false,
             value = {
                 // type, first, second, reference stated, document valid
                 "380,-,Deb. 12345 / Fact. 9876543,true,true",
                 "381,-,Deb. 12345 / Fact. 9876543,true,true",
                 "380,Deb. 12345 / Fact. 9876543,-,true,true",
                 "381,Deb. 12345 / Fact. 9876543,-,true,true",
                 "380,Deb. 12345 / Fact. 9876543,Deb. 12345 / Fact. 9876543,true,true",
                 "381,Deb. 12345 / Fact. 9876543,Deb. 12345 / Fact. 9876543,true,true",
                 "380,-,-,false,true",
                 "381,-,-,false,true",
                 // Blank references and surrounding white space; UBL-SR-44 rejects two values.
                 "380,'  ',Deb. 12345 / Fact. 9876543,true,false",
                 "381,'  ',Deb. 12345 / Fact. 9876543,true,false",
                 "380,Deb. 12345 / Fact. 9876543,'  ',true,false",
                 "381,Deb. 12345 / Fact. 9876543,'  ',true,false",
                 "380,Deb. 12345 / Fact. 9876543,' Deb. 12345 / Fact. 9876543 ',true,false",
                 "381,Deb. 12345 / Fact. 9876543,' Deb. 12345 / Fact. 9876543 ',true,false"})
  void keepsThePaymentReferenceOfAnyBlock(String type,
                                          String first,
                                          String second,
                                          boolean stated,
                                          boolean valid) {
    String xml    = ubl(type,
                        first,
                        second);
    var    source = PANIOLO.validate(xml);
    assertEquals(valid,
                 source.isValid(),
                 source::toString);
    for (var mode : List.of(ReadMode.STRICT,
                            ReadMode.LENIENT)) {
      var read = PANIOLO.read(xml,
                              mode);
      assertEquals(List.of(),
                   read.warnings());
      var payment = read.invoice()
                        .paymentInstruction();
      assertEquals(stated ?
                   REFERENCE :
                   null,
                   payment.remittanceInformation());
      assertEquals(List.of(FIRST,
                           SECOND),
                   payment.creditTransfers());

      String cii    = PANIOLO.toXml(read.invoice(),
                                    InvoiceSyntax.CII);
      var    result = PANIOLO.validate(cii);
      assertTrue(result.isValid(),
                 result::toString);
      assertEquals(stated ?
                   2 :
                   1,
                   cii.split("<ram:PaymentReference>",
                             -1).length);
      assertEquals(read.invoice(),
                   PANIOLO.read(cii));
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"380", "381"})
  void doesNotChooseBetweenDifferentPaymentReferences(String type) {
    String xml = ubl(type,
                     "REF-1",
                     "REF-2");
    var strict = assertThrows(IllegalArgumentException.class,
                              () -> PANIOLO.read(xml,
                                                 ReadMode.STRICT));
    assertTrue(strict.getMessage()
                     .contains("BT-83") && strict.getMessage()
                                                 .contains("'REF-2' differs from 'REF-1'"),
               strict::getMessage);
    var lenient = PANIOLO.read(xml,
                               ReadMode.LENIENT);
    assertEquals("REF-1",
                 lenient.invoice()
                        .paymentInstruction()
                        .remittanceInformation());
    assertEquals(List.of(FIRST,
                         SECOND),
                 lenient.invoice()
                        .paymentInstruction()
                        .creditTransfers());
    assertEquals(List.of(ReadWarning.PAYMENT_MEANS),
                 lenient.warnings()
                        .stream()
                        .map(ReadWarning::code)
                        .toList());
    assertTrue(lenient.warnings()
                      .getFirst()
                      .message()
                      .contains("'REF-2' is not kept"),
               lenient.warnings()::toString);
  }

  /**
   * The reference of a block that is not merged does not become the one of the payment instruction.
   */
  @Test
  void doesNotTakeThePaymentReferenceOfOtherPaymentMeans() {
    String xml = ubl("380",
                     null,
                     REFERENCE).replace("58</cbc:PaymentMeansCode><cbc:PaymentID>",
                                        "30</cbc:PaymentMeansCode><cbc:PaymentID>");
    assertThrows(IllegalArgumentException.class,
                 () -> PANIOLO.read(xml,
                                    ReadMode.STRICT));
    var lenient = PANIOLO.read(xml,
                               ReadMode.LENIENT);
    assertNull(lenient.invoice()
                      .paymentInstruction()
                      .remittanceInformation());
    assertEquals(List.of(FIRST),
                 lenient.invoice()
                        .paymentInstruction()
                        .creditTransfers());
    assertEquals(1,
                 lenient.warnings()
                        .size(),
                 lenient.warnings()::toString);
    assertTrue(lenient.warnings()
                      .getFirst()
                      .message()
                      .contains("reference " + REFERENCE),
               lenient.warnings()::toString);
  }
}
