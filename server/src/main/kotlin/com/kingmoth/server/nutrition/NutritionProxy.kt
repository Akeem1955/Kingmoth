package com.kingmoth.server.nutrition

import com.kingmoth.protocol.FoodCandidateDto
import com.kingmoth.protocol.FoodSource
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.Base64

/** Why a nutrition lookup failed. */
sealed interface NutritionError {
    /** The server has no Gemini key or model configured. */
    data object NotConfigured : NutritionError

    /** Gemini answered with an error. */
    data class Upstream(
        val status: Int,
    ) : NutritionError

    /** Gemini's answer could not be read. */
    data object BadResponse : NutritionError
}

/** A nutrition lookup result. */
sealed interface NutritionResult {
    /** The matching foods. Empty means nothing was found. */
    data class Found(
        val foods: List<FoodCandidateDto>,
    ) : NutritionResult

    /** The lookup failed. No nutrient values are returned. */
    data class Failed(
        val error: NutritionError,
    ) : NutritionResult
}

private val json = Json { ignoreUnknownKeys = true }

/**
 * The Nutrition_Proxy. Both text search and Food_Photos go to the Gemini API, which returns each food with its
 * calories and macros per 100 g under a JSON response schema. Barcodes are looked up on the device through Open
 * Food Facts instead. Photos are held in memory for the one request and never stored or logged.
 */
class NutritionProxy(
    private val http: HttpClient,
    private val geminiApiKey: String?,
    private val geminiModel: String?,
) {
    /** Foods matching a typed name, such as "jollof rice". */
    suspend fun search(query: String): NutritionResult =
        generate(listOf(textPart(SEARCH_PROMPT + query.take(MAX_QUERY))), photo = false)

    /** Every food visible in a JPEG Food_Photo, with an estimated eaten weight. */
    suspend fun photo(jpeg: ByteArray): NutritionResult =
        generate(listOf(textPart(PHOTO_PROMPT), imagePart(jpeg)), photo = true)

    private suspend fun generate(
        parts: List<JsonObject>,
        photo: Boolean,
    ): NutritionResult {
        val key = geminiApiKey
        val model = geminiModel
        if (key == null || model == null) return NutritionResult.Failed(NutritionError.NotConfigured)
        val response =
            http.post("$GEMINI_BASE/$model:generateContent") {
                header("x-goog-api-key", key)
                contentType(ContentType.Application.Json)
                setBody(request(parts).toString())
            }
        val foods =
            if (response.status.isSuccess()) {
                runCatching { json.parseToJsonElement(response.bodyAsText()) }.getOrNull()?.let { parse(it, photo) }
            } else {
                null
            }
        return when {
            !response.status.isSuccess() -> NutritionResult.Failed(NutritionError.Upstream(response.status.value))
            foods == null -> NutritionResult.Failed(NutritionError.BadResponse)
            else -> NutritionResult.Found(foods)
        }
    }

    private fun request(parts: List<JsonObject>): JsonObject =
        buildJsonObject {
            putJsonArray("contents") { add(buildJsonObject { putJsonArray("parts") { parts.forEach { add(it) } } }) }
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                put("responseSchema", json.parseToJsonElement(RESPONSE_SCHEMA))
            }
        }

    private fun textPart(text: String): JsonObject = buildJsonObject { put("text", text) }

    private fun imagePart(jpeg: ByteArray): JsonObject =
        buildJsonObject {
            putJsonObject("inline_data") {
                put("mime_type", "image/jpeg")
                put("data", Base64.getEncoder().encodeToString(jpeg))
            }
        }

    /**
     * Reads the food list Gemini returns under the response schema, or null when the answer has another shape.
     * Entries with a missing or negative value are dropped rather than shown with invented numbers.
     */
    private fun parse(
        body: JsonElement,
        photo: Boolean,
    ): List<FoodCandidateDto>? {
        val text =
            (body as? JsonObject)
                ?.get("candidates")
                .firstObject()
                ?.get("content")
                ?.let { it as? JsonObject }
                ?.get("parts")
                .firstObject()
                ?.get("text")
                ?.let { (it as? JsonPrimitive)?.content }
        val items = text?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() as? JsonArray }
        return items?.mapNotNull { (it as? JsonObject)?.let { item -> candidate(item, photo) } }
    }

    private fun candidate(
        item: JsonObject,
        photo: Boolean,
    ): FoodCandidateDto? {
        fun number(key: String): Double? = (item[key] as? JsonPrimitive)?.doubleOrNull?.takeIf { it >= 0 }
        val name = (item["name"] as? JsonPrimitive)?.content?.trim().orEmpty()
        val macros =
            listOf(number("kcalPer100g"), number("proteinPer100g"), number("carbsPer100g"), number("fatPer100g"))
        val values = macros.filterNotNull()
        val grams = number("grams")?.takeIf { it > 0 }
        val usable = name.isNotEmpty() && values.size == macros.size && (!photo || grams != null)
        return if (!usable) {
            null
        } else {
            FoodCandidateDto(
                name = name,
                source = FoodSource.GEMINI,
                kcalPer100g = values[KCAL],
                proteinPer100g = values[PROTEIN],
                carbsPer100g = values[CARBS],
                fatPer100g = values[FAT],
                servingGrams = if (photo) null else grams,
                estimatedGrams = if (photo) grams else null,
            )
        }
    }

    private fun JsonElement?.firstObject(): JsonObject? = (this as? JsonArray)?.firstOrNull() as? JsonObject

    private companion object {
        const val GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
        const val MAX_QUERY = 100
        const val KCAL = 0
        const val PROTEIN = 1
        const val CARBS = 2
        const val FAT = 3
        const val SEARCH_PROMPT =
            "You are a nutrition database. List up to 8 foods that match the search below, most likely first. " +
                "Give calories, protein, carbohydrate and fat per 100 g, " +
                "and in 'grams' a typical single serving weight. " +
                "If nothing edible matches, return an empty list. Search: "
        const val PHOTO_PROMPT =
            "List every distinct food visible in this meal photo. " +
                "For each, give a short food name, calories, protein, carbohydrate and fat per 100 g, " +
                "and in 'grams' your best estimate of the weight shown. " +
                "If there is no food in the photo, return an empty list."
        const val RESPONSE_SCHEMA =
            """{"type":"ARRAY","items":{"type":"OBJECT","properties":{"name":{"type":"STRING"},""" +
                """"grams":{"type":"NUMBER"},"kcalPer100g":{"type":"NUMBER"},"proteinPer100g":{"type":"NUMBER"},""" +
                """"carbsPer100g":{"type":"NUMBER"},"fatPer100g":{"type":"NUMBER"}},""" +
                """"required":["name","grams","kcalPer100g","proteinPer100g","carbsPer100g","fatPer100g"]}}"""
    }
}
