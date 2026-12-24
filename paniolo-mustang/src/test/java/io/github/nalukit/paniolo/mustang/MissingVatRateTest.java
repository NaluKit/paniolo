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
package io.github.nalukit.paniolo.mustang;

import io.github.nalukit.paniolo.Paniolo;
import io.github.nalukit.paniolo.config.FacturXProfile;
import io.github.nalukit.paniolo.config.InvoiceSyntax;
import io.github.nalukit.paniolo.model.common.InvoiceLine;
import io.github.nalukit.paniolo.model.common.ProcessControl;
import io.github.nalukit.paniolo.model.common.value.DutyTaxFeeCategory;
import io.github.nalukit.paniolo.model.extended.LineSubtype;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mustangproject.Charge;
import org.mustangproject.Invoice;
import org.mustangproject.Item;
import org.mustangproject.Product;
import org.mustangproject.ZUGFeRD.IZUGFeRDExportableItem;
import org.mustangproject.ZUGFeRD.Profiles;
import org.mustangproject.ZUGFeRD.ZUGFeRD2PullProvider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mustang products without VAT rate (Mustang issue #1275). Mustang exports them with rate 0 in
 * category Z, its category for a product without rate, and without VAT in any other category, which
 * EXTENDED allows for subtotal (GROUP) and information lines only.
 */
class MissingVatRateTest {
  private static final Paniolo               PANIOLO  = Paniolo.create();
  private static final MustangInvoiceAdapter EXTENDED = MustangInvoiceAdapter.builder()
                                                                             .processControl(ProcessControl.facturXExtended())
                                                                             .build();

  private static Item item(String id,
                           String category,
                           String rate,
                           String price) {
    var product = new Product().setName("Item " + id)
                               .setDescription("")
                               .setUnit("H87");
    if (category != null) {
      product.setTaxCategoryCode(category);
    }
    if (rate != null) {
      product.setVATPercent(new BigDecimal(rate));
    }
    var item = new Item(product,
                        new BigDecimal(price),
                        BigDecimal.ONE);
    item.setId(id);
    return item;
  }

  private static Invoice invoice(Item... items) {
    var invoice = MustangInvoiceAdapterTest.mustangInvoice();
    invoice.setZFItems(new ArrayList<IZUGFeRDExportableItem>(List.of(items)));
    invoice.setZFCharges(new Charge[0]);
    return invoice;
  }

  /**
   * A structural line without rate and two components of 100.00 with 7 % and 19 %.
   */
  private static Invoice structured(String subtype,
                                    String category) {
    var group = item("G",
                     category,
                     null,
                     "200.00");
    group.setLineStatusReasonCode(subtype);
    var reduced = item("D7",
                       null,
                       "7",
                       "100.00");
    var standard = item("D19",
                        null,
                        "19",
                        "100.00");
    for (var detail : List.of(reduced,
                              standard)) {
      detail.setLineStatusReasonCode("DETAIL");
      if ("GROUP".equals(subtype)) {
        detail.setParentLineID("G");
      }
    }
    return invoice(group,
                   reduced,
                   standard);
  }

  private static void assertTaxOfMustang(String category,
                                         InvoiceLine line) {
    if (category == null) {
      assertEquals(DutyTaxFeeCategory.Z,
                   line.tax()
                       .code());
      assertEquals(0,
                   line.tax()
                       .rate()
                       .signum());
    } else {
      assertNull(line.tax());
    }
  }

  private static void assertAmount(String expected,
                                   BigDecimal actual) {
    assertEquals(0,
                 new BigDecimal(expected).compareTo(actual),
                 () -> "expected " + expected + ", but was " + actual);
  }

  private static void assertInvoice(String subtype,
                                    String category,
                                    io.github.nalukit.paniolo.model.Invoice invoice) {
    var line = invoice.lines()
                      .getFirst();
    assertTaxOfMustang(category,
                       line);
    assertEquals(LineSubtype.valueOf(subtype),
                 line.extended()
                     .subtype());
    assertAmount("7",
                 invoice.lines()
                        .get(1)
                        .tax()
                        .rate());
    assertAmount("19",
                 invoice.lines()
                        .get(2)
                        .tax()
                        .rate());
    assertEquals("GROUP".equals(subtype) ?
                 "G" :
                 null,
                 invoice.lines()
                        .get(1)
                        .extended()
                        .parentLineId());
    // The structural line does not count.
    assertAmount("200.00",
                 invoice.totals()
                        .taxExclusiveAmount());
    assertAmount("26.00",
                 invoice.totals()
                        .taxAmount());
    assertAmount("226.00",
                 invoice.totals()
                        .taxInclusiveAmount());
  }

  @ParameterizedTest
  @CsvSource({ "GROUP,",
               "GROUP, S",
               "GROUP, E",
               "INFORMATION,",
               "INFORMATION, S",
               "INFORMATION, E" })
  void mapsStructuralLinesAsMustangExportsThem(String subtype,
                                               String category) {
    var mustang = structured(subtype,
                             category);
    assertEquals(List.of(),
                 EXTENDED.map(mustang)
                         .losses());
    var mapped = EXTENDED.toInvoice(mustang);
    assertInvoice(subtype,
                  category,
                  mapped);

    byte[] xml    = PANIOLO.toBytes(mapped,
                                    InvoiceSyntax.CII);
    var    result = PANIOLO.validate(xml,
                                     FacturXProfile.EXTENDED);
    assertTrue(result.isValid(),
               () -> result.messages()
                           .toString());
    assertInvoice(subtype,
                  category,
                  PANIOLO.read(xml));

    var provider = new ZUGFeRD2PullProvider();
    provider.setProfile(Profiles.getByName("Extended"));
    provider.generateXML(mustang);
    assertTaxOfMustang(category,
                       PANIOLO.read(provider.getXML())
                              .lines()
                              .getFirst());
  }

  @Test
  void keepsTheRateOfAGroup() {
    var mustang = structured("GROUP",
                             "S");
    ((Product) mustang.getZFItems()[0].getProduct()).setVATPercent(new BigDecimal("19"));
    assertAmount("19",
                 EXTENDED.toInvoice(mustang)
                         .lines()
                         .getFirst()
                         .tax()
                         .rate());
  }

  @Test
  void reportsTheExemptionReasonOfALineWithoutVat() {
    var mustang = structured("GROUP",
                             "E");
    ((Product) mustang.getZFItems()[0].getProduct()).setTaxExemptionReason("Exempt");
    var mapping = EXTENDED.map(mustang);
    assertNull(mapping.invoice()
                      .lines()
                      .getFirst()
                      .tax());
    assertEquals(List.of("IZUGFeRDExportableProduct.getTaxExemptionReason"),
                 mapping.losses()
                        .stream()
                        .map(MappingLoss::getter)
                        .toList());
    assertThrows(IllegalArgumentException.class,
                 () -> EXTENDED.toInvoice(mustang));
  }

  @Test
  void mapsARegularLineWithoutRateAsZeroRated() {
    for (var adapter : List.of(MustangInvoiceAdapter.create(),
                               EXTENDED)) {
      var mapped = adapter.toInvoice(invoice(item("1",
                                                  null,
                                                  null,
                                                  "50.00")));
      assertTaxOfMustang(null,
                         mapped.lines()
                               .getFirst());
      var result = PANIOLO.validate(mapped,
                                    InvoiceSyntax.CII);
      assertTrue(result.isValid(),
                 () -> result.messages()
                             .toString());
    }
  }

  @ParameterizedTest
  @ValueSource(strings = { "S",
                           "E" })
  void refusesACountingLineWithoutRate(String category) {
    var regular = item("1",
                       category,
                       null,
                       "50.00");
    var detail = item("1",
                      category,
                      null,
                      "50.00");
    detail.setLineStatusReasonCode("DETAIL");
    for (var item : List.of(regular,
                            detail)) {
      for (var adapter : List.of(MustangInvoiceAdapter.create(),
                                 EXTENDED)) {
        var error = assertThrows(IllegalArgumentException.class,
                                 () -> adapter.map(invoice(item)));
        assertTrue(error.getMessage()
                        .contains("VAT rate (BT-152) of line 1 is missing for the VAT category " + category),
                   error::getMessage);
      }
    }
  }

  /**
   * Outside EXTENDED the line would lose its subtype and count, so its missing VAT is an error.
   */
  @Test
  void refusesAStructuralLineWithoutVatOutsideExtended() {
    assertThrows(IllegalArgumentException.class,
                 () -> MustangInvoiceAdapter.create()
                                            .map(structured("GROUP",
                                                            "S")));
  }
}
