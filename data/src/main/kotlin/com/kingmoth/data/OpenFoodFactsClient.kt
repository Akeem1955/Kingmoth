package com.kingmoth.data

import com.kingmoth.data.remote.ApiResult
import com.kingmoth.protocol.ErrorDto
import com.kingmoth.protocol.FoodCandidateDto
import com.kingmoth.protocol.FoodCandidatesDto
import com.kingmoth.protocol.FoodSource
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.io.IOException

/**
 * Reads products from the Open Food Facts API. Open Food Facts asks API users to send a descriptive User-Agent;
 * no key is needed.
 */
class OpenFoodFactsClient(
    private val http: HttpClient,
    private val userAgent: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The product for [barcode]. An unknown barcode returns an empty list. */
    suspend fun product(barcode: String): ApiResult<FoodCandidatesDto> {
        if (barcode.isEmpty() || !barcode.all(Char::isDigit)) {
            return ApiResult.Refused(BAD_REQUEST, ErrorDto("bad_barcode", "That barcode could not be read."))
        }
        return try {
            val response =
                http.get(
                    "$BASE/api/v2/product/$barcode.json?fields=$FIELDS",
                ) { header("User-Agent", userAgent) }
            if (response.status.isSuccess() || response.status.value == NOT_FOUND) {
                ApiResult.Ok(FoodCandidatesDto(listOfNotNull(parse(response.bodyAsText()))))
            } else {
                ApiResult.Refused(
                    response.status.value,
                    ErrorDto("off_${response.status.value}", "The food database did not answer."),
                )
            }
        } catch (e: IOException) {
            ApiResult.Offline(e.message ?: "network error")
        } catch (e: HttpRequestTimeoutException) {
            ApiResult.Offline(e.message ?: "timeout")
        }
    }

    /** Reads one product. A product without calories and all three macros is treated as not found. */
    private fun parse(body: String): FoodCandidateDto? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject
        val product = root?.get("product") as? JsonObject
        val nutriments = product?.get("nutriments") as? JsonObject

        fun value(key: String): Double? = (nutriments?.get(key) as? JsonPrimitive)?.doubleOrNull
        val name = (product?.get("product_name") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        val values =
            listOf(value("energy-kcal_100g"), value("proteins_100g"), value("carbohydrates_100g"), value("fat_100g"))
        val complete = values.filterNotNull()
        return if (name == null || complete.size != values.size) {
            null
        } else {
            FoodCandidateDto(
                name = name,
                source = FoodSource.OPEN_FOOD_FACTS,
                kcalPer100g = complete[0],
                proteinPer100g = complete[1],
                carbsPer100g = complete[2],
                fatPer100g = complete[INDEX_FAT],
                servingGrams = (product["serving_quantity"] as? JsonPrimitive)?.doubleOrNull,
            )
        }
    }

    private companion object {
        const val BASE = "https://world.openfoodfacts.org"
        const val FIELDS = "product_name,nutriments,serving_quantity"
        const val BAD_REQUEST = 400
        const val NOT_FOUND = 404
        const val INDEX_FAT = 3
    }
}
