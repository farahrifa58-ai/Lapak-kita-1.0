package com.example.util

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class BundlePresetItem(
    val productId: Long,
    val sellerId: Long,
    val productName: String,
    val sellerName: String,
    val quantity: Int,
    val unitPriceSnapshot: Double
)

data class BundlePreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val items: List<BundlePresetItem>,
    val bundlePrice: Double,
    val discountMode: String = "ADMIN_PROFIT", // "ADMIN_PROFIT" or "PROPORTIONAL"
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * UID-scoped local storage for reusable Cashier Bundle Presets (no Room migration required).
 */
object BundlePresetStorage {
    private const val PREFS_NAME = "lapakkita_bundle_presets"
    private const val KEY_PRESETS_PREFIX = "presets_"
    private const val MAX_PRESETS = 40

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun uidKey(uid: String?): String =
        uid?.trim()?.ifBlank { "default" } ?: "default"

    fun getPresets(context: Context, uid: String?): List<BundlePreset> {
        val raw = prefs(context).getString(KEY_PRESETS_PREFIX + uidKey(uid), null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val itemsArr = obj.optJSONArray("items") ?: JSONArray()
                    val parsedItems = buildList {
                        for (j in 0 until itemsArr.length()) {
                            val itemObj = itemsArr.optJSONObject(j) ?: continue
                            add(
                                BundlePresetItem(
                                    productId = itemObj.optLong("productId", 0L),
                                    sellerId = itemObj.optLong("sellerId", 0L),
                                    productName = itemObj.optString("productName", "Produk"),
                                    sellerName = itemObj.optString("sellerName", ""),
                                    quantity = itemObj.optInt("quantity", 1).coerceAtLeast(1),
                                    unitPriceSnapshot = itemObj.optDouble("unitPriceSnapshot", 0.0).coerceAtLeast(0.0)
                                )
                            )
                        }
                    }
                    if (parsedItems.isEmpty()) continue
                    add(
                        BundlePreset(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            name = obj.optString("name", "Paket Bundling"),
                            items = parsedItems,
                            bundlePrice = obj.optDouble("bundlePrice", 0.0).coerceAtLeast(0.0),
                            discountMode = obj.optString("discountMode", "ADMIN_PROFIT"),
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }.sortedByDescending { it.createdAt }
        }.getOrDefault(emptyList())
    }

    fun savePreset(context: Context, uid: String?, preset: BundlePreset) {
        val existing = getPresets(context, uid).filterNot { it.id == preset.id }.toMutableList()
        existing.add(0, preset)
        persistList(context, uid, existing.take(MAX_PRESETS))
    }

    fun deletePreset(context: Context, uid: String?, presetId: String) {
        val updated = getPresets(context, uid).filterNot { it.id == presetId }
        persistList(context, uid, updated)
    }

    private fun persistList(context: Context, uid: String?, list: List<BundlePreset>) {
        val arr = JSONArray()
        for (p in list) {
            val itemsArr = JSONArray()
            for (item in p.items) {
                itemsArr.put(
                    JSONObject().apply {
                        put("productId", item.productId)
                        put("sellerId", item.sellerId)
                        put("productName", item.productName)
                        put("sellerName", item.sellerName)
                        put("quantity", item.quantity)
                        put("unitPriceSnapshot", item.unitPriceSnapshot)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("bundlePrice", p.bundlePrice)
                    put("discountMode", p.discountMode)
                    put("createdAt", p.createdAt)
                    put("items", itemsArr)
                }
            )
        }
        prefs(context).edit()
            .putString(KEY_PRESETS_PREFIX + uidKey(uid), arr.toString())
            .apply()
    }
}
