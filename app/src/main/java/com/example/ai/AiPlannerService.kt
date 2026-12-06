package com.example.ai

import android.util.Log
import com.example.data.models.HouseListing
import com.example.data.models.RentalCategory
import com.example.data.models.RentalItem
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

object AiPlannerService {
    private const val TAG = "AiPlannerService"
    private const val PRIMARY_TIMEOUT_MS = 28_000L
    private const val FALLBACK_TIMEOUT_MS = 30_000L

    private val renterBundleItemSchema = Schema.obj(
        properties = mapOf(
            "bundleTitle" to Schema.string(
                description = "Editorial 3 to 6 word kit or bundle name (e.g. 'Golden Hour Beach Kit')"
            ),
            "rationale" to Schema.string(
                description = "1 to 2 clear sentences explaining how these real neighborhood listings fit the user's trip or project"
            ),
            "matchedItemIds" to Schema.array(
                items = Schema.string(),
                description = "Exact id strings copied verbatim from AVAILABLE_GEAR_ITEMS. Never invent IDs."
            ),
            "matchedHouseIds" to Schema.array(
                items = Schema.string(),
                description = "Exact id strings copied verbatim from AVAILABLE_MONTHLY_HOMES if housing was requested or relevant, otherwise empty array."
            ),
            "recommendedTips" to Schema.string(
                description = "Short practical tip on pickup, pairing, or budget"
            )
        )
    )

    private val renterPlannerSchema = Schema.obj(
        properties = mapOf(
            "assistantSummary" to Schema.string(
                description = "Friendly 1 to 2 sentence overview of how the live neighborhood catalog matches this goal"
            ),
            "bundles" to Schema.array(
                items = renterBundleItemSchema,
                description = "1 to 3 curated bundles built strictly from the provided catalog IDs"
            ),
            "missingGear" to Schema.array(
                items = Schema.string(),
                description = "Specific gear or essentials helpful for the user's goal that are NOT present in the provided catalog (0 to 4 short phrases)"
            )
        )
    )

    private val hostOpportunityItemSchema = Schema.obj(
        properties = mapOf(
            "suggestedTitle" to Schema.string(
                description = "Specific 3 to 7 word item title a neighbor could list (e.g. 'Carbon Travel Tripod with Ball Head')"
            ),
            "categoryKey" to Schema.enumeration(
                values = RentalCategory.entries.map { it.name },
                description = "Matching Loop RentalCategory enum key"
            ),
            "whyInDemand" to Schema.string(
                description = "1 to 2 sentences explaining the local demand gap or how it pairs with existing neighborhood listings"
            ),
            "suggestedDailyRateInr" to Schema.integer(
                description = "Fair daily peer-to-peer rental price in INR"
            ),
            "recommendedDepositInr" to Schema.integer(
                description = "Fair refundable security deposit in INR"
            ),
            "draftDescription" to Schema.string(
                description = "Ready-to-edit 2-sentence listing description the host can publish after adding photos"
            )
        )
    )

    private val hostInsightsSchema = Schema.obj(
        properties = mapOf(
            "marketSummary" to Schema.string(
                description = "Concise 2-sentence summary of what the neighborhood currently has plenty of versus where hosts can earn more"
            ),
            "opportunities" to Schema.array(
                items = hostOpportunityItemSchema,
                description = "3 to 4 concrete, realistic item opportunities for a local host"
            )
        )
    )

    private val renterGenerationConfig = generationConfig {
        responseMimeType = "application/json"
        responseSchema = renterPlannerSchema
    }

    private val hostGenerationConfig = generationConfig {
        responseMimeType = "application/json"
        responseSchema = hostInsightsSchema
    }

