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
package io.github.nalukit.paniolo.config;

/**
 * The Factur-X / ZUGFeRD release an instance writes and validates CII documents for. Set it with
 * {@code Paniolo.builder().facturXVersion(...)}.
 *
 * <p>A document does not state its release: the specification identifier (BT-24) and the XMP version
 * are the same in both. The choice therefore only decides which rules the written XML satisfies and
 * which rules it is checked against. It makes a difference for the profile EXTENDED; the other
 * profiles are written the same for both releases:
 * <ul>
 *   <li>The prices including VAT (BT-X-619 to BT-X-622), the effective net price (BT-X-623,
 *       BT-X-624), and the old and new price groups exist since {@link #ZUGFERD_2_6}. Writing them
 *       for {@link #ZUGFERD_2_5} is rejected, they are not dropped.</li>
 *   <li>The rules of {@link #ZUGFERD_2_5} require a VAT breakdown for the VAT category of a line of
 *       subtype INFORMATION or GROUP, those of {@link #ZUGFERD_2_6} reject one that only such a
 *       line justifies. The writer states it, without amount, for {@link #ZUGFERD_2_5} only.</li>
 * </ul>
 * XRechnung, plain EN 16931, UBL, and the French Schematron of EXTENDED-CTC-FR do not depend on it.
 */
public enum FacturXVersion {
  /**
   * ZUGFeRD 2.5.2 / Factur-X 1.09.2, for receivers that still check against the older rules.
   */
  ZUGFERD_2_5,
  /**
   * Default: ZUGFeRD 2.6.0 / Factur-X 1.10.0, effective 2027-01-04.
   */
  ZUGFERD_2_6
}
