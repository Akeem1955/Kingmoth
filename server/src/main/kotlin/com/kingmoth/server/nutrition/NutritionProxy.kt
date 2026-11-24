package com.kingmoth.server.nutrition

import com.kingmoth.protocol.FoodCandidateDto
import com.kingmoth.protocol.FoodSource
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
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
    /** The server has no API key for this lookup. */
    data object NotConfigured : NutritionError

    /** The upstream API answered with an error. */
    data class Upstream(
        val status: Int,
    ) : NutritionError

    /** The upstream answer could not be read. */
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

/** A food Gemini saw in a Food_Photo, before its nutrients are looked up. */
private data class IdentifiedFood(
    val name: String,
    val estimatedGrams: Double,
)

private val json = Json { ignoreUnknownKeys = true }

/**
 * The Nutrition_Proxy. Text search goes to USDA FoodData Central. Food_Photos go to Gemini, which only names the
 * foods and estimates grams; every nutrient value then comes from USDA. Photos are held in memory for the one
 * request and never stored or logged.
 */
class NutritionProxy(
    private val http: HttpClient,
    private val usdaApiKey: String?,
    private val geminiApiKey: String?,
    private val geminiModel: String?,
) {
    /** Searches USDA FoodData Central. */
    suspend fun search(
        query: String,
        limit: Int = SEARCH_LIMIT,
    ): NutritionResult {
        val key = usdaApiKey ?: return NutritionResult.Failed(NutritionError.NotConfigured)
        val response =
            http.get(USDA_SEARCH) {
                parameter("api_key", key)
                parameter("query", query)
                parameter("pageSize", limit)
                parameter("dataType", "Foundation,SR Legacy,Survey (FNDDS),Branded")
            }
        return read(response) { body ->
            (body as? JsonObject)
                ?.get("foods")
                ?.let {
                    it as? JsonArray
                }?.map { it as? JsonObject }
                ?.mapNotNull { it?.let(::usdaFood) }
        }
    }

    /** Identifies the foods in a JPEG Food_Photo with Gemini, then looks each one up in USDA. */
    suspend fun photo(jpeg: ByteArray): NutritionResult {
        val key = geminiApiKey
        val model = geminiModel
        if (key == null || model == null) return NutritionResult.Failed(NutritionError.NotConfigured)
        val response =
            http.post("$GEMINI_BASE/$model:generateContent") {
                header("x-goog-api-key", key)
                contentType(ContentType.Application.Json)
                setBody(geminiRequest(jpeg).toString())
            }
        val identified = read(response) { parseGemini(it) }
        return if (identified is NutritionResult.Found) withUsdaNutrients(identified.foods) else identified
    }

    /** Replaces each identified name with its best USDA match, keeping Gemini's gram estimate. */
    private suspend fun withUsdaNutrients(identified: List<FoodCandidateDto>): NutritionResult {
        val matched = mutableListOf<FoodCandidateDto>()
        for (item in identified) {
            when (val found = search(item.name, 1)) {
                is NutritionResult.Found ->
                    found.foods.firstOrNull()?.let {
                        matched +=
                            it.copy(estimatedGrams = item.estimatedGrams)
                    }
                is NutritionResult.Failed -> return found
            }
        }
        return NutritionResult.Found(matched)
    }

    /** Turns an upstream response into a result: errors map to [NutritionError], unreadable bodies to BadResponse. */
    private suspend fun read(
        response: HttpResponse,
        parse: (JsonElement) -> List<FoodCandidateDto>?,
    ): NutritionResult {
        if (!response.status.isSuccess()) return NutritionResult.Failed(NutritionError.Upstream(response.status.value))
        val parsed = runCatching { json.parseToJsonElement(response.bodyAsText()) }.getOrNull()?.let(parse)
        return parsed?.let { NutritionResult.Found(it) } ?: NutritionResult.Failed(NutritionError.BadResponse)
    }

    private fun usdaFood(food: JsonObject): FoodCandidateDto? {
        val nutrients = (food["foodNutrients"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

        fun amount(vararg numbers: String): Double? =
            nutrients
                .firstOrNull {
                    (it["nutrientNumber"] as? JsonPrimitive)?.content in numbers
                }?.let { (it["value"] as? JsonPrimitive)?.doubleOrNull }
        val values =
            listOf(amount(USDA_KCAL, USDA_KCAL_ATWATER), amount(USDA_PROTEIN), amount(USDA_CARBS), amount(USDA_FAT))
        val name = (food["description"] as? JsonPrimitive)?.content
        // A food missing any macro value is skipped rather than shown with an invented 0.
        val complete = values.filterNotNull()
        return if (name == null || complete.size != values.size) {
            null
        } else {
            FoodCandidateDto(
                name = name,
                source = FoodSource.USDA,
                kcalPer100g = complete[KCAL],
                proteinPer100g = complete[PROTEIN],
                carbsPer100g = complete[CARBS],
                fatPer100g = complete[FAT],
                servingGrams = (food["servingSize"] as? JsonPrimitive)?.doubleOrNull,
            )
        }
    }

    private fun geminiRequest(jpeg: ByteArray): JsonObject =
        buildJsonObject {
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        putJsonArray("parts") {
                            add(buildJsonObject { put("text", PHOTO_PROMPT) })
                            add(
                                buildJsonObject {
                                    putJsonObject("inline_data") {
                                        put("mime_type", "image/jpeg")
                                        put("data", Base64.getEncoder().encodeToString(jpeg))
                                    }
                                },
                            )
                        }
                    },
                )
            }
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                put("responseSchema", json.parseToJsonElement(RESPONSE_SCHEMA))
            }
        }

    /**
     * Reads the list Gemini returns under the response schema. Each entry becomes a name-only candidate; the
     * nutrient fields are filled from USDA afterwards. Returns null when the answer has another shape.
     */
    private fun parseGemini(body: JsonElement): List<FoodCandidateDto>? {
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
        return items?.mapNotNull { element ->
            val item = element as? JsonObject
            val name = (item?.get("name") as? JsonPrimitive)?.content?.trim().orEmpty()
            val grams = (item?.get("estimatedGrams") as? JsonPrimitive)?.doubleOrNull ?: 0.0
            IdentifiedFood(name, grams).takeIf { name.isNotEmpty() && grams > 0 }?.let {
                FoodCandidateDto(it.name, FoodSource.USDA, 0.0, 0.0, 0.0, 0.0, null, it.estimatedGrams)
            }
        }
    }

    private fun JsonElement?.firstObject(): JsonObject? = (this as? JsonArray)?.firstOrNull() as? JsonObject

    private companion object {
        const val SEARCH_LIMIT = 15
        const val KCAL = 0
        const val PROTEIN = 1
        const val CARBS = 2
        const val FAT = 3
        const val USDA_SEARCH = "https://api.nal.usda.gov/fdc/v1/foods/search"
        const val GEMINI_BASE = "https://generativelanguage.googleapis.com/v1beta/models"
        const val USDA_KCAL = "208"
        const val USDA_KCAL_ATWATER = "957"
        const val USDA_PROTEIN = "203"
        const val USDA_CARBS = "205"
        const val USDA_FAT = "204"
        const val PHOTO_PROMPT =
            "List every distinct food visible in this meal photo. For each, give a short generic food name " +
                "suitable for a nutrition database search, and your best estimate of its weight in grams."
        const val RESPONSE_SCHEMA =
            """{"type":"ARRAY","items":{"type":"OBJECT","properties":{"name":{"type":"STRING"},""" +
                """"estimatedGrams":{"type":"NUMBER"}},"required":["name","estimatedGrams"]}}"""
    }
}
