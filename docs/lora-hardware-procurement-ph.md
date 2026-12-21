# AGAP LoRa Hardware Procurement Research — Philippines

**Date:** 25 November 2026 (PHT)  
**Companion research:** [LoRa and AGAP Bluetooth mesh feasibility](lora-bluetooth-mesh-research.md)  
**Scope:** Parts for a two-bridge proof of concept, a supervised portable field trial, and a later fixed-site pilot. Prices are quoted in Philippine pesos and are listing snapshots, not purchase orders. No products have been ordered or physically tested.

## 1. Updated purchasing recommendation

**Buy three Seeed Studio XIAO ESP32S3 & Wio-SX1262 kits (SKU `102010611`) if the price, stock, and NTC requirements are confirmed.** Use two as AGAP bridges and keep the third as a spare. The kit provides the same essential architecture as the larger Heltec board: an ESP32-S3 with BLE and an SX1262 LoRa transceiver. It is considerably cheaper in the Philippine-facing distributor listing.

The manufacturer documents a 862–930 MHz-capable radio, BLE 5, Wi-Fi, USB-C, battery charging management, and both the 2.4 GHz and LoRa antennas in the package. These specifications establish technical suitability, not compatibility with the existing AGAP application until custom firmware is developed and tested [1, 2]. The kit is preflashed with Meshtastic; AGAP must replace or intentionally integrate that firmware.

| Procurement finding | Evidence |
| --- | --- |
| Cheapest identified complete BLE + LoRa kit from an established distributor | Seeed SKU `102010611`, **₱681.80** each on DigiKey Philippines [3]. |
| Availability indicator | 185 units in the indexed product listing, crawled last week; other recent index views showed 188. Reconfirm the live product page at checkout. |
| Two kits | 2 × ₱681.80 = ₱1,363.60; plus the published ₱800 shipping charge for orders below ₱2,000 = ₱2,163.60. |
| Three kits | 3 × ₱681.80 = ₱2,045.40; clears the published ₱2,000 free-shipping threshold, before any applicable taxes/duties [4]. |
| Practical benefit | An extra kit for a spare or later redundancy trial at a **₱118.20 lower** estimated order-plus-shipping cost than buying only two kits by themselves. |

**Important:** DigiKey Philippines is a Philippine-facing international distributor, not a verified Philippine warehouse. Its published typical shipping time is 2–4 days, depending on location; actual delivery to Albay, import requirements, applicable duties/taxes, and free-shipping eligibility need confirmation. The product page was accessible in indexed retrieval, but a subsequent refresh returned a 403, so the listed inventory is not independently checkout-verified.

## 2. Compare bridge board suppliers and availability

These are alternative ways to purchase the same essential capability. Do not buy two different board models for the first experiment unless absolutely necessary; identical units simplify development and comparison.

