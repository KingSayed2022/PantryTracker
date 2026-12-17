package com.kingsayed.pantrytracker.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ProductLookup(
    val name: String?,
    val notice: String?
)

suspend fun lookupProductName(barcode: String): ProductLookup = withContext(Dispatchers.IO) {
    if (!barcode.matches(Regex("\\d{8,14}"))) {
        return@withContext ProductLookup(
            name = null,
            notice = "This code is not in the food catalog. Name it once to save it."
        )
    }

    val connection = URL(
        "https://world.openfoodfacts.org/api/v2/product/$barcode.json?fields=product_name,brands"
    ).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "PantryTracker/1.0 (Android)")

        if (connection.responseCode !in 200..299) {
            return@withContext ProductLookup(
                name = null,
                notice = "Product lookup is unavailable. Name it once to save it."
            )
        }
        val response = connection.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(response)
        if (json.optInt("status") != 1) {
            return@withContext ProductLookup(
                name = null,
                notice = "Product not found online. Name it once to save it."
            )
        }
        val product = json.optJSONObject("product") ?: JSONObject()
        val productName = product.optString("product_name").trim()
        val brand = product.optString("brands")
            .split(',')
            .firstOrNull()
            ?.trim()
            .orEmpty()
        val name = when {
            productName.isBlank() -> brand
            brand.isBlank() || productName.contains(brand, ignoreCase = true) -> productName
            else -> "$brand $productName"
        }.take(100).takeIf { it.isNotBlank() }
        ProductLookup(
            name = name,
            notice = if (name == null) "Product has no name in the catalog. Name it once to save it." else null
        )
    } catch (error: IOException) {
        ProductLookup(name = null, notice = "Product lookup failed. Name it once to save it.")
    } catch (error: JSONException) {
        ProductLookup(name = null, notice = "Product details were unreadable. Name it once to save it.")
    } finally {
        connection.disconnect()
    }
}