    private val primaryRenterModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiAiService.PRIMARY_MODEL,
            generationConfig = renterGenerationConfig
        )
    }

    private val liteRenterModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiAiService.LITE_FALLBACK_MODEL,
            generationConfig = renterGenerationConfig
        )
    }

    private val primaryHostModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiAiService.PRIMARY_MODEL,
            generationConfig = hostGenerationConfig
        )
    }

    private val liteHostModel by lazy {
        Firebase.ai.generativeModel(
            modelName = GeminiAiService.LITE_FALLBACK_MODEL,
            generationConfig = hostGenerationConfig
        )
    }

    suspend fun planRenterBundles(
        query: String,
        duration: TripDurationOption,
        budgetTier: BudgetTierOption,
        availableItems: List<RentalItem>,
        availableHouses: List<HouseListing>,
        onStatusUpdate: (String) -> Unit = {}
    ): Result<HydratedRenterPlan> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            return Result.failure(IllegalArgumentException("Describe what you're planning so AI can build your bundle."))
        }

        val catalogDigest = AiCatalogGrounding.buildRenterCatalogDigest(availableItems, availableHouses)
        val budgetRule = budgetTier.maxDailyInr?.let {
            "Target daily gear budget cap: roughly ₹$it/day total per bundle where possible."
        } ?: "No strict daily budget cap; suggest practical value."

        val prompt = buildString {
            appendLine("You are the Smart Trip & Project Bundle Concierge for Loop, an Indian neighborhood sharing marketplace.")
            appendLine("USER GOAL: \"$trimmedQuery\"")
            appendLine("RENTAL DURATION: ${duration.label} (${duration.days} day(s))")
            appendLine("BUDGET PREFERENCE: $budgetRule")
            appendLine()
            appendLine("STRICT GROUNDING RULES:")
            appendLine("1. You MUST ONLY reference exact item IDs from AVAILABLE_GEAR_ITEMS or house IDs from AVAILABLE_MONTHLY_HOMES below.")
            appendLine("2. NEVER fabricate IDs, listings, or prices. If no listing matches part of the request, put that needed item in `missingGear`.")
            appendLine("3. Assemble 1 to 3 distinct, practical bundles (e.g., an Essentials Kit vs Complete Kit, or Home + Setup Kit if housing fits the prompt).")
            appendLine("4. If nothing in the catalog matches at all, return an empty `bundles` array, explain honestly in `assistantSummary`, and list helpful items in `missingGear`.")
            appendLine()
            appendLine(catalogDigest)
        }

        return try {
            onStatusUpdate("Matching live neighborhood gear & homes...")
            val (rawJson, modelUsed) = withContext(Dispatchers.IO) {
                GeminiAiService.executeWithLiteFallback(
                    primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                    fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                    onStatusUpdate = { status ->
                        withContext(Dispatchers.Main) { onStatusUpdate(status) }
                    },
                    onRefreshToken = { GeminiAiService.refreshAppCheckTokenBestEffort() },
                    primaryCall = {
                        val response = withTimeout(PRIMARY_TIMEOUT_MS) {
                            primaryRenterModel.generateContent(prompt)
                        }
                        response.text?.takeIf { it.isNotBlank() }
                            ?: throw IllegalStateException("Gemini returned an empty bundle plan.")
                    },
                    fallbackCall = {
                        val response = withTimeout(FALLBACK_TIMEOUT_MS) {
                            liteRenterModel.generateContent(prompt)
                        }
                        response.text?.takeIf { it.isNotBlank() }
                            ?: throw IllegalStateException("Gemini Lite returned an empty bundle plan.")
                    }
                )
            }

            val plan = AiCatalogGrounding.resolveRenterPlan(
                rawJson = rawJson,
                query = trimmedQuery,
                duration = duration,
                budgetTier = budgetTier,
                availableItems = availableItems,
                availableHouses = availableHouses,
                modelUsed = modelUsed
            )
            Result.success(plan)
        } catch (t: TimeoutCancellationException) {
            Log.e(TAG, "Bundle planning timed out", t)
            Result.failure(Exception(GeminiAiService.formatFriendlyError(t, isPhoto = false), t))
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.e(TAG, "Bundle planning failed", e)
            Result.failure(Exception(GeminiAiService.formatFriendlyError(e, isPhoto = false), e))
        }
    }

    suspend fun analyzeHostOpportunities(
        focusTopic: String,
        allItems: List<RentalItem>,
        allHouses: List<HouseListing>,
        myItems: List<RentalItem>,
        myHouses: List<HouseListing>,
        onStatusUpdate: (String) -> Unit = {}
    ): Result<HydratedHostInsights> {
        val normalizedFocus = focusTopic.trim().ifBlank { "High-demand neighborhood gear gaps" }
        val marketDigest = AiCatalogGrounding.buildHostMarketDigest(
            allItems = allItems,
            allHouses = allHouses,
            myItems = myItems,
            myHouses = myHouses
        )

        val prompt = buildString {
            appendLine("You are a marketplace advisor for hosts on Loop, a coastal Indian peer-to-peer rental community.")
            appendLine("HOST FOCUS: \"$normalizedFocus\"")
            appendLine("Analyze the live category supply and existing examples below, then suggest 3 to 4 realistic, everyday items a local host could list next.")
            appendLine("Avoid duplicating items the host already owns in HOST_OWN_LISTINGS; instead suggest complementary accessories or underserved categories.")
            appendLine("Price all daily rates and refundable deposits realistically in Indian Rupees (INR).")
            appendLine()
            appendLine(marketDigest)
        }

        return try {
            onStatusUpdate("Analyzing local supply & host opportunities...")
            val (rawJson, modelUsed) = withContext(Dispatchers.IO) {
                GeminiAiService.executeWithLiteFallback(
                    primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                    fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                    onStatusUpdate = { status ->
                        withContext(Dispatchers.Main) { onStatusUpdate(status) }
                    },
                    onRefreshToken = { GeminiAiService.refreshAppCheckTokenBestEffort() },
                    primaryCall = {
                        val response = withTimeout(PRIMARY_TIMEOUT_MS) {
                            primaryHostModel.generateContent(prompt)
                        }
                        response.text?.takeIf { it.isNotBlank() }
                            ?: throw IllegalStateException("Gemini returned empty host insights.")
                    },
                    fallbackCall = {
                        val response = withTimeout(FALLBACK_TIMEOUT_MS) {
                            liteHostModel.generateContent(prompt)
                        }
                        response.text?.takeIf { it.isNotBlank() }
                            ?: throw IllegalStateException("Gemini Lite returned empty host insights.")
                    }
                )
            }

            val insights = AiCatalogGrounding.resolveHostInsights(
                rawJson = rawJson,
                focusTopic = normalizedFocus,
                modelUsed = modelUsed
            )
            Result.success(insights)
        } catch (t: TimeoutCancellationException) {
            Log.e(TAG, "Host insights timed out", t)
            Result.failure(Exception(GeminiAiService.formatFriendlyError(t, isPhoto = false), t))
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.e(TAG, "Host insights failed", e)
            Result.failure(Exception(GeminiAiService.formatFriendlyError(e, isPhoto = false), e))
        }
    }
}
