# Pantry Tracker

Pantry Tracker is an offline-first Android app for tracking grocery and household provisions by pack. Scan a barcode, name the product once if needed, and keep the pantry and restock list up to date as packs are added or emptied.

## MVP features

- Scan EAN/UPC barcodes, Code 128, and QR codes with Google Play services' code scanner.
- Look up supported food product names in Open Food Facts. The first lookup sends the scanned numeric barcode to that service; product coverage varies, so uncatalogued items can be named once and are then recognized offline.
- Add items manually, including products without barcodes.
- Record pack counts, mark a pack empty, and see monthly consumption.
- Set a restock threshold. Items at or below it appear on the shopping list, which shows how many packs are needed to get above the threshold.
- Keep pantry data and stock history in a local Room database. No account or app backend is used.

Product data lookup is provided by [Open Food Facts](https://world.openfoodfacts.org/), whose product database is available under the Open Database License (ODbL).

## Build and run

Open the project in Android Studio with JDK 17+ and Android SDK 35 installed, then run the `app` configuration on an Android device or emulator (API 23+). Barcode scanning requires Google Play services. If the scanner is unavailable, items can still be added manually.

Run unit tests from Android Studio or with the Gradle wrapper:

```sh
./gradlew test
```

## Notes

The shopping list is driven by current stock and each item's restock threshold. To track multiple identical packs, use **Add one pack** and **Mark one empty**; scanning a saved barcode asks which action to take. New products start with one pack in stock and a restock threshold of zero by default.
