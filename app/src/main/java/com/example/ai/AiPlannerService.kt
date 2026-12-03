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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

object AiPlannerService {
    private const val TAG = "AiPlannerService"
    private const val PRIMARY_TIMEOUT_MS = 28_000L
    private const val FALLBACK_TIMEOUT_MS = 30_000L
    private const val TRANSIENT_RETRY_DELAY_MS = 650L

    private val renterBundleItemSchema = Schema.obj(
        properties = mapOf(
            "bundleTitle" to Schema.string(
                description = "Editorial 3 to 6 word kit or bundle name (e.g. 'Golden Hour Beach Kit')"
            ),
            "rationale" to Schema.string(
                description = "1 to 2 clear sentences explaining how these real neighborhood listings fit the user's trip or follow-up refinement"
            ),
            "matchedItemIds" to Schema.array(
                items = Schema.string(),
                description = "Exact id strings copied verbatim from AVAILABLE_GEAR_ITEMS. Never invent IDs or include USER_EXCLUDED_DO_NOT_SUGGEST_IDS."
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
                description = "Friendly 1 to 2 sentence overview of how the live neighborhood catalog matches this goal or refinement"
            ),
            "appliedAdjustments" to Schema.array(
                items = Schema.string(),
                description = "2 to 4 crisp tags summarizing applied constraints (e.g. 'Under ₹1,000/day', 'White Town', 'Audio Added')"
            ),
            "bundles" to Schema.array(
                items = renterBundleItemSchema,
                description = "1 to 3 curated bundles built strictly from the provided catalog IDs"
            ),
            "missingGear" to Schema.array(
                items = Schema.string(),
                description = "Specific gear or essentials helpful for the user's goal that are NOT present in the provided catalog (0 to 4 short phrases)"
            ),
            "followUpSuggestions" to Schema.array(
                items = Schema.string(),
                description = "3 to 4 short clickable follow-up refinements tailored to these results (e.g. 'Keep total under ₹1,000/day', 'Add a flat nearby')"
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
                description = "Concise 2-sentence summary answering the host's focus or follow-up question from live supply"
            ),
            "appliedAdjustments" to Schema.array(
                items = Schema.string(),
                description = "1 to 3 crisp tags summarizing the focus applied (e.g. 'Low Investment', 'Pairs With Cameras')"
            ),
            "opportunities" to Schema.array(
                items = hostOpportunityItemSchema,
                description = "3 to 4 concrete, realistic item opportunities for a local host"
            ),
            "followUpSuggestions" to Schema.array(
                items = Schema.string(),
                description = "3 to 4 clickable follow-up prompts for the host to explore next"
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
        conversationHistory: List<RenterConversationTurn> = emptyList(),
        pinnedItemIds: Set<String> = emptySet(),
        excludedItemIds: Set<String> = emptySet(),
        pinnedHouseIds: Set<String> = emptySet(),
        excludedHouseIds: Set<String> = emptySet(),
        onStatusUpdate: (String) -> Unit = {}
    ): Result<HydratedRenterPlan> {
        val trimmedQuery = query.trim().ifBlank { "Weekend neighborhood essentials" }
        val catalogDigest = AiCatalogGrounding.buildRenterCatalogDigest(
            items = availableItems,
            houses = availableHouses,
            excludedItemIds = excludedItemIds,
            excludedHouseIds = excludedHouseIds
        )
        val historyBlock = AiCatalogGrounding.buildRenterConversationHistoryPrompt(
            turns = conversationHistory,
            pinnedItemIds = pinnedItemIds,
            excludedItemIds = excludedItemIds,
            pinnedHouseIds = pinnedHouseIds,
            excludedHouseIds = excludedHouseIds,
            availableItems = availableItems,
            availableHouses = availableHouses
        )

        val budgetRule = budgetTier.maxDailyInr?.let {
            "Target daily gear budget cap: roughly ₹$it/day total per bundle where possible."
        } ?: "No strict daily budget cap unless specified in the user's message; suggest practical value."

        val prompt = buildString {
            appendLine("You are the Smart Trip & Project Bundle Concierge for Loop, an Indian neighborhood sharing marketplace.")
            appendLine("CURRENT USER INSTRUCTION: \"$trimmedQuery\"")
            appendLine("RENTAL DURATION: ${duration.label} (${duration.days} day(s))")
            appendLine("BUDGET PREFERENCE: $budgetRule")
            if (historyBlock.isNotBlank()) {
                appendLine()
                appendLine(historyBlock)
            }
            appendLine()
            appendLine("STRICT GROUNDING RULES:")
            appendLine("1. ONLY reference exact item IDs from AVAILABLE_GEAR_ITEMS or house IDs from AVAILABLE_MONTHLY_HOMES below.")
            appendLine("2. NEVER fabricate IDs, listings, or prices. If an item is needed but missing, list it in `missingGear`.")
            appendLine("3. ALWAYS keep USER_PINNED_MUST_KEEP_IDS in the top bundle if listed in the catalog below, and NEVER include USER_EXCLUDED_DO_NOT_SUGGEST_IDS.")
            appendLine("4. Assemble 1 to 3 practical bundles, fill `appliedAdjustments` (2-4 short tags), and provide 3-4 actionable `followUpSuggestions`.")
            appendLine()
            appendLine(catalogDigest)
        }

        val plan = withContext(Dispatchers.IO) {
            executeResilientAiCall(
                primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                retryDelayMs = TRANSIENT_RETRY_DELAY_MS,
                onStatusUpdate = { status ->
                    withContext(Dispatchers.Main) { onStatusUpdate(status) }
                },
                onRefreshToken = { GeminiAiService.refreshAppCheckTokenBestEffort() },
                primaryCall = {
                    val response = primaryRenterModel.generateContent(prompt)
                    val rawText = response.text?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Gemini returned an empty bundle plan.")
                    AiCatalogGrounding.resolveRenterPlan(
                        rawJson = rawText,
                        query = trimmedQuery,
                        duration = duration,
                        budgetTier = budgetTier,
                        availableItems = availableItems,
                        availableHouses = availableHouses,
                        modelUsed = GeminiAiService.PRIMARY_MODEL,
                        pinnedItemIds = pinnedItemIds,
                        excludedItemIds = excludedItemIds,
                        pinnedHouseIds = pinnedHouseIds,
                        excludedHouseIds = excludedHouseIds
                    )
                },
                liteCall = {
                    val response = liteRenterModel.generateContent(prompt)
                    val rawText = response.text?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Gemini Lite returned an empty bundle plan.")
                    AiCatalogGrounding.resolveRenterPlan(
                        rawJson = rawText,
                        query = trimmedQuery,
                        duration = duration,
                        budgetTier = budgetTier,
                        availableItems = availableItems,
                        availableHouses = availableHouses,
                        modelUsed = GeminiAiService.LITE_FALLBACK_MODEL,
                        pinnedItemIds = pinnedItemIds,
                        excludedItemIds = excludedItemIds,
                        pinnedHouseIds = pinnedHouseIds,
                        excludedHouseIds = excludedHouseIds
                    )
                },
                localFallback = { lastError ->
                    AiLocalMatcher.matchRenterBundles(
                        query = trimmedQuery,
                        duration = duration,
                        budgetTier = budgetTier,
                        availableItems = availableItems,
                        availableHouses = availableHouses,
                        conversationHistory = conversationHistory,
                        pinnedItemIds = pinnedItemIds,
                        excludedItemIds = excludedItemIds,
                        pinnedHouseIds = pinnedHouseIds,
                        excludedHouseIds = excludedHouseIds,
                        fallbackNotice = buildCalmFallbackNotice(lastError, isHostMode = false)
                    )
                }
            )
        }
        return Result.success(plan)
    }

    suspend fun analyzeHostOpportunities(
        focusTopic: String,
        allItems: List<RentalItem>,
        allHouses: List<HouseListing>,
        myItems: List<RentalItem>,
        myHouses: List<HouseListing>,
        conversationHistory: List<HostConversationTurn> = emptyList(),
        onStatusUpdate: (String) -> Unit = {}
    ): Result<HydratedHostInsights> {
        val normalizedFocus = focusTopic.trim().ifBlank { "High-demand neighborhood gear gaps" }
        val marketDigest = AiCatalogGrounding.buildHostMarketDigest(
            allItems = allItems,
            allHouses = allHouses,
            myItems = myItems,
            myHouses = myHouses
        )
        val historyBlock = AiCatalogGrounding.buildHostConversationHistoryPrompt(conversationHistory)

        val prompt = buildString {
            appendLine("You are a marketplace advisor for hosts on Loop, a coastal Indian peer-to-peer rental community.")
            appendLine("HOST QUESTION / FOCUS: \"$normalizedFocus\"")
            if (historyBlock.isNotBlank()) {
                appendLine()
                appendLine(historyBlock)
            }
            appendLine()
            appendLine("Analyze the live category supply and existing examples below, then suggest 3 to 4 realistic, everyday items a local host could list next.")
            appendLine("Avoid duplicating items the host already owns in HOST_OWN_LISTINGS; instead suggest complementary accessories or underserved categories.")
            appendLine("Price all daily rates and refundable deposits realistically in Indian Rupees (INR), and include 3-4 tailored `followUpSuggestions`.")
            appendLine()
            appendLine(marketDigest)
        }

        val insights = withContext(Dispatchers.IO) {
            executeResilientAiCall(
                primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
                retryDelayMs = TRANSIENT_RETRY_DELAY_MS,
                onStatusUpdate = { status ->
                    withContext(Dispatchers.Main) { onStatusUpdate(status) }
                },
                onRefreshToken = { GeminiAiService.refreshAppCheckTokenBestEffort() },
                primaryCall = {
                    val response = primaryHostModel.generateContent(prompt)
                    val rawText = response.text?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Gemini returned empty host insights.")
                    AiCatalogGrounding.resolveHostInsights(
                        rawJson = rawText,
                        focusTopic = normalizedFocus,
                        modelUsed = GeminiAiService.PRIMARY_MODEL
                    )
                },
                liteCall = {
                    val response = liteHostModel.generateContent(prompt)
                    val rawText = response.text?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Gemini Lite returned empty host insights.")
                    AiCatalogGrounding.resolveHostInsights(
                        rawJson = rawText,
                        focusTopic = normalizedFocus,
                        modelUsed = GeminiAiService.LITE_FALLBACK_MODEL
                    )
                },
                localFallback = { lastError ->
                    AiLocalMatcher.analyzeHostOpportunities(
                        focusTopic = normalizedFocus,
                        allItems = allItems,
                        allHouses = allHouses,
                        myItems = myItems,
                        myHouses = myHouses,
                        conversationHistory = conversationHistory,
                        fallbackNotice = buildCalmFallbackNotice(lastError, isHostMode = true)
                    )
                }
            )
        }
        return Result.success(insights)
    }

    /**
     * Four-tier zero-dead-end execution pipeline:
     * 1. Primary Gemini model with 1 transient retry on non-timeout errors
     * 2. App Check token refresh (if auth/attestation error) + Gemini Lite model with 1 transient retry
     * 3. Both primary & lite calls run parsing/grounding inside so malformed payloads trigger fallback
     * 4. Deterministic on-device smart matcher guarantees a valid, grounded result unless cancelled
     */
    internal suspend fun <T> executeResilientAiCall(
        primaryTimeoutMs: Long = PRIMARY_TIMEOUT_MS,
        fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS,
        retryDelayMs: Long = TRANSIENT_RETRY_DELAY_MS,
        onStatusUpdate: suspend (String) -> Unit = {},
        onRefreshToken: suspend () -> Unit = {},
        primaryCall: suspend () -> T,
        liteCall: suspend () -> T,
        localFallback: (Throwable?) -> T
    ): T {
        var lastError: Throwable? = null

        // Tier 1: Primary Gemini Flash (up to 2 attempts if non-timeout transient failure)
        for (attempt in 1..2) {
            try {
                if (attempt == 1) {
                    onStatusUpdate("Matching live neighborhood catalog with Gemini...")
                } else {
                    onStatusUpdate("Connection hiccup — retrying Gemini...")
                    if (lastError != null && isAuthOrAppCheckErrorSafe(lastError)) {
                        onRefreshToken()
                    }
                    delay(retryDelayMs)
                }
                return withTimeout(primaryTimeoutMs) { primaryCall() }
            } catch (t: TimeoutCancellationException) {
                lastError = t
                safeLogWarn("Primary model (${GeminiAiService.PRIMARY_MODEL}) timed out on attempt $attempt", t)
                break
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                lastError = e
                safeLogWarn("Primary model (${GeminiAiService.PRIMARY_MODEL}) failed on attempt $attempt: ${e.message}", e)
            }
        }

        // Tier 2: Gemini Flash-Lite fallback (with App Check refresh & up to 2 attempts)
        if (lastError != null && isAuthOrAppCheckErrorSafe(lastError)) {
            onStatusUpdate("Refreshing verification & trying Gemini Lite...")
            onRefreshToken()
        } else {
            onStatusUpdate("Switching to fast Gemini Lite model...")
        }

        for (attempt in 1..2) {
            try {
                if (attempt == 2) {
                    onStatusUpdate("Retrying Gemini Lite...")
                    delay(retryDelayMs)
                }
                return withTimeout(fallbackTimeoutMs) { liteCall() }
            } catch (t: TimeoutCancellationException) {
                lastError = t
                safeLogWarn("Lite model (${GeminiAiService.LITE_FALLBACK_MODEL}) timed out on attempt $attempt", t)
                break
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                lastError = e
                safeLogWarn("Lite model (${GeminiAiService.LITE_FALLBACK_MODEL}) failed on attempt $attempt: ${e.message}", e)
            }
        }

        // Tier 3 / 4: Guaranteed on-device smart catalog matcher
        onStatusUpdate("Using local smart catalog match...")
        return localFallback(lastError)
    }

    internal fun buildCalmFallbackNotice(lastError: Throwable?, isHostMode: Boolean): String {
        val target = if (isHostMode) "insights generated from live supply" else "bundles matched directly from live catalog"
        return when {
            lastError is TimeoutCancellationException ->
                "Cloud AI timed out — $target."
            lastError != null && isAuthOrAppCheckErrorSafe(lastError) ->
                "Cloud verification unavailable right now — $target."
            else ->
                "Offline or Cloud AI busy — $target."
        }
    }

    private fun isAuthOrAppCheckErrorSafe(error: Throwable): Boolean {
        return GeminiAiService.isTokenOrAppCheckError(error)
    }

    private fun safeLogWarn(message: String, error: Throwable) {
        try {
            Log.w(TAG, message, error)
        } catch (_: RuntimeException) {
            // Ignore android.util.Log stub RuntimeException in pure JVM unit tests
        }
    }
}