| Board / exact listing | Seller or supplier | Listed unit price | Availability evidence | Buy / reference |
| --- | --- | ---: | --- | --- |
| **Seeed XIAO ESP32S3 + Wio-SX1262, SKU 102010611** | DigiKey Philippines | **₱681.80** | 185 in stock in recent indexed product page; verify at checkout. | [DigiKey product page](https://www.digikey.ph/en/products/detail/seeed-technology-co-ltd/102010611/25835813) |
| LILYGO T3-S3 ESP32-S3 + SX1262, select 915 MHz | Shopee, river1907111.ph | ₱1,576 | Listing shows SX1262/915 MHz selectable; displayed price may depend on variation. No exact stock count. | [Shopee listing](https://shopee.ph/LILYGO-T3S3-ESP32-S3-LoRa-SX1262-SX1276-SX1280-2.4G-Development-Board-WiFi-Bluetooth-Wireless-Module-0.96-Inch-OLED-Display-Type-C-i.345394400.27789756621) |
| Heltec WiFi LoRa 32 V3, 915 MHz | Shopee, Elliztronics (Antipolo, Rizal) | ₱2,144 | **Sold out** in indexed listing. | [Shopee listing](https://shopee.ph/Original-Heltec-WiFi-LoRa-32-V3-ESP32-S3-SX1262-Meshtastic-LoRaWAN-Module-915Mhz-i.1166837711.55951218811) |
| Heltec WiFi LoRa 32 V3, 863–928 MHz, 915 MHz listing | Fruugo PH, Pomeranian Official Store 2 | ₱2,449 + ₱752.99 displayed shipping | Listed in stock, imported; branded authenticity and quantity need confirmation. | [Fruugo PH listing](https://www.fruugo.ph/lora32-v3-heltec-863-928mhz-esp32-lora-dev-board-sx1262-096-inch-oled-esp32-s3-wifi-bt-lora-kit-915mhz-v3/p-556645209-1124641147) |
| Two-piece Heltec V3 868/915 MHz board bundle | Lazada, Prime Supply_Play Life | ₱3,341.15 for 2 (about ₱1,670.58 each) | Marketplace search result shows 57 sold; selected version, live stock and package contents unverified. | [Lazada search results](https://www.lazada.com.ph/tag/esp32-lora-915mhz/) |
| Heltec V3 + case + purported 3000 mAh battery | Shopee, Colette Brooks | ₱2,992 | Preorder, stated ships in 10 days; battery specifications/safety and kit contents not verified. Not recommended as default purchase. | [Shopee listing](https://shopee.ph/Heltec-1-8-Lora-V3-Dev-Board-Esp32-Sx1262-With-OLED-3000Mah-Battery-Meshtastic-Case-Kit-915Mhz-For-i.1498684953.49752053220) |
| RAK4631-9-SM-MESH-STARTER (915 MHz), base + antennas | DigiKey Philippines | ₱1,473.05 in newer index | **0 in stock** on recent distributor category page; older indexed listing showed 210 units at ₱1,409.94. Treat as unavailable/uncertain until checked. | [DigiKey product page](https://www.digikey.ph/en/products/detail/rakwireless-technology-limited/RAK4631-9-SM-MESH-STARTER/22536553) |
| RAK WisBlock LoRa BLE starter kit (AS923 listing) | Circuitrocks, Manila | ₱1,965 | **Sold out**; exact regional compatibility still requires verification. | [Circuitrocks LoRa catalog](https://circuit.rocks/collections/lora) |
| RFM95W SX1276 standalone radio module | CreateLabz | ₱620 | Product page displayed 4 units **for the 868 MHz selected variant**; 915 MHz option exists but its stock is unverified. Not a complete BLE + LoRa bridge. | [CreateLabz radio module](https://createlabz.store/collections/communication/products/rfm95w-lora-sx1276-wireless-transceiver-module) |

### Which one should AGAP choose?

| Candidate | BLE / LoRa capability | Development convenience | Procurement decision |
| --- | --- | --- | --- |
| **Seeed XIAO + Wio-SX1262** | ESP32-S3 + SX1262; both antennas supplied | USB-C, compact, no built-in OLED; USB serial for debugging | Best value for MVP; first choice if compliance and availability check out. |
| Heltec V3 | ESP32-S3 + SX1262 | Built-in OLED, convenient debugging and integrated radio board | Best alternative if preferred for ease of demonstration. |
| LILYGO T3-S3 | ESP32-S3 + SX1262 (select exact variant) | OLED and microSD slot on documented model | Backup if Seeed/Heltec cannot be ordered. |
| RAK4631 WisBlock | nRF52840 + SX1262 | Lower-power-oriented platform; different MCU/toolchain | Revisit for longer-running permanent nodes, after stock and compliance confirmation. |
| Bare ESP32 + separate LoRa module | Depends on board and radio | Requires proper RF module, antenna, external wiring, voltage checks and assembly | Only worth considering if the team already owns suitable components. |

Do not order LoRa-only modules thinking they provide Bluetooth. Likewise, an ESP8266, generic Arduino Uno, or LoRaWAN gateway is not an equivalent ready-to-use dual-radio bridge. GPS is unnecessary because AGAP's citizen phone supplies the incident's location.

## 3. Required bill of materials — bench prototype

The minimum physical setup is two functioning dual-radio kits, two USB power/data connections, and two Android devices running AGAP. A third kit is recommended because of the distributor's shipping economics. The team can use its existing PC, phones, chargers and cables if those are compatible.

| Required / recommended | Exact part or specification | Source and availability snapshot | Quantity | Unit price | Line total |
| --- | --- | --- | ---: | ---: | ---: |
| Required | Seeed XIAO ESP32S3 + Wio-SX1262 kit `102010611` | [DigiKey PH](https://www.digikey.ph/en/products/detail/seeed-technology-co-ltd/102010611/25835813), 185 indexed | 2 active + 1 spare | ₱681.80 | ₱2,045.40 |
| Required, included | Supplied 862–930 MHz-range LoRa-compatible FPC antennas | Included with each Seeed kit; verify exact supplied antenna band with manufacturer | 3 | ₱0 | ₱0 |
| Required, included | Supplied 2.4 GHz Wi-Fi/BLE antennas | Included with each Seeed kit [1] | 3 | ₱0 | ₱0 |
| Required if not owned | USB-A to USB-C data/power cable, Circuitrocks SKU 2753 (15 cm) | [Circuitrocks](https://circuit.rocks/products/usb-type-a-to-type-c-cable-6-long), 75 stock in direct listing | 2 | ₱75 | ₱150 |
| Required | Android phone with AGAP, one citizen and one responder | Existing team phones; do not purchase new phones for initial trial | 2 | ₱0 | ₱0 |
| Required | Existing laptop/desktop with USB ports | Existing development equipment | 1 | ₱0 | ₱0 |
| **Core subtotal** | Before separately charged accessory delivery/import costs | | | | **₱2,195.40** |
| Recommended for safe handling | Small ABS project box, approx. 100 × 60 × 25 mm | [Shopee IGO](https://shopee.ph/IGO-ABS-DIY-Plastic-Electronic-Project-Box-Enclosure-Instrument-100x60x25mm-i.58415180.6358599985), listed at ₱51, no exact stock count | 2 | ₱51 | ₱102 |
| Recommended measurement tool | USB voltage/current meter, Fu-labs clear mini tester | [Fu-labs](https://fulabs.ph/products/fulabs-digital-usb-mobile-power-charging-current-voltage-tester-meter-mini-usb-charger-doctor-voltmeter-ammeter-turn-transparent), 16 units displayed; confirm selected color | 1 | ₱78 | ₱78 |
| **Bench subtotal including cases and meter** | Excludes accessory shipping, tax, regulatory fees and spares beyond the third kit | | | | **₱2,375.40** |

The short USB cable is appropriate for a bench. If longer cable routing is required, PC Express lists a UGREEN USB-A to USB-C 1 m data cable at ₱239 [5]; branch inventory is not established. Use USB data-capable cables, not charge-only cables. USB port compatibility varies; use the team's correct matching ports or approved adapters.

**Suggested MVP funding request: ₱2,500–₱3,000**, excluding any nontrivial import/compliance costs; this is a budgeting allowance rather than a confirmed delivered total. Recheck every line in the cart before ordering. No soldering iron, breadboard, Arduino programmer, SIM, separate GPS, external storage or dedicated gateway is mandatory for this Seeed setup.

## 4. Portable field-trial equipment and price

Once AGAP's firmware is working on the bench and radio operation has been authorized, a portable trial requires independent power, suitable antennas, and protection against handling. Seeed recommends the supplied FPC antenna for testing rather than reliability-critical applications [1]. The following manufacturer-recommended antenna + adapter combination is physically compatible with the Wio-SX1262; the exact transmit power and antenna approval remain separate NTC requirements [6].

| Item | Model / supplier link | Availability snapshot | Qty | Unit price | Line total |
| --- | --- | --- | ---: | ---: | ---: |
| Seeed kit, including one spare | [DigiKey PH: 102010611](https://www.digikey.ph/en/products/detail/seeed-technology-co-ltd/102010611/25835813) | 185 indexed | 3 | ₱681.80 | ₱2,045.40 |
| 915 MHz SMA LoRa rod antenna, 902–928 MHz hardware range | [Seeed SKU 318020389 at DigiKey PH](https://www.digikey.ph/en/products/detail/seeed-technology-co-ltd/318020389/15277460) | 1,623 indexed, page crawled four weeks ago | 2 | ₱155.75 | ₱311.50 |
| SMA-to-I-PEX MHF1 pigtail, 120 mm | [Seeed SKU 321990397 at DigiKey PH](https://www.digikey.ph/en/products/detail/seeed-technology-co-ltd/321990397/15277462) | 168 indexed, page crawled two months ago | 2 | ₱117.14 | ₱234.28 |
| USB power/data cables | [Circuitrocks SKU 2753](https://circuit.rocks/products/usb-type-a-to-type-c-cable-6-long) | 75 indexed | 2 | ₱75 | ₱150 |
| 10,000 mAh USB power bank | [Anker Zolo 22.5W series](https://anker.ph/pages/zolo-series) | Listing shows Add to Cart; exact variant stock unverified | 2 | ₱975 | ₱1,950 |
| Protective ABS enclosure, choose size that fits electronics | [Circuitrocks IP65/NEMA 4 enclosure](https://circuit.rocks/products/weatherproof-enclosure-ip65-nema-4-abs-2) | Selected listing price and 11 stock; size-related price/stock vary | 2 | ₱152 | ₱304 |
| USB meter | [Fu-labs](https://fulabs.ph/products/fulabs-digital-usb-mobile-power-charging-current-voltage-tester-meter-mini-usb-charger-doctor-voltmeter-ammeter-turn-transparent) | 16 indexed | 1 | ₱78 | ₱78 |
| **Portable trial subtotal** | Before accessory shipping, tax, mounting and regulatory costs | | | | **₱5,073.18** |

Power banks require an actual continuous-load test. Some consumer power banks automatically turn off at low current; a rated capacity does not prove they can power two-way, continuously listening relay devices throughout the trial. Test the exact product with BLE, LoRa and the firmware enabled. Use existing suitable power banks first if the team owns any. The [official Xiaomi PH 10,000 mAh integrated-cable power bank](https://www.mi.com/ph/product/xiaomi-power-bank-10000mah-integrated-cable/buy/) was also listed at ₱1,229 with an Add to Cart button; substituting two of those increases the portable subtotal to **₱5,581.18**, before extras.

The I-PEX pigtail and SMA antenna are required together when changing from the kit's included antenna to the documented rod antenna. Keep the board's separate BLE antenna attached; do not substitute a 2.4 GHz antenna for the LoRa antenna. The case must allow safe connector clearance and ventilation, and should protect fragile antenna connectors. A bare enclosure's advertised IP rating is not a certification of the assembled device; modifications, penetrations, cabling and power-bank storage can change ingress protection. A USB power bank should not be left in a hot, wet exterior housing outside its manufacturer's specifications.

## 5. Optional equipment and later fixed-site deployment

Do **not** buy these items until the two-node architecture has been validated. This is a supply-check and planning list, not a final rooftop, solar or disaster-resilience design.

| Hardware | When required | Philippines price/availability evidence |
| --- | --- | --- |
| Regulated 5 V USB supply for each fixed indoor bridge | When the bridge runs continuously from mains. Reuse a suitable genuine phone charger if available. | [Gigahertz ASUS 5 V/2 A adapter](https://www.gigahertz.com.ph/products/asus-adapter-10w-5v-2a-2p-whusb) ₱950, pickup unavailable in the displayed branches; budget only if no existing appropriate adapter. |
| Weatherproof enclosure, larger for power system | Fixed/authorized outdoor node; the enclosure must fit equipment safely. | [Makerlab PH Twinbox 115×88×55 mm](https://makerlab.ph/products/weatherproof-enclosure-115x88x55mm-ip65-nema-4-abs) listed at ₱165 in catalog; exact variant stock not verified. Larger enclosures vary. |
| Cable glands / strain relief | Only where external cables enter enclosure; match actual cable size. | [Circuitrocks PG7 gland, 3–5 mm cable range](https://circuit.rocks/products/cable-gland-pg-7-size-0-118-to-0-169-cable-diameter-pg-7), ₱25, 10 indexed. |
| Insulating board mount/bracket and fasteners | Required for a finished installation; choose based on enclosure and actual board dimensions. | [Circuitrocks black nylon standoff kit](https://circuit.rocks/products/standoff-and-screw-black-nylon-set-m2-5-thread), ₱269, sold out. Seeed's small board may require a purpose-designed mount rather than M3 screws. Local hardware mounting allowance ₱100–300 per pair is an estimate, not a verified quote. |
| Higher-quality USB current/voltage test instrument | Useful for repeatable power measurements; basic meter suffices for an initial check. | [Circuitrocks DFRobot DFR0303](https://circuit.rocks/products/usb-power-detector-3-10v-0-3a), ₱659 with 17 units indexed. |
| Battery-backed real-time clock module such as DS3231 | Optional for a bridge operating independently of phones after complete power loss; first determine whether persistent time/phone synchronization can meet the expiry requirement. | [Makerlab DS3231 RTC](https://makerlab.ph/products/ds3231-rtc-high-precision-real-time-clock-module), ₱165, ambiguous stock (`Sale Sold out` and Add to Cart shown); [CreateLabz DS3231](https://createlabz.store/collections/memory/products/70-007) from ₱195, sold out. Use an electrically appropriate module and confirm backup-cell type/charging compatibility. |
| Backup power/UPS or engineered rechargeable battery subsystem | For a fixed emergency relay expected to stay operating during outages. | Needs measured continuous load and locally quoted equipment; USB power banks above are only supervised portable trial candidates. A reviewed power-system quote is required before purchasing. |
| Solar panel + charging controller + compatible storage | Only for remote sites with no dependable mains. | Example [Makerlab 12W PV panel with brackets](https://makerlab.ph/products/seeed-studio-high-efficiency-waterproof-pv-12w-solar-panel-w-brackets-for-easy-installation) ₱4,750, sold out. Panel alone is insufficient; professional sizing, protection, battery and charger quotes needed. |
| Permanent mounting, suitable RF feedthrough, grounding/surge protection and inspection | As applicable to the approved fixed installation. | Site-dependent and not priced responsibly without the installation survey. Obtain a separate installer quote. |

No need for an external GSM modem, GPS, solar panel, LoRaWAN gateway, Raspberry Pi, or database server on every bridge. The existing AGAP phones provide user location and the Internet synchronization path. The Seeed/Heltec board's onboard flash can support an initial bounded persistence design; validate flash endurance, retention and power-loss recovery before deciding whether extra storage is needed.

## 6. Philippine availability and delivery notes

| Supplier | Best use | Delivery / stock evidence |
| --- | --- | --- |
| DigiKey Philippines | Seeed radio kit, antenna and pigtail | Typical 2–4-day Philippine delivery; free standard shipping at ₱2,000 order value, ₱800 otherwise; duties, customs and applicable taxes may be payable. Product inventory is international distributor stock, not physical local inventory. |
| Circuitrocks (Manila) | USB cables, enclosures, measurement tools, glands and other electronics parts | Product pages advertise provincial delivery of 1–3 working days and accept school/university purchase orders; request a quotation to Albay rather than promising the timetable. |
| Makerlab PH | General components, enclosures, alternate prototyping supplies | Philippine stores/courier; some stock is store- or variant-specific. Check the product's store inventory or contact the seller. |
| Shopee / Lazada PH | Alternate board listings and inexpensive accessories | Prices/availability depend on selected variation and destination. Seller ratings, sold count or delivery badges do not guarantee the right radio variant, NTC approval, or available quantity. |
| Authorized consumer electronics stores | Power banks, USB chargers and cables | Use official brand sellers where possible. Xiaomi PH and Anker PH list USB power banks; verify actual stock and continuous load behavior. |

### Legazpi / Albay purchasing options

No physical store in Legazpi was verified as stocking the exact Seeed, Heltec or LILYGO LoRa development board. Order the radio kit online if local inventory cannot be confirmed. For ordinary cables, chargers, and power banks, these local shops can be contacted for availability before travelling:

- [ACES Albay Computer & Electronics Supplies](https://albaycomputer.com/Home/StoreLocations): main branch, G/F V & O Building, Quezon Avenue, Legazpi City; published sales email `sales@albaycomputer.com` and telephone `+63 52 480 4963`. The Yashano branch is also listed. **No exact LoRa stock verified.**
- [PC Express, SM City Legazpi](https://pcx.com.ph/blogs/pc-express-branches/pc-express-sm-city-legazpi): computer/gadget accessories; contact the store for specific USB cables or power banks. **No exact branch stock verified.**
- [JMB Albay Gadgets branches](https://jmbgadgets.com.ph/branches/): Yashano Mall, Legazpi; published contact `09088677885`. **Confirm accessory inventory; no LoRa stock verified.**

## 7. Before spending: AGAP procurement and acceptance checklist

1. Confirm with NTC Region V and the supplier whether the **exact radio board, antenna, frequency range, use and installation** may be procured and operated for the proposed research. A broad tuning range or international certification is not a Philippine permit. See the [regulatory gate in feasibility research](lora-bluetooth-mesh-research.md#6-philippine-radio-regulations-mandatory-deployment-gate).
2. Confirm the supplier's SKU, count, unit cost, included antennas and total delivery costs to Albay. For DigiKey, check the final order reaches the applicable shipping threshold and whether import tax/fees apply.
3. For alternative boards, order the actual ESP32-S3 + SX1262 variant with compatible RF hardware, not a 433 MHz-only, 2.4 GHz-only, LoRa-only, or differently wired revision. For Seeed, purchase the **complete kit** (not just the bare XIAO ESP32S3 or bare Wio-SX1262 expansion module).
4. Receive goods and match SKU/physical contents; document serial/revision, invoice and warranty. Check boards, antennas and cables for damage. Only transmit under approved conditions and with the correct antenna connected.
5. Validate USB data connectivity and the board's actual hardware behavior. Use both phones to exercise the AGAP BLE and LoRa development path with synthetic incident data. Hardware suitability does not mean stock Meshtastic will work natively with AGAP.
6. Measure active power requirements and review compliance, privacy, firmware authentication, and relay reliability before purchasing portable or fixed-outdoor equipment.

## 8. Purchasing summary

| Tier | Hardware scope | Estimated subtotal before extra shipping/tax/approval costs |
| --- | --- | ---: |
| Minimum | Three Seeed kits (two active, one spare), existing USB cables and phones | **₱2,045.40** |
| Core bench | Three kits plus two new USB data cables | **₱2,195.40** |
| Recommended bench | Core bench, two small protective cases, basic power meter | **₱2,375.40** |
| Portable trial, with Anker Zolo listed prices | Three kits, two improved LoRa antennas/adapter cables, two USB cables, two power banks, two protective enclosures, one meter | **₱5,073.18** |
| Portable trial, with Xiaomi alternative | Same as above, different power bank | **₱5,581.18** |
| Permanent installation | Weatherproof mounting, site-specific backup or solar power, compliance and deployment review | **Separate survey and quotation required** |

Start with the recommended bench tier. Do not purchase a full citywide network of bridges until the AGAP-specific bidirectional path, privacy controls and field measurements establish a benefit over phone-only relaying.

## 9. Source notes

All prices and availability were researched on 25 November 2026; individual search index crawl ages range from recent days to several months. Exact stock, delivery dates, freight cost, product variations, import approvals and purchase eligibility are **not** confirmed by this report. Direct product links appear in the tables above.

1. Seeed Studio, [XIAO ESP32S3 & Wio-SX1262 kit documentation](https://wiki.seeedstudio.com/wio_sx1262_with_xiao_esp32s3_kit/) — complete parts list, antenna guidance, radio/BLE capabilities, power, size.
2. Seeed Studio, [manufacturer product data sheet, SKU 102010611](https://files.seeedstudio.com/Bazaar/product_pdf/102010611.pdf) — kit identification and component capabilities.
3. DigiKey PH, [product 1597-102010611-ND](https://www.digikey.ph/en/products/detail/seeed-technology-co-ltd/102010611/25835813) — price and indexed inventory.
4. DigiKey PH, [delivery time and cost](https://www.digikey.ph/en/help-support/delivery-information/delivery-time-and-cost) — Philippine shipping threshold and import terms.
5. PC Express, [cable catalog](https://pcx.com.ph/collections/new-products?filter.p.product_type=Cables) — UGREEN USB cable price reference.
6. Seeed Studio, [LoRa antenna selection guide](https://wiki.seeedstudio.com/lora_antenna_selection_guide/) — documented SMA antenna and I-PEX cable pairing. Hardware frequency coverage is not operating authorization.
7. [LILYGO T3-S3 specifications](https://wiki.lilygo.cc/products/t3-series/t3-s3/), [Heltec WiFi LoRa 32 V3 specifications](https://heltec.org/project/wifi-lora-32-v3), and [RAK4631 technical documentation](https://docs.rakwireless.com/product-categories/wisblock/rak4631/) — comparison of alternative bridge platforms.
